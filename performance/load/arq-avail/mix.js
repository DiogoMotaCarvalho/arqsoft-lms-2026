import http from 'k6/http';
import { check } from 'k6';
import { Rate } from 'k6/metrics';

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8100';
const Y = Number(__ENV.Y || 0);
const PROFILE = __ENV.PROFILE || 'normal';
const DURATION_SECONDS = Number(__ENV.DURATION_SECONDS || 240);
const READERS = Number(__ENV.READERS || 50);
const LENDING = __ENV.LENDING || '2025/1';
const LOGIN_SHARE = Number(__ENV.LOGIN_SHARE || 0);
const RUN_ID = __ENV.RUN_ID || `${Date.now()}`;
const LIBRARIAN = { username: 'maria@gmail.com', password: 'Mariaroberta!123' };
const ISBNS = [
  '9789720706386', '9789723716160', '9789895612864', '9782722203402', '9789722328296',
  '9789895702756', '9789897776090', '9789896379636', '9789896378905', '9789896375225',
];
const TITLES = ['Casa', 'O', 'A', 'de', 'Princ'];

const failures = new Rate('lms_failed');

export const options = {
  scenarios: { load: buildScenario() },
  summaryTrendStats: ['min', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
  setupTimeout: '5m',
};

function buildScenario() {
  const low = Math.max(1, Math.round(0.2 * Y));
  const high = Math.max(1, Math.round(1.5 * Y));
  switch (PROFILE) {
    case 'peak':
      return {
        executor: 'ramping-arrival-rate',
        startRate: low,
        timeUnit: '1s',
        stages: [
          { target: high, duration: '2m' },
          { target: high, duration: '5m' },
          { target: low, duration: '30s' },
          { target: low, duration: '5m' },
        ],
        preAllocatedVUs: 50,
        maxVUs: 1000,
        tags: { phase: 'load' },
      };
    default:
      return {
        executor: 'constant-arrival-rate',
        rate: Math.max(1, Math.round(0.5 * Y)),
        timeUnit: '1s',
        duration: `${DURATION_SECONDS}s`,
        preAllocatedVUs: 50,
        maxVUs: 500,
        tags: { phase: 'load' },
      };
  }
}

export function setup() {
  if (Y <= 0) {
    throw new Error('Y must be a positive rate in requests per second');
  }
  const token = login(LIBRARIAN);
  const readers = [];
  for (let i = 0; i < READERS; i++) {
    const number = registerReader(i);
    if (number) {
      readers.push(number);
    }
  }
  console.log(`setup: ${readers.length} of ${READERS} readers registered`);
  return { token, readers };
}

function login(user) {
  const res = http.post(`${BASE_URL}/api/public/login`, JSON.stringify(user), {
    headers: { 'Content-Type': 'application/json' },
    tags: { path: 'setup' },
  });
  return res.headers.Authorization;
}

function registerReader(i) {
  const res = http.post(`${BASE_URL}/api/readers`, {
    username: `k6-${RUN_ID}-${i}@example.org`,
    password: 'K6reader!123',
    fullName: 'Load Reader',
    birthDate: '2000-01-01',
    phoneNumber: `91${String(1000000 + i).slice(-7)}`,
    gdpr: 'true',
  }, { tags: { path: 'setup' } });
  return res.status === 201 ? res.json('readerNumber') : null;
}

export default function (data) {
  const auth = { Authorization: `Bearer ${data.token}` };
  const draw = Math.random();
  if (Math.random() < LOGIN_SHARE) {
    const res = http.post(`${BASE_URL}/api/public/login`, JSON.stringify(LIBRARIAN), {
      headers: { 'Content-Type': 'application/json' },
      tags: { path: 'login' },
      timeout: '10s',
    });
    record(res, res.status === 200, 'login');
  } else if (draw < 0.4) {
    get(`/api/books/${pick(ISBNS)}`, auth, 'book_by_isbn');
  } else if (draw < 0.7) {
    get(`/api/books?title=${pick(TITLES)}`, auth, 'books_by_title');
  } else if (draw < 0.9) {
    get(`/api/lendings/${LENDING}`, auth, 'lending_by_number');
  } else {
    createLending(data, auth);
  }
}

function get(path, headers, tag) {
  const res = http.get(`${BASE_URL}${path}`, { headers, tags: { path: tag }, timeout: '10s' });
  record(res, res.status === 200, tag);
}

function createLending(data, auth) {
  const res = http.post(`${BASE_URL}/api/lendings`,
    JSON.stringify({ isbn: pick(ISBNS), readerNumber: pick(data.readers) }), {
      headers: { ...auth, 'Content-Type': 'application/json' },
      tags: { path: 'create_lending' },
      timeout: '10s',
      responseCallback: http.expectedStatuses(201, 403),
    });
  const ok = res.status === 201 || (res.status === 403 && res.body !== null && res.body.length > 0);
  record(res, ok, 'create_lending');
}

function record(res, ok, path) {
  check(res, { [`${path} served`]: () => ok });
  failures.add(!ok, { path });
}

function pick(values) {
  return values[Math.floor(Math.random() * values.length)];
}
