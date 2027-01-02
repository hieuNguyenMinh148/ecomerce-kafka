// Load test through the gateway: anonymous catalog browsing and checkout until the saga decides.
// Creates real data (a category, a product, stock, a customer, orders). Local environments only.
import http from 'k6/http';
import { check, fail, sleep } from 'k6';
import { Rate, Trend } from 'k6/metrics';

const BASE = __ENV.BASE_URL || 'http://localhost:8080';
const DURATION = __ENV.DURATION || '2m';
// The gateway limits each client; stay below it or the test only measures 429 answers.
const BROWSE_RATE = Number(__ENV.BROWSE_RATE || 10); // iterations/s, 2 requests each
const ORDER_RATE = Number(__ENV.ORDER_RATE || 2);

const sagaTime = new Trend('saga_decision_ms', true);
const undecided = new Rate('saga_undecided');

export const options = {
  scenarios: {
    browse: { executor: 'constant-arrival-rate', exec: 'browse', rate: BROWSE_RATE, timeUnit: '1s',
      duration: DURATION, preAllocatedVUs: 20, maxVUs: 100 },
    checkout: { executor: 'constant-arrival-rate', exec: 'checkout', rate: ORDER_RATE, timeUnit: '1s',
      duration: DURATION, preAllocatedVUs: 20, maxVUs: 100 },
  },
  // Starting targets, not measured results: adjust after a first run.
  thresholds: {
    'http_req_duration{scenario:browse}': ['p(95)<500'],
    'http_req_failed{scenario:browse}': ['rate<0.01'],
    'http_req_duration{name:create_order}': ['p(95)<1000'],
    'http_req_failed{scenario:checkout}': ['rate<0.01'],
    saga_decision_ms: ['p(95)<15000'],
    saga_undecided: ['rate<0.01'],
  },
};

function params(token, extra, name) {
  const headers = { 'Content-Type': 'application/json', ...extra };
  if (token) headers.Authorization = `Bearer ${token}`;
  return name ? { headers, tags: { name } } : { headers };
}

function post(path, body, token) {
  const res = http.post(`${BASE}${path}`, JSON.stringify(body), params(token));
  if (res.status >= 300) fail(`setup: POST ${path} -> ${res.status} ${res.body}`);
  return res.body ? res.json() : null;
}

export function setup() {
  if (!__ENV.ADMIN_EMAIL || !__ENV.ADMIN_PASSWORD) fail('set ADMIN_EMAIL and ADMIN_PASSWORD');
  const run = Date.now();
  const admin = post('/api/auth/login', { email: __ENV.ADMIN_EMAIL, password: __ENV.ADMIN_PASSWORD }).accessToken;
  const category = post('/api/admin/categories',
    { name: `Load ${run}`, slug: `load-${run}`, sortOrder: 0, active: true }, admin);
  const product = post('/api/admin/products', { sku: `LOAD-${run}`, name: 'Load Shirt', description: 'k6',
    price: 199000, currency: 'VND', categoryId: category.id, status: 'ACTIVE', images: [] }, admin);

  // The stock row appears after inventory-service consumed the product event.
  let stocked = false;
  for (let i = 0; i < 30 && !stocked; i++) {
    sleep(1);
    stocked = http.post(`${BASE}/api/admin/inventory/${product.id}/adjust`,
      JSON.stringify({ delta: 100000, reason: 'load test' }), params(admin)).status === 200;
  }
  if (!stocked) fail('setup: could not add stock');

  const customer = { email: `k6-${run}@example.test`, password: 'Passw0rd123' };
  post('/api/auth/register', { ...customer, fullName: 'Load Test' });
  // The access token lives 15 minutes: keep DURATION below that.
  return { productId: product.id, token: post('/api/auth/login', customer).accessToken };
}

export function browse(data) {
  check(http.get(`${BASE}/api/products`, params(null, {}, 'list_products')), { 'list 200': (r) => r.status === 200 });
  check(http.get(`${BASE}/api/products/${data.productId}`, params(null, {}, 'get_product')),
    { 'detail 200': (r) => r.status === 200 });
}

export function checkout(data) {
  const body = JSON.stringify({
    items: [{ productId: data.productId, quantity: 1 }],
    shippingAddress: { recipientName: 'Load Test', phone: '0901234567', addressLine: '1 Main St', province: 'HCM' },
  });
  const started = Date.now();
  const created = http.post(`${BASE}/api/orders`, body,
    params(data.token, { 'Idempotency-Key': `k6-${__VU}-${__ITER}-${started}` }, 'create_order'));
  if (!check(created, { 'order accepted': (r) => r.status === 202 })) return;

  const id = created.json('id');
  for (let i = 0; i < 30; i++) {
    sleep(1);
    const res = http.get(`${BASE}/api/orders/${id}`, params(data.token, {}, 'get_order'));
    if (res.status === 200 && res.json('order.status') !== 'PENDING') {
      sagaTime.add(Date.now() - started);
      undecided.add(false);
      return;
    }
  }
  undecided.add(true);
}
