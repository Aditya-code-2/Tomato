import http from 'k6/http';
import { check } from 'k6';

/**
 * Tomato Live — Concurrent SSE Tracking Connection Ramp
 *
 * NOTE: A single laptop CANNOT legitimately sustain 50k–500k concurrent TCP/SSE sockets
 * (ephemeral port limit ~65k, Tomcat max-connections=8192/node by default).
 * Use distributed k6 Operator on Kubernetes with multiple load-generator pods for
 * 50k / 100k / 500k target tests against a horizontally scaled gateway tier.
 *
 * Profiles (PROFILE env var):
 *   local -> 500 concurrent tracking snapshot polls
 *   50k   -> multi-node target documentation profile
 *   100k  -> multi-node target documentation profile
 *   500k  -> multi-node target documentation profile
 */

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const PROFILE = __ENV.PROFILE || 'local';

const TARGETS = {
  local: [{ duration: '15s', target: 100 }, { duration: '20s', target: 500 }, { duration: '10s', target: 0 }],
  '50k': [{ duration: '2m', target: 10000 }, { duration: '5m', target: 50000 }, { duration: '2m', target: 0 }],
  '100k': [{ duration: '3m', target: 25000 }, { duration: '5m', target: 100000 }, { duration: '2m', target: 0 }],
  '500k': [{ duration: '5m', target: 100000 }, { duration: '10m', target: 500000 }, { duration: '3m', target: 0 }],
};

export const options = {
  stages: TARGETS[PROFILE] || TARGETS.local,
  thresholds: {
    http_req_failed: ['rate<0.01'],
  },
};

export function setup() {
  const res = http.post(
    `${BASE_URL}/api/eval/actors`,
    JSON.stringify({ riders: 1, restaurants: 1, customers: 1, near: { lat: 28.6139, lng: 77.209 }, rider_capacity: 2 }),
    { headers: { 'Content-Type': 'application/json' } }
  );
  const actors = JSON.parse(res.body);
  const rest = actors.restaurants[0];
  const cust = actors.customers[0];
  const items = JSON.parse(http.get(`${BASE_URL}/api/restaurants/${rest.id}/menu`).body);

  const orderRes = http.post(
    `${BASE_URL}/api/orders`,
    JSON.stringify({
      restaurant_id: rest.id,
      items: [{ menu_item_id: items[0].id, quantity: 1 }],
      delivery_lat: 28.62,
      delivery_lng: 77.21,
    }),
    { headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${cust.token}` } }
  );
  const order = JSON.parse(orderRes.body);
  return { orderId: order.id, custToken: cust.token };
}

export default function (data) {
  const snapRes = http.get(`${BASE_URL}/api/orders/${data.orderId}/tracking-snapshot`, {
    headers: { Authorization: `Bearer ${data.custToken}` },
  });
  check(snapRes, { 'snapshot 200': (r) => r.status === 200 });
}
