import http from 'k6/http';
import { check } from 'k6';
import { Rate } from 'k6/metrics';

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8090';
const RATE = Number(__ENV.RATE || 10);
const DURATION_SECONDS = Number(__ENV.DURATION_SECONDS || 240);
const LIBRARIAN = { username: 'maria@gmail.com', password: 'Mariaroberta!123' };
const ISBNS = ['9789720706386', '9789723716160', '9789895612864', '9782722203402', '9789722328296'];

const failures = new Rate('lms_failed');

export const options = {
  scenarios: {
    constant: {
      executor: 'constant-arrival-rate',
      rate: RATE,
      timeUnit: '1s',
      duration: `${DURATION_SECONDS}s`,
      preAllocatedVUs: Math.max(20, RATE * 2),
      maxVUs: Math.max(200, RATE * 20),
    },
  },
};

const GROUPS = [
  { group: 'books', request: (auth) => http.get(`${BASE_URL}/api/books/${pick(ISBNS)}`, tagged(auth, 'books')) },
  { group: 'books_search', request: (auth) => http.get(`${BASE_URL}/api/books?title=O`, tagged(auth, 'books_search')) },
  { group: 'authors', request: (auth) => http.get(`${BASE_URL}/api/authors?name=a`, tagged(auth, 'authors')) },
  { group: 'readers', request: (auth) => http.get(`${BASE_URL}/api/readers?name=a`, tagged(auth, 'readers')) },
  { group: 'lendings', request: (auth) => http.get(`${BASE_URL}/api/lendings/2024/1`, tagged(auth, 'lendings')) },
  { group: 'auth', request: () => http.post(`${BASE_URL}/api/public/login`, JSON.stringify(LIBRARIAN), { headers: { 'Content-Type': 'application/json' }, tags: { group: 'auth' } }) },
];

export function setup() {
  const res = http.post(`${BASE_URL}/api/public/login`, JSON.stringify(LIBRARIAN), {
    headers: { 'Content-Type': 'application/json' },
  });
  return { token: res.headers.Authorization };
}

export default function (data) {
  const auth = { Authorization: `Bearer ${data.token}` };
  const entry = GROUPS[Math.floor(Math.random() * GROUPS.length)];
  const res = entry.request(auth);
  const ok = res.status > 0 && res.status < 400;
  check(res, { [`${entry.group} served`]: () => ok });
  failures.add(!ok, { group: entry.group });
}

function tagged(headers, group) {
  return { headers, tags: { group }, timeout: '10s' };
}

function pick(values) {
  return values[Math.floor(Math.random() * values.length)];
}
