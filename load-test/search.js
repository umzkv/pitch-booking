import http from 'k6/http';
import { check } from 'k6';

const baseUrl = __ENV.BASE_URL || 'http://localhost:8080';

export const options = {
  scenarios: {
    warmup: { executor: 'constant-vus', vus: 50, duration: '10s', tags: { phase: 'warmup' } },
    search: { executor: 'constant-vus', vus: 50, duration: '20s', startTime: '10s', tags: { phase: 'measured' } },
  },
  // Thresholds on tagged metrics also make k6 print them separately from the warm-up.
  thresholds: {
    'http_req_failed{phase:measured}': ['rate<0.001'],
    'http_req_duration{phase:measured}': ['p(95)<500'],
    'http_reqs{phase:measured}': ['count>0'],
  },
  summaryTrendStats: ['avg', 'med', 'p(95)', 'p(99)', 'max'],
};

// 3 surfaces x 3 orders x 5 pages = 45 distinct queries, as if visitors browse the first pages of the catalogue.
const surfaces = ['ARTIFICIAL_GRASS', 'NATURAL_GRASS', 'INDOOR'];
const orders = ['NAME', 'PRICE_ASC', 'PRICE_DESC'];

function pick(values) {
  return values[Math.floor(Math.random() * values.length)];
}

export default function () {
  const page = Math.floor(Math.random() * 5);
  const response = http.get(
    `${baseUrl}/api/v1/pitches?surfaceType=${pick(surfaces)}&sort=${pick(orders)}&page=${page}&size=20`,
    { tags: { name: 'search' } },
  );
  check(response, { 'status is 200': (r) => r.status === 200 });
}
