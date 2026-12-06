# Aktywny Obywatel Backend

Java 21, Spring Boot 3.4, Spring Modulith (moduły: common, events, users, complaints, routing, notifications, analytics, community, web), PostgreSQL + Flyway (V1–V28), MinIO (S3) or local-disk attachment storage.

## Run

`mvn -pl web -am spring-boot:run` (HTTPS 8443, HTTP 8080). Requires PostgreSQL and MinIO (see `docker-compose`).

Environment variables: `JWT_SECRET` and `PHONE_HASH_KEY` (**required**, min. 32 characters each; the application refuses to start without them; phone numbers are stored as HMAC-SHA256 with `PHONE_HASH_KEY` – changing it invalidates phone uniqueness checks for existing users), `CORS_ALLOWED_ORIGINS` (comma-separated, used for REST CORS and WebSocket origins, default `http://localhost:5173`), `FRONTEND_URL` (link in password-reset e-mail, default `http://localhost:5173`), `SENDGRID_API_KEY` (without it e-mails are only logged), `INTEGRATION_ALLOWED_HOSTS`, `OUTBOUND_API_KEY`.

## API

OpenAPI: `/v3/api-docs`, Swagger UI: `/swagger-ui`. Contract description: `aktywny-obywatel-frontend/docs/API.md`.

## Load tests

Install [k6](https://k6.io/docs/get-started/installation/) and run the backend with PostgreSQL and MinIO. Start the mock institution with `docker run --rm -p 9090:8080 -v "${PWD}\load-tests\k6\wiremock\mappings:/home/wiremock/mappings" wiremock/wiremock:3.9.2`. Configure the department for category `roads` with `api_url=http://localhost:9090/api/mock-institution` and allow `localhost` in `INTEGRATION_ALLOWED_HOSTS`.

Run `k6 run load-tests/k6/api.js`, `k6 run load-tests/k6/discussion-websocket.js`, or `k6 run load-tests/k6/complaint-delivery.js`. Override `API_BASE_URL`, `WS_URL`, and `MOCK_INSTITUTION_URL` when the services are not on their default local URLs.
