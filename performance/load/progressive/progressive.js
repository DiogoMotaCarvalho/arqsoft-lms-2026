import http from 'k6/http';
import { BOOKS_URL, SEED, SEED_PASSWORD, bearer, isbn, readerName } from '../lib.js';

const USERS = Number(__ENV.USERS || 200);
const TOKENS = __ENV.TOKENS_FILE ? JSON.parse(open(__ENV.TOKENS_FILE)) : null;
const ISBNS = __ENV.ISBNS ? __ENV.ISBNS.split(',') : null;

http.setResponseCallback(http.expectedStatuses(200, 404));

export const options = {
    setupTimeout: '10m',
    scenarios: {
        progressive: {
            executor: 'constant-arrival-rate',
            rate: Number(__ENV.RATE || 120),
            timeUnit: '1s',
            duration: __ENV.DURATION || '60m',
            preAllocatedVUs: Number(__ENV.VUS || 40),
            maxVUs: Number(__ENV.MAX_VUS || 200),
        },
    },
    summaryTrendStats: ['avg', 'p(95)', 'max'],
};

export function setup() {
    return { tokens: TOKENS || loginReaders() };
}

export default function (data) {
    const index = Math.floor(Math.random() * data.tokens.length);
    const token = data.tokens[index];
    const authorization = token.startsWith('Bearer ') ? token : `Bearer ${token}`;
    http.get(`${BOOKS_URL}/api/books/${bookOf(index)}/summary`, {
        headers: { Authorization: authorization },
        timeout: '5s',
        tags: { name: 'summary', user: String(index) },
    });
}

function loginReaders() {
    const tokens = [];
    for (let i = 1; i <= USERS; i++) {
        tokens.push(bearer(readerName(((i - 1) % SEED.readers) + 1), SEED_PASSWORD));
    }
    return tokens;
}

function bookOf(index) {
    const draw = Math.floor(Math.random() * 1000) + index;
    return ISBNS ? ISBNS[draw % ISBNS.length] : isbn((draw % SEED.books) + 1);
}
