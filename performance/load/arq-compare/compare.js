import http from 'k6/http';
import { check, sleep } from 'k6';
import { Rate } from 'k6/metrics';
import { SEED, isbn, title } from '../lib.js';

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8090';
const PROFILE = __ENV.PROFILE || 'peak';
const Y = Number(__ENV.Y || 0);
const WARMUP_SECONDS = Number(__ENV.WARMUP_SECONDS || 60);
const STEPS = (__ENV.STEPS || '5,10,20,30,40,60,80,100,130,160,200').split(',').map(Number);
const STEP_SECONDS = Number(__ENV.STEP_SECONDS || 60);
const READERS = Number(__ENV.READERS || 100);
const READY_SECONDS = Number(__ENV.READY_SECONDS || 60);
const RUN_ID = __ENV.RUN_ID || `${Date.now()}`;
const READER_PASSWORD = 'K6reader!123';
const LIBRARIAN = { username: 'maria@gmail.com', password: 'Mariaroberta!123' };
const WEIGHTS = [
    { path: 'book_by_isbn', weight: 40 },
    { path: 'books_by_title', weight: 30 },
    { path: 'login', weight: 15 },
    { path: 'lend_and_return', weight: 15 },
];
const MIX = cumulative(WEIGHTS.filter((entry) => __ENV.MIX !== 'reads' || entry.path !== 'lend_and_return'));

const failures = new Rate('lms_failed');
const rejections = new Rate('lms_lending_rejected');

export const options = {
    scenarios: buildScenarios(),
    summaryTrendStats: ['min', 'med', 'avg', 'p(50)', 'p(95)', 'p(99)', 'max'],
    setupTimeout: '10m',
    thresholds: {
        'http_req_duration{phase:load}': [{ threshold: 'p(95)<=500', abortOnFail: false }],
        'http_req_failed{phase:load}': [{ threshold: 'rate<=0.01', abortOnFail: false }],
        'lms_failed{phase:load}': [{ threshold: 'rate<=0.01', abortOnFail: false }],
    },
};

function cumulative(entries) {
    const total = entries.reduce((sum, entry) => sum + entry.weight, 0);
    let upTo = 0;
    return entries.map((entry) => {
        upTo += entry.weight / total;
        return { path: entry.path, upTo: upTo };
    });
}

function buildScenarios() {
    const warmupRate = PROFILE === 'knee' ? STEPS[0] : Math.max(1, Math.round(0.2 * Y));
    const scenarios = {
        warmup: {
            executor: 'constant-arrival-rate',
            rate: warmupRate,
            timeUnit: '1s',
            duration: `${WARMUP_SECONDS}s`,
            preAllocatedVUs: 20,
            maxVUs: 200,
            gracefulStop: '0s',
            tags: { phase: 'warmup', step: 'warmup' },
        },
    };
    switch (PROFILE) {
        case 'knee':
            return Object.assign(scenarios, kneeScenarios());
        case 'peak':
            return Object.assign(scenarios, { load: peakScenario() });
        default:
            throw new Error(`Unknown profile ${PROFILE}`);
    }
}

function kneeScenarios() {
    const steps = {};
    STEPS.forEach((rate, index) => {
        steps[`step_${String(index).padStart(2, '0')}`] = {
            executor: 'constant-arrival-rate',
            rate: rate,
            timeUnit: '1s',
            duration: `${STEP_SECONDS}s`,
            startTime: `${WARMUP_SECONDS + index * STEP_SECONDS}s`,
            preAllocatedVUs: Math.max(20, rate),
            maxVUs: Math.max(200, rate * 5),
            gracefulStop: '0s',
            tags: { phase: 'load', step: `${index}`, target_rate: `${rate}` },
        };
    });
    return steps;
}

function peakScenario() {
    if (Y > 0) {
        const low = Math.max(1, Math.round(0.2 * Y));
        const high = Math.round(1.5 * Y);
        return {
            executor: 'ramping-arrival-rate',
            startRate: low,
            timeUnit: '1s',
            startTime: `${WARMUP_SECONDS}s`,
            stages: [
                { target: high, duration: '2m' },
                { target: high, duration: '5m' },
                { target: low, duration: '30s' },
                { target: low, duration: '5m' },
            ],
            preAllocatedVUs: 50,
            maxVUs: 1000,
            gracefulStop: '30s',
            tags: { phase: 'load', step: 'peak' },
        };
    }
    else {
        throw new Error('The peak profile needs Y > 0');
    }
}

export function setup() {
    const librarian = token(LIBRARIAN.username, LIBRARIAN.password);
    const readers = [];
    let attempt = 0;
    while (readers.length < READERS && attempt < 2 * READERS) {
        const reader = readyReader(librarian, attempt);
        if (reader !== null) {
            readers.push(reader);
        }
        else {
            console.warn(`setup: registration ${attempt} never accepted a lending`);
        }
        attempt++;
    }
    if (readers.length > 0) {
        console.log(`setup: ${readers.length} readers ready after ${attempt} registrations`);
        return { librarian: librarian, readers: readers };
    }
    else {
        throw new Error('setup: no reader is ready for lendings');
    }
}

