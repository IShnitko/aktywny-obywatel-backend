# Aktywny Obywatel Backend

## Load tests

Install [k6](https://k6.io/docs/get-started/installation/) and run the backend with PostgreSQL and MinIO. Start the mock institution with `docker run --rm -p 9090:8080 -v "${PWD}\load-tests\k6\wiremock\mappings:/home/wiremock/mappings" wiremock/wiremock:3.9.2`. Configure the department for category `roads` with `api_url=http://localhost:9090/api/mock-institution` and allow `localhost` in `INTEGRATION_ALLOWED_HOSTS`.

Run `k6 run load-tests/k6/api.js`, `k6 run load-tests/k6/discussion-websocket.js`, or `k6 run load-tests/k6/complaint-delivery.js`. Override `API_BASE_URL`, `WS_URL`, and `MOCK_INSTITUTION_URL` when the services are not on their default local URLs.
