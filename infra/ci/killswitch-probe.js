import http from 'k6/http';
import { sleep } from 'k6';
import { Counter, Gauge } from 'k6/metrics';

export const options = {
  vus: 1,
  iterations: 1,
};

const url = `${__ENV.BOOKS_URL}/api/books/${__ENV.ISBN}/summary`;
const params = { headers: { Authorization: `Bearer ${__ENV.TOKEN}` }, timeout: '5s' };
const maxMs = Number(__ENV.MAX_SECONDS || 60) * 1000;
const okResponses = new Counter('summary_ok');
const notFoundResponses = new Counter('summary_not_found');
const lastOkMs = new Gauge('summary_last_ok_ms');
const first404Ms = new Gauge('summary_first_404_ms');

export default function () {
  const startMs = Date.now();
  let notFound = false;
  while (!notFound && Date.now() - startMs < maxMs) {
    const response = http.get(url, params);
    if (response.status === 200) {
      okResponses.add(1);
      lastOkMs.add(Date.now());
    } else if (response.status === 404) {
      notFoundResponses.add(1);
      first404Ms.add(Date.now());
      notFound = true;
    }
    sleep(0.1);
  }
}

export function handleSummary(data) {
  const value = (name, field) => (data.metrics[name] ? data.metrics[name].values[field] : null);
  return {
    '/tmp/probe.json': JSON.stringify({
      url,
      requests: value('http_reqs', 'count'),
      ok: value('summary_ok', 'count'),
      notFound: value('summary_not_found', 'count'),
      lastOkMs: value('summary_last_ok_ms', 'value'),
      first404Ms: value('summary_first_404_ms', 'value'),
    }),
  };
}
