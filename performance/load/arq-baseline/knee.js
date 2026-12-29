import http from 'k6/http';
import { check } from 'k6';
import { Rate } from 'k6/metrics';

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8090';
const STEPS = (__ENV.STEPS || '5,10,20,30,40,60,80,100,130,160,200').split(',').map(Number);
const STEP_SECONDS = Number(__ENV.STEP_SECONDS || 60);
const WARMUP_SECONDS = Number(__ENV.WARMUP_SECONDS || 60);
const READERS = Number(__ENV.READERS || 150);
const RUN_ID = __ENV.RUN_ID || `${Date.now()}`;
const LIBRARIAN = { username: 'maria@gmail.com', password: 'Mariaroberta!123' };
const ISBNS = [
  '9789720706386', '9789723716160', '9789895612864', '9782722203402', '9789722328296',
  '9789895702756', '9789897776090', '9789896379636', '9789896378905', '9789896375225',
];
const TITLES = ['Casa', 'O', 'A', 'de', 'Princ'];

const failures = new Rate('lms_failed');

export const options = {
  scenarios: buildScenarios(),
  summaryTrendStats: ['min', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
  setupTimeout: '5m',
};

function buildScenarios() {
  const scenarios = {
    warmup: {
      executor: 'constant-arrival-rate',
      rate: STEPS[0],
      timeUnit: '1s',
      duration: `${WARMUP_SECONDS}s`,
      preAllocatedVUs: 20,
      maxVUs: 200,
      tags: { step: 'warmup', target_rate: `${STEPS[0]}` },
    },
  };
  STEPS.forEach((rate, index) => {
    scenarios[`step_${String(index).padStart(2, '0')}`] = {
      executor: 'constant-arrival-rate',
      rate,
      timeUnit: '1s',
      duration: `${STEP_SECONDS}s`,
      startTime: `${WARMUP_SECONDS + index * STEP_SECONDS}s`,
      preAllocatedVUs: Math.max(20, rate),
      maxVUs: Math.max(200, rate * 5),
      gracefulStop: '0s',
      tags: { step: `${index}`, target_rate: `${rate}` },
    };
  });
  return scenarios;
}

export function setup() {
  const token = login(LIBRARIAN);
  const readers = [];
  for (let i = 0; i < READERS; i++) {
    const number = registerReader(i);
    if (number && probeLending(token, number, ISBNS[i % ISBNS.length])) {
      readers.push(number);
    }
  }
  console.log(`setup: ${readers.length} of ${READERS} registered readers accept lendings`);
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

function probeLending(token, readerNumber, isbn) {
  const res = createLending(token, readerNumber, isbn, 'setup');
  return res.status === 201;
}

function createLending(token, readerNumber, isbn, path) {
  return http.post(`${BASE_URL}/api/lendings`, JSON.stringify({ isbn, readerNumber }), {
    headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` },
    tags: { path },
    responseCallback: http.expectedStatuses(201, 403),
  });
}

export default function (data) {
  const auth = { headers: { Authorization: `Bearer ${data.token}` } };
  const draw = Math.random();
  let res;
  if (draw < 0.45) {
    res = http.get(`${BASE_URL}/api/books/${pick(ISBNS)}`, { ...auth, tags: { path: 'book_by_isbn' } });
    record(res, res.status === 200, 'book_by_isbn');
  } else if (draw < 0.9) {
    res = http.get(`${BASE_URL}/api/books?title=${pick(TITLES)}`, { ...auth, tags: { path: 'books_by_title' } });
    record(res, res.status === 200, 'books_by_title');
  } else {
    res = createLending(data.token, pick(data.readers), pick(ISBNS), 'create_lending');
    record(res, isHandledLending(res), 'create_lending');
  }
}

function isHandledLending(res) {
  return res.status === 201 || (res.status === 403 && res.body !== null && res.body.length > 0);
}

function record(res, ok, path) {
  check(res, { [`${path} served`]: () => ok });
  failures.add(!ok, { path });
}

function pick(values) {
  return values[Math.floor(Math.random() * values.length)];
}
