import http from 'k6/http';
import { check, sleep } from 'k6';
import { Counter } from 'k6/metrics';

http.setResponseCallback(http.expectedStatuses(200, 404));
const serverErrors = new Counter('server_errors');

const duration = __ENV.DURATION || '60s';
const rate = Number(__ENV.VUS || 2);
const url = `${__ENV.BOOKS_URL}/api/books/${__ENV.ISBN}/summary`;
const audiences = {
  beta: { token: __ENV.BETA_TOKEN, expected: 200 },
  rest: { token: __ENV.REST_TOKEN, expected: 404 },
};

const scenario = (audience) => ({
  executor: 'constant-vus',
  vus: rate,
  duration,
  exec: audience,
  tags: { audience },
});

export const options = {
  scenarios: {
    beta: scenario('beta'),
    rest: scenario('rest'),
  },
  thresholds: {
    'checks{audience:beta}': ['rate==1'],
    'checks{audience:rest}': ['rate==1'],
    'http_req_duration{audience:beta}': ['p(95)<500'],
    'http_req_duration{audience:rest}': ['p(95)<500'],
    'http_req_failed{audience:beta}': ['rate==0'],
    'http_req_failed{audience:rest}': ['rate==0'],
    'http_reqs{audience:beta}': ['count>0'],
    'http_reqs{audience:rest}': ['count>0'],
    'server_errors{audience:beta}': ['count==0'],
    'server_errors{audience:rest}': ['count==0'],
  },
};

const call = (audience) => {
  const { token, expected } = audiences[audience];
  const response = http.get(url, { headers: { Authorization: `Bearer ${token}` }, timeout: '5s' });
  serverErrors.add(response.status >= 500 || response.status === 0 ? 1 : 0);
  check(response, { [`${audience} gets ${expected}`]: (r) => r.status === expected });
  sleep(0.2);
};

export function beta() {
  call('beta');
}

export function rest() {
  call('rest');
}

export function handleSummary(data) {
  const metric = (name, audience, field) => {
    const entry = data.metrics[`${name}{audience:${audience}}`];
    return entry ? entry.values[field] : null;
  };
  const audience = (name) => ({
    expectedStatus: audiences[name].expected,
    requests: metric('http_reqs', name, 'count'),
    requestsPerSecond: metric('http_reqs', name, 'rate'),
    expectedStatusRate: metric('checks', name, 'rate'),
    unexpectedStatus: metric('checks', name, 'fails'),
    failedRate: metric('http_req_failed', name, 'rate'),
    serverErrors: metric('server_errors', name, 'count'),
    latencyMs: {
      avg: metric('http_req_duration', name, 'avg'),
      p50: metric('http_req_duration', name, 'med'),
      p90: metric('http_req_duration', name, 'p(90)'),
      p95: metric('http_req_duration', name, 'p(95)'),
      max: metric('http_req_duration', name, 'max'),
    },
  });
  return {
    '/tmp/beta.json': JSON.stringify({ url, duration, vusPerAudience: rate, beta: audience('beta'), rest: audience('rest') }, null, 2),
    stdout: `beta: ${JSON.stringify(audience('beta'))}\nrest: ${JSON.stringify(audience('rest'))}\n`,
  };
}
