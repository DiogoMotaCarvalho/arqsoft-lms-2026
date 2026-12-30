import http from 'k6/http';

export const BOOKS_URL = __ENV.BOOKS_URL || 'http://localhost:9081';
export const USERS_URL = __ENV.USERS_URL || 'http://localhost:9082';
export const SEED_PASSWORD = __ENV.SEED_PASSWORD || '';
export const Y = Number(__ENV.Y || 0);

export const SEED = {
    authors: 200,
    books: 1000,
    readers: 500,
    genres: ['Fantasia', 'Informação', 'Romance', 'Infantil', 'Thriller'],
};

export function isbn(index) {
    const body = `978${String(100000000 + index).slice(-9)}`;
    let sum = 0;
    for (let i = 0; i < 12; i++) {
        sum += Number(body[i]) * (i % 2 === 0 ? 1 : 3);
    }
    return `${body}${(10 - (sum % 10)) % 10}`;
}

export function title(index) {
    return `Seed Book ${String(index).padStart(4, '0')}`;
}

export function readerName(index) {
    return `seed.reader${String(index).padStart(3, '0')}@example.org`;
}

export function login(username, password, tags) {
    return http.post(
        `${USERS_URL}/api/public/login`,
        JSON.stringify({ username: username, password: password }),
        { headers: { 'Content-Type': 'application/json' }, tags: tags },
    );
}

export function bearer(username, password) {
    const response = login(username, password, { phase: 'setup' });
    if (response.status === 200) {
        return `Bearer ${response.headers.Authorization}`;
    }
    else {
        throw new Error(`Login as ${username} failed with status ${response.status}`);
    }
}

export function profile(name) {
    switch (name) {
        case 'step':
            return stepProfile();
        case 'peak':
            return peakProfile();
        case 'normal':
            return normalProfile();
        case 'warmup':
            return warmupProfile();
        default:
            throw new Error(`Unknown profile ${name}`);
    }
}

function stepProfile() {
    const start = Number(__ENV.STEP_START || 10);
    const increment = Number(__ENV.STEP_INCREMENT || 10);
    const count = Number(__ENV.STEP_COUNT || 10);
    const stages = [];
    for (let i = 0; i < count; i++) {
        stages.push({ target: start + i * increment, duration: '10s' });
        stages.push({ target: start + i * increment, duration: __ENV.STEP_HOLD || '1m' });
    }
    return arrivalRate(start, stages);
}

function peakProfile() {
    return arrivalRate(Math.max(1, Math.round(0.2 * Y)), [
        { target: Math.round(1.5 * Y), duration: '2m' },
        { target: Math.round(1.5 * Y), duration: '5m' },
        { target: Math.max(1, Math.round(0.2 * Y)), duration: '30s' },
        { target: Math.max(1, Math.round(0.2 * Y)), duration: '5m' },
    ]);
}

function normalProfile() {
    return {
        executor: 'constant-arrival-rate',
        rate: Math.max(1, Math.round(0.5 * Y)),
        timeUnit: '1s',
        duration: __ENV.DURATION || '5m',
        preAllocatedVUs: 50,
        maxVUs: Number(__ENV.MAX_VUS || 500),
    };
}

function warmupProfile() {
    return {
        executor: 'constant-arrival-rate',
        rate: Number(__ENV.WARMUP_RATE || 10),
        timeUnit: '1s',
        duration: '1m',
        preAllocatedVUs: 20,
        maxVUs: 200,
    };
}

function arrivalRate(startRate, stages) {
    return {
        executor: 'ramping-arrival-rate',
        startRate: startRate,
        timeUnit: '1s',
        stages: stages,
        preAllocatedVUs: 50,
        maxVUs: 1000,
    };
}

export function options() {
    return {
        scenarios: { load: profile(__ENV.PROFILE || 'step') },
        summaryTrendStats: ['min', 'med', 'avg', 'p(50)', 'p(95)', 'p(99)', 'max'],
        thresholds: {
            'http_req_duration{phase:load}': [{ threshold: 'p(95)<=500', abortOnFail: false }],
            'http_req_failed{phase:load}': [{ threshold: 'rate<=0.01', abortOnFail: false }],
        },
    };
}
