import http from 'k6/http';
import { check, sleep } from 'k6';
import { Rate, Trend } from 'k6/metrics';

/**
 * Tomato Live — High-Frequency Rider GPS Ping Load Test
 *
 * Simulates N riders sending POST /api/riders/:id/location every 5 seconds
 * (e.g. 100 riders = 20 pings/s; 10,000 riders = 2,000 pings/s).
 *
 * Requires EVAL_HOOKS_ENABLED=true on target environment.
 * Run:
 *   k6 run -e BASE_URL=http://localhost:8080 -e RIDERS=100 -e DURATION=60s load-tests/k6/02-rider-gps-pings.js
 */

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const RIDERS = Number(__ENV.RIDERS || 100);
const DURATION = __ENV.DURATION || '60s';

const gpsErrors = new Rate('tomato_gps_errors');
const gpsLatency = new Trend('tomato_gps_ping_ms', true);

export const options = {
  scenarios: {
    gps_stream: {
      executor: 'constant-vus',
      vus: RIDERS,
      duration: DURATION,
    },
  },
  thresholds: {
    tomato_gps_errors: ['rate<0.01'],
    tomato_gps_ping_ms: ['p(50)<50', 'p(95)<150', 'p(99)<300'],
  },
};

export function setup() {
  const res = http.post(
    `${BASE_URL}/api/eval/actors`,
    JSON.stringify({
      riders: RIDERS,
      restaurants: 1,
      customers: 1,
      near: { lat: 28.6139, lng: 77.209 },
      rider_capacity: 2,
    }),
    { headers: { 'Content-Type': 'application/json' } }
  );
  check(res, { 'eval actors seeded': (r) => r.status === 200 });
  const body = JSON.parse(res.body);
  return { riders: body.riders };
}

export default function (data) {
  const idx = (__VU - 1) % data.riders.length;
  const rider = data.riders[idx];
  const jitterLat = 28.6139 + (Math.random() - 0.5) * 0.02;
  const jitterLng = 77.209 + (Math.random() - 0.5) * 0.02;

  const res = http.post(
    `${BASE_URL}/api/riders/${rider.id}/location`,
    JSON.stringify({
      lat: Number(jitterLat.toFixed(6)),
      lng: Number(jitterLng.toFixed(6)),
      timestamp: new Date().toISOString(),
      speed_kmh: 22.5,
    }),
    {
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${rider.token}`,
      },
      tags: { endpoint: 'rider_location' },
    }
  );

  gpsLatency.add(res.timings.duration);
  const ok = check(res, { 'gps 200': (r) => r.status === 200 });
  gpsErrors.add(!ok);

  sleep(5);
}