function token(username, password) {
    const response = http.post(`${BASE_URL}/api/public/login`, JSON.stringify({ username: username, password: password }), {
        headers: { 'Content-Type': 'application/json' },
        tags: { phase: 'setup' },
    });
    return response.status === 200 ? `Bearer ${response.headers.Authorization}` : null;
}

function readyReader(librarian, i) {
    const username = `k6-${RUN_ID}-${i}@example.org`;
    const response = http.post(`${BASE_URL}/api/readers`, {
        username: username,
        password: READER_PASSWORD,
        fullName: 'Load Reader',
        birthDate: '2000-01-01',
        phoneNumber: `91${String(1000000 + i).slice(-7)}`,
        gdpr: 'true',
    }, { tags: { phase: 'setup' } });
    if (response.status === 201) {
        return awaitLendingCycle(librarian, { username: username, number: response.json('readerNumber') }, READY_SECONDS);
    }
    else {
        return null;
    }
}

function awaitLendingCycle(librarian, reader, secondsLeft) {
    const bearer = token(reader.username, READER_PASSWORD);
    const outcome = bearer !== null ? lendAndReturn(librarian, Object.assign({ token: bearer }, reader), 'setup') : { status: 0 };
    if (outcome.returned) {
        return Object.assign({ token: bearer }, reader);
    }
    else if (secondsLeft > 0 && (outcome.status === 0 || outcome.status === 404)) {
        sleep(1);
        return awaitLendingCycle(librarian, reader, secondsLeft - 1);
    }
    else {
        return null;
    }
}

export default function (data) {
    const draw = Math.random();
    const path = (MIX.find((entry) => draw < entry.upTo) || MIX[MIX.length - 1]).path;
    const index = 1 + Math.floor(Math.random() * SEED.books);
    switch (path) {
        case 'book_by_isbn':
            readBook(data.librarian, index);
            break;
        case 'books_by_title':
            searchBooks(data.librarian, index);
            break;
        case 'login':
            loginReader(pick(data.readers));
            break;
        default:
            lendingCycle(data.librarian, pick(data.readers));
            break;
    }
}

function readBook(librarian, index) {
    const response = http.get(`${BASE_URL}/api/books/${isbn(index)}`, {
        headers: { Authorization: librarian },
        tags: { path: 'book_by_isbn', name: 'GET /api/books/{isbn}' },
    });
    record(response.status === 200, 'book_by_isbn');
}

function searchBooks(librarian, index) {
    const response = http.get(`${BASE_URL}/api/books?title=${encodeURIComponent(title(index))}`, {
        headers: { Authorization: librarian },
        tags: { path: 'books_by_title', name: 'GET /api/books?title=' },
    });
    record(response.status === 200, 'books_by_title');
}

function loginReader(reader) {
    const response = http.post(`${BASE_URL}/api/public/login`, JSON.stringify({ username: reader.username, password: READER_PASSWORD }), {
        headers: { 'Content-Type': 'application/json' },
        tags: { path: 'login', name: 'POST /api/public/login' },
    });
    record(response.status === 200, 'login');
}

function lendingCycle(librarian, reader) {
    const outcome = lendAndReturn(librarian, reader, 'lend_and_return');
    rejections.add(outcome.rejected, { path: 'create_lending' });
    record(outcome.created || outcome.rejected, 'create_lending');
    if (outcome.created) {
        record(outcome.returned, 'return_lending');
    }
    else {
        console.debug('lending not created: no return issued');
    }
}

function lendAndReturn(librarian, reader, path) {
    const isbnToLend = isbn(1 + Math.floor(Math.random() * SEED.books));
    const created = http.post(`${BASE_URL}/api/lendings`, JSON.stringify({ isbn: isbnToLend, readerNumber: reader.number }), {
        headers: { 'Content-Type': 'application/json', Authorization: librarian },
        tags: { path: path === 'setup' ? 'setup' : 'create_lending', name: 'POST /api/lendings' },
        responseCallback: http.expectedStatuses(201, 403, 409),
    });
    if (created.status === 201) {
        return { status: 201, created: true, rejected: false, returned: returnLending(reader, created, path) };
    }
    else {
        return { status: created.status, created: false, rejected: isRuleDenial(created), returned: false };
    }
}

function isRuleDenial(response) {
    if (response.status === 403 || response.status === 409) {
        return response.body !== null && response.body.length > 0;
    }
    else {
        return false;
    }
}

function returnLending(reader, created, path) {
    const response = http.patch(`${BASE_URL}/api/lendings/${created.json('lendingNumber')}`, JSON.stringify({ commentary: 'k6' }), {
        headers: {
            'Content-Type': 'application/json',
            Authorization: reader.token,
            'If-Match': (created.headers.Etag || created.headers.ETag || '0').replace(/"/g, ''),
        },
        tags: { path: path === 'setup' ? 'setup' : 'return_lending', name: 'PATCH /api/lendings/{year}/{seq}' },
    });
    return response.status === 200;
}

function record(ok, path) {
    check(null, { [`${path} served`]: () => ok });
    failures.add(!ok, { path: path });
}

function pick(values) {
    return values[Math.floor(Math.random() * values.length)];
}
