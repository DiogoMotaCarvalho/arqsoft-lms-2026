import http from 'k6/http';
import { check } from 'k6';
import { Counter, Rate, Trend } from 'k6/metrics';
import { BOOKS_URL, SEED, SEED_PASSWORD, bearer, isbn, readerName } from '../lib.js';

const USERS = Number(__ENV.USERS || 200);
const ISBN = __ENV.ISBN || '';
const TOKENS = __ENV.TOKENS_FILE ? JSON.parse(open(__ENV.TOKENS_FILE)) : null;
const VARIANT_HEADER = 'X-Books-Summary-Variant';

const users = new Counter('ab_users');
const requests = new Counter('ab_requests');
const duration = new Trend('ab_duration', true);
const payload = new Trend('ab_payload_bytes');
const errors = new Rate('ab_errors');
const sticky = new Rate('ab_sticky');

export const options = {
    setupTimeout: '10m',
    scenarios: {
        ab: {
            executor: 'constant-arrival-rate',
            rate: Number(__ENV.RATE || 20),
            timeUnit: '1s',
            duration: __ENV.DURATION || '2m',
            preAllocatedVUs: 20,
            maxVUs: 100,
        },
    },
    thresholds: {
        'ab_duration{variant:A}': ['p(95)>=0'],
        'ab_duration{variant:B}': ['p(95)>=0'],
        'ab_payload_bytes{variant:A}': ['avg>=0'],
        'ab_payload_bytes{variant:B}': ['avg>=0'],
        'ab_errors{variant:A}': ['rate<=1'],
        'ab_errors{variant:B}': ['rate<=1'],
        'ab_users{variant:A}': ['count>=0'],
        'ab_users{variant:B}': ['count>=0'],
        'ab_requests{variant:A}': ['count>=0'],
        'ab_requests{variant:B}': ['count>=0'],
        ab_sticky: ['rate==1'],
    },
};

export function setup() {
    const tokens = TOKENS || loginReaders();
    const assigned = tokens.map((token, index) => {
        const response = summary(token, index, 'assignment');
        const variant = variantOf(response);
        users.add(1, { variant: variant });
        return variant;
    });
    return { tokens: tokens, assigned: assigned };
}

export default function (data) {
    const index = Math.floor(Math.random() * data.tokens.length);
    const response = summary(data.tokens[index], index, 'measure');
    const variant = variantOf(response);
    const ok = check(response, { 'status is 200': (r) => r.status === 200 });
    requests.add(1, { variant: variant });
    duration.add(response.timings.duration, { variant: variant });
    payload.add(response.body ? response.body.byteLength : 0, { variant: variant });
    errors.add(!ok, { variant: variant });
    sticky.add(variant !== 'none' && variant === data.assigned[index], { variant: variant });
}

function loginReaders() {
    const tokens = [];
    for (let i = 1; i <= USERS; i++) {
        tokens.push(bearer(readerName(((i - 1) % SEED.readers) + 1), SEED_PASSWORD));
    }
    return tokens;
}

function summary(token, index, phase) {
    const target = ISBN || isbn((index % SEED.books) + 1);
    const authorization = token.startsWith('Bearer ') ? token : `Bearer ${token}`;
    return http.get(`${BOOKS_URL}/api/books/${target}/summary`, {
        headers: { Authorization: authorization },
        responseType: 'binary',
        tags: { phase: phase, name: 'GET /api/books/{isbn}/summary' },
    });
}

function variantOf(response) {
    return response.headers[VARIANT_HEADER] || 'none';
}
