import http from 'k6/http';
import { check } from 'k6';

const baseUrl = __ENV.API_BASE_URL || 'http://localhost:8080';

export const options = {
  scenarios: {
    general_api: {
      executor: 'constant-vus',
      vus: 20,
      duration: '2m',
      exec: 'generalApi',
    },
    community: {
      executor: 'constant-vus',
      vus: 100,
      duration: '2m',
      exec: 'communityApi',
    },
  },
  thresholds: {
    http_req_duration: ['p(95)<2000'],
    'http_req_duration{scenario:community}': ['p(95)<500'],
  },
};

export function generalApi() {
  const response = http.get(`${baseUrl}/api/analytics`);
  check(response, { 'analytics API returns 200': (r) => r.status === 200 });
}

export function communityApi() {
  const response = http.get(`${baseUrl}/api/complaints?page=0&size=20`);
  check(response, { 'community API returns 200': (r) => r.status === 200 });
}
