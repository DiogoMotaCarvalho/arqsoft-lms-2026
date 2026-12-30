import http from 'k6/http';

const validate = __ENV.VALIDATE === 'yes';

export const options = {
  scenarios: {
    books: {
      executor: 'constant-arrival-rate',
      rate: Number(__ENV.RATE || 10),
      timeUnit: '1s',
      duration: __ENV.DURATION || '30s',
      preAllocatedVUs: Number(__ENV.VUS || 20),
      maxVUs: Number(__ENV.MAX_VUS || 100),
    },
  },
  thresholds: validate ? { http_req_failed: ['rate<0.01'], http_req_duration: ['p(95)<500'] } : {},
  summaryTrendStats: ['avg', 'p(95)', 'max'],
};

const url = `${__ENV.BOOKS_URL}/api/books/${__ENV.ISBN}`;
const params = { headers: { Authorization: `Bearer ${__ENV.TOKEN}` }, timeout: '5s' };

export default function () {
  http.get(url, params);
}

export function handleSummary(data) {
  const value = (name, field) => (data.metrics[name] ? data.metrics[name].values[field] : null);
  return {
    '/tmp/summary.json': JSON.stringify({
      url,
      rate: Number(__ENV.RATE || 10),
      requests: value('http_reqs', 'count'),
      failedRate: value('http_req_failed', 'rate'),
      p95Ms: value('http_req_duration', 'p(95)'),
      maxMs: value('http_req_duration', 'max'),
    }),
  };
}
