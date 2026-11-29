import http from 'k6/http';
import { check, sleep } from 'k6';
import { Trend } from 'k6/metrics';

const baseUrl = __ENV.API_BASE_URL || 'http://localhost:8080';
const institutionUrl = __ENV.MOCK_INSTITUTION_URL || 'http://localhost:9090';
const deliveryLatency = new Trend('complaint_delivery_latency', true);

export const options = {
  scenarios: {
    complaint_to_institution: {
      executor: 'constant-vus',
      vus: 10,
      duration: '2m',
    },
  },
  thresholds: {
    complaint_delivery_latency: ['p(95)<5000'],
  },
};

export default function () {
  const complaint = {
    title: `k6 report ${__VU}-${__ITER}`,
    address: {
      displayName: 'Rynek, Wrocław',
      latitude: 51.1,
      longitude: 17.0,
      osmPlaceId: 111,
      street: 'Rynek',
      houseNumber: '1',
      city: 'Wrocław',
      postalCode: '50-001',
      country: 'Poland',
    },
    category: 'roads',
    description: 'k6 delivery latency check',
    urgent: false,
    userId: null,
  };
  const createdAt = Date.now();
  const createResponse = http.post(
    `${baseUrl}/api/complaints`,
    JSON.stringify(complaint),
    { headers: { 'Content-Type': 'application/json' } },
  );
  check(createResponse, { 'complaint created': (r) => r.status === 201 });
  if (createResponse.status !== 201) return;

  const complaintId = createResponse.json('id');
  const search = JSON.stringify({
    requestPattern: {
      method: 'POST',
      url: '/api/mock-institution',
      bodyPatterns: [{
        matchesJsonPath: {
          expression: '$.complaintId',
          equalTo: String(complaintId),
        },
      }],
    },
  });
  const deadline = createdAt + 5000;

  while (Date.now() < deadline) {
    const delivery = http.post(`${institutionUrl}/__admin/requests/count`, search, {
      headers: { 'Content-Type': 'application/json' },
    });
    if (delivery.status === 200 && delivery.json('count') > 0) {
      deliveryLatency.add(Date.now() - createdAt);
      check(true, { 'mock institution received complaint': (value) => value });
      return;
    }
    sleep(0.1);
  }

  check(false, { 'mock institution received complaint within 5 seconds': (value) => value });
}
