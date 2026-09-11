import http from 'k6/http';
import { check } from 'k6';
import { uuidv4 } from 'https://jslib.k6.io/k6-utils/1.4.0/index.js';

export const options = {
  scenarios: {
    flash_sale_surge: {
      executor: 'ramping-vus',
      startVUs: 0,
      stages: [
        { duration: '30s', target: 500 },  // Ramp up to 500 concurrent users
        { duration: '30s', target: 1000 }, // Push to 1000
        { duration: '30s', target: 3000 }, // Find the breaking point at 3000
        { duration: '30s', target: 0 },    // Ramp down to let the system recover
      ],
    },
  },
  thresholds: {
    // 95% of requests must finish within 300ms, otherwise the test fails
    http_req_duration: ['p(95)<300'],
  },
};

export default function () {
  const url = 'http://localhost:8080/api/v1/flash-sales/summer_sale/orders';

  // Generate a unique idempotency key for every single request
  const payload = JSON.stringify({
    productId: 'prod_88392',
    quantity: 1,
    idempotencyKey: uuidv4(),
  });

  const params = {
    headers: {
      'Content-Type': 'application/json',
      'X-User-Id': `user_${__VU}`, // __VU is the current Virtual User ID
    },
  };

  const res = http.post(url, payload, params);

  // Verify the response is either a 202 (Success) or 409 (Sold Out)
  check(res, {
    'handled gracefully': (r) => r.status === 202 || r.status === 409,
  });
}