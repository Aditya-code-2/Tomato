import http from 'k6/http';
import crypto from 'k6/crypto';
import { check, sleep } from 'k6';
import { Counter, Rate, Trend } from 'k6/metrics';

/**
 * Tomato Live — Dispatch Burst Stress Test (300 orders in 2 minutes)
 *
 * Full realistic E2E workflow:
 *   1. Seeds 100 riders (cap=2), 10 restaurants, 50 customers via POST /api/eval/actors
 *   2. Places 300 orders within 120s (2.5 orders/s sustained burst)
 *   3. Signs REAL HMAC-SHA256 payment.succeeded webhook for each order
 *   4. Restaurant marks each order READY (returns immediately; dispatch runs async via RabbitMQ)
 *   5. Verifies zero HTTP 5xx errors and tracks per-step latency
 *
 * Run:
 *   k6 run -e BASE_URL=http://localhost:8080 -e WEBHOOK_SECRET=whsec_aiopen_r2_test load-tests/k6/03-dispatch-burst-300-in-2m.js
 */

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const WEBHOOK_SECRET = __ENV.WEBHOOK_SECRET || 'whsec_aiopen_r2_test';
const TOTAL_ORDERS = Number(__ENV.TOTAL_ORDERS || 300);

const ordersCreated = new Counter('tomato_orders_created');
const ordersReady = new Counter('tomato_orders_ready');
const e2eErrors = new Rate('tomato_dispatch_burst_errors');
const placeLatency = new Trend('tomato_order_place_ms', true);
const webhookLatency = new Trend('tomato_webhook_ms', true);
const readyLatency = new Trend('tomato_ready_ms', true);

export const options = {
  scenarios: {
    dispatch_burst: {
      executor: 'shared-iterations',
      vus: 20,
      iterations: TOTAL_ORDERS,
      maxDuration: '2m',
    },
  },
  thresholds: {
    tomato_dispatch_burst_errors: ['rate<0.02'],
    tomato_order_place_ms: ['p(95)<500', 'p(99)<1200'],
    tomato_webhook_ms: ['p(95)<400', 'p(99)<900'],
    tomato_ready_ms: ['p(95)<300', 'p(99)<700'],
  },
};

export function setup() {
  const res = http.post(
    `${BASE_URL}/api/eval/actors`,
    JSON.stringify({
      riders: 100,
      restaurants: 10,
      customers: 50,
      near: { lat: 28.6139, lng: 77.209 },
      rider_capacity: 2,
    }),
    { headers: { 'Content-Type': 'application/json' } }
  );
  check(res, { 'eval actors seeded': (r) => r.status === 200 });
  const actors = JSON.parse(res.body);

  const menus = [];
  for (const rest of actors.restaurants) {
    const mRes = http.get(`${BASE_URL}/api/restaurants/${rest.id}/menu`);
    const items = JSON.parse(mRes.body);
    menus.push({ restaurantId: rest.id, token: rest.token, itemId: items[0].id, price: items[0].price });
  }
  return { customers: actors.customers, menus };
}

export default function (data) {
  const iter = __ITER;
  const cust = data.customers[iter % data.customers.length];
  const rest = data.menus[iter % data.menus.length];
  const idemKey = `k6-burst-${Date.now()}-${__VU}-${iter}`;

  // 1. Place order
  const placeRes = http.post(
    `${BASE_URL}/api/orders`,
    JSON.stringify({
      restaurant_id: rest.restaurantId,
      items: [{ menu_item_id: rest.itemId, quantity: 1 }],
      delivery_lat: 28.62 + (Math.random() - 0.5) * 0.01,
      delivery_lng: 77.21 + (Math.random() - 0.5) * 0.01,
    }),
    {
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${cust.token}`,
        'Idempotency-Key': idemKey,
      },
      tags: { step: 'place_order' },
    }
  );
  placeLatency.add(placeRes.timings.duration);
  const placedOk = check(placeRes, { 'order placed 201': (r) => r.status === 201 });
  if (!placedOk) {
    e2eErrors.add(1);
    return;
  }
  ordersCreated.add(1);
  const order = JSON.parse(placeRes.body);

  // 2. HMAC-SHA256 payment webhook
  const ts = Math.floor(Date.now() / 1000);
  const payload = JSON.stringify({
    id: `pay_k6_${order.id}`,
    type: 'payment.succeeded',
    data: { order_id: order.id, amount: Number(order.total_amount) },
  });
  const sigHex = crypto.hmac('sha256', WEBHOOK_SECRET, `${ts}.${payload}`, 'hex');
  const whRes = http.post(`${BASE_URL}/api/payments/webhook`, payload, {
    headers: {
      'Content-Type': 'application/json',
      'X-Signature': `t=${ts},v1=${sigHex}`,
    },
    tags: { step: 'payment_webhook' },
  });
  webhookLatency.add(whRes.timings.duration);
  const whOk = check(whRes, { 'webhook 200': (r) => r.status === 200 });
  if (!whOk) {
    e2eErrors.add(1);
    return;
  }

  // 3. Restaurant marks READY -> triggers async RabbitMQ dispatch immediately
  const readyRes = http.post(
    `${BASE_URL}/api/orders/${order.id}/status`,
    JSON.stringify({ status: 'READY' }),
    {
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${rest.token}`,
      },
      tags: { step: 'mark_ready' },
    }
  );
  readyLatency.add(readyRes.timings.duration);
  const readyOk = check(readyRes, { 'ready 200': (r) => r.status === 200 });
  if (!readyOk) {
    e2eErrors.add(1);
    return;
  }
  ordersReady.add(1);
  e2eErrors.add(0);

  sleep(0.25);
}
