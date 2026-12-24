import http from 'k6/http';
import { check, sleep } from 'k6';
import { Rate, Trend } from 'k6/metrics';

/**
 * Tomato Live — HTTP Smoke & Read-Path Load Test
 *
 * Profiles (via PROFILE env var):
 *   smoke  -> 50 VUs for 30s (local laptop)
 *   1k     -> 1,000 VUs ramp (staging)
 *   10k    -> 10,000 VUs ramp (distributed k6 / cloud runner)
 *
 * Run:
 *   k6 run -e BASE_URL=http://localhost:8080 -e PROFILE=smoke load-tests/k6/01-http-smoke-and-read.js
 */

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const PROFILE = __ENV.PROFILE || 'smoke';

const errorRate = new Rate('tomato_http_errors');
const healthLatency = new Trend('tomato_health_ms', true);
const catalogLatency = new Trend('tomato_catalog_ms', true);

const STAGES = {
  smoke: [
    { duration: '10s', target: 25 },
    { duration: '15s', target: 50 },
    { duration: '5s', target: 0 },
  ],
  '1k': [
    { duration: '30s', target: 250 },
    { duration: '1m', target: 1000 },
    { duration: '30s', target: 0 },
  ],
  '10k': [
    { duration: '2m', target: 2500 },
    { duration: '3m', target: 10000 },
    { duration: '1m', target: 0 },
  ],
};

export const options = {
  stages: STAGES[PROFILE] || STAGES.smoke,
  thresholds: {
    http_req_failed: ['rate<0.01'],
    tomato_http_errors: ['rate<0.01'],
    tomato_health_ms: ['p(95)<150', 'p(99)<300'],
    tomato_catalog_ms: ['p(95)<300', 'p(99)<600'],
  },
};

export default function () {
  const healthRes = http.get(`${BASE_URL}/actuator/health/liveness`, {
    tags: { endpoint: 'health' },
  });
  healthLatency.add(healthRes.timings.duration);
  const hOk = check(healthRes, { 'health 200': (r) => r.status === 200 });
  errorRate.add(!hOk);

  const listRes = http.get(`${BASE_URL}/api/restaurants?page=0&size=20`, {
    tags: { endpoint: 'restaurants' },
  });
  catalogLatency.add(listRes.timings.duration);
  const lOk = check(listRes, {
    'restaurants 200': (r) => r.status === 200,
  });
  errorRate.add(!lOk);

  sleep(0.5);
}
