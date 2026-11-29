# Aktywny Obywatel – uruchomienie i budowanie projektu

Aplikacja webowa do zgłaszania problemów infrastrukturalnych (praca dyplomowa, Politechnika Wrocławska).

| Część | Katalog | Technologie |
|-------|---------|-------------|
| Backend | `aktywny-obywatel-backend` | Java 21, Spring Boot 3.4, Spring Modulith, PostgreSQL 16, Flyway, MinIO |
| Frontend | `aktywny-obywatel-frontend` | React 19, Vite, MUI, Leaflet |

## 1. Wymagania

- JDK 21 i Maven 3.9+ (systemowy; dołączony katalog `apache-maven-3.9.9` nie jest wymagany)
- Node.js 20+ i npm
- Docker + Docker Compose (PostgreSQL, MinIO, opcjonalnie cała aplikacja)
- Opcjonalnie: k6 (testy obciążeniowe), Cypress (instalowany przez npm)

## 2. Konfiguracja sekretów (`.env`)

Backend **nie uruchomi się** bez dwóch sekretów. Trzymamy je w pliku `.env` (jest w `.gitignore`, nie commitujemy go).

### 2.1. Utworzenie pliku

```powershell
cd aktywny-obywatel-backend
Copy-Item .env.example .env
```

### 2.2. Wygenerowanie sekretów

Każdy sekret ma mieć min. 32 znaki i być **inny**. Losowa wartość (48 bajtów, base64):

```powershell
$b = New-Object byte[] 48; [Security.Cryptography.RandomNumberGenerator]::Fill($b); [Convert]::ToBase64String($b)
```

Linux/macOS: `openssl rand -base64 48`. Polecenie wykonaj dwa razy i wklej wyniki do `.env`:

```
JWT_SECRET=<pierwsza wartość>
PHONE_HASH_KEY=<druga wartość>
```

### 2.3. Co oznaczają zmienne

| Zmienna | Wymagana | Opis |
|---------|----------|------|
| `JWT_SECRET` | tak | Klucz podpisu tokenów JWT (HS256). Zmiana unieważnia wszystkie wydane tokeny – użytkownicy muszą zalogować się ponownie. |
| `PHONE_HASH_KEY` | tak | Klucz HMAC-SHA256 do skrótów numerów telefonów. **Nie zmieniać** po uruchomieniu na prawdziwych danych (przestanie działać kontrola unikalności telefonu dla istniejących kont). |
| `SENDGRID_API_KEY` | nie | Klucz SendGrid. Bez niego e-maile (aktywacja, reset hasła, zmiana statusu) są tylko logowane. |
| `CORS_ALLOWED_ORIGINS` | nie | Dozwolone originy frontendu (REST + WebSocket), po przecinku. Domyślnie `http://localhost:5173`. |
| `FRONTEND_URL` | nie | Adres frontendu w linku resetu hasła. Domyślnie `http://localhost:5173`. |
| `INTEGRATION_ALLOWED_HOSTS` | nie | Hosty, do których wolno wysyłać integracje wychodzące (po przecinku). |
| `OUTBOUND_API_KEY` | nie | Klucz API dla wywołań wychodzących do instytucji. |

Plik `.env` jest czytany automatycznie: przez Docker Compose oraz przy lokalnym starcie przez `mvn spring-boot:run` (`spring.config.import` w `application.properties`). Zmienne środowiskowe systemu mają pierwszeństwo przed `.env`.

> Sekret, który kiedykolwiek trafił do repozytorium (np. dawny `jwt.secret`), traktuj jako skompromitowany i nie używaj go.

## 3. Uruchomienie w Dockerze (najprostsze)

```powershell
cd aktywny-obywatel-backend
docker compose up -d --build
```

Startuje PostgreSQL (5432), MinIO (9000, konsola 9001) i backend (HTTP 8080, HTTPS 8443). Migracje Flyway (V1–V21) wykonują się automatycznie. Compose odmówi startu, jeśli brakuje `JWT_SECRET` lub `PHONE_HASH_KEY`. Compose montuje też `config/firebase-credentials.json` (plik musi istnieć; Firebase nie jest aktywnie używany).

Frontend uruchamiamy osobno (pkt 5).

## 4. Backend lokalnie (bez kontenera aplikacji)

```powershell
cd aktywny-obywatel-backend
docker compose up -d postgres minio        # tylko infrastruktura
mvn -pl web -am spring-boot:run            # http://localhost:8080, https://localhost:8443
```

Budowanie i testy:

```powershell
mvn clean verify                           # kompilacja + wszystkie testy (testy integracyjne wymagają Dockera – Testcontainers)
mvn -pl web -am package -DskipTests        # sam JAR: web/target/web-1.0-SNAPSHOT.jar
mvn -pl web -am test -Dtest=AccountServiceTest,PhoneHasherTest   # wybrane testy
```

Uwagi:
- Jeśli ścieżka projektu zawiera znaki spoza ASCII (np. cyrylicę), agent JaCoCo może zawieść – dodaj `-Djacoco.skip=true`.
- Dokumentacja API: Swagger UI `https://localhost:8443/swagger-ui` (lub `http://localhost:8080/swagger-ui`), specyfikacja `/v3/api-docs`, opis kontraktu: `aktywny-obywatel-frontend/docs/API.md`.
- Testy obciążeniowe k6: zob. `aktywny-obywatel-backend/README.md`.

## 5. Frontend

```powershell
cd aktywny-obywatel-frontend
npm install
npm run dev          # http://localhost:5173
```

Dev-serwer Vite przekazuje `/api` i `/ws` (WebSocket) do backendu `http://localhost:8080`, więc `VITE_API_URL` w `.env` może pozostać pusty. Dla zdalnego backendu ustaw `VITE_API_URL=https://host:port` (wzór: `.env.example`) i dodaj adres frontendu do `CORS_ALLOWED_ORIGINS` backendu.

```powershell
npm run build        # produkcyjny build do dist/
npm run preview      # podgląd builda
npm run lint         # ESLint
npm test             # testy Vitest (watch); jednorazowo: npx vitest run
npm run cy:open      # testy E2E Cypress (backend i frontend muszą działać)
```

## 6. Szybki test po uruchomieniu

1. Otwórz `http://localhost:5173`, zarejestruj konto (telefon w formacie `+48123456789`).
2. Token aktywacyjny: wysłany e-mailem (bez SendGrid – w logach backendu), potem strona `/weryfikacja?token=...`.
3. Zaloguj się, utwórz zgłoszenie, sprawdź mapę, szczegóły zgłoszenia i panel dyskusji.

## 7. Najczęstsze problemy

| Objaw | Przyczyna / rozwiązanie |
|-------|--------------------------|
| `jwt.secret ... must be set` / `app.phone-hash-key ... must be set` | Brak lub zbyt krótki sekret w `.env`/środowisku (min. 32 znaki). |
| `required variable JWT_SECRET is missing` (Compose) | `.env` nie leży obok `docker-compose.yaml`. |
| Błąd CORS / odrzucone WebSocket | Origin frontendu nie występuje w `CORS_ALLOWED_ORIGINS`. |
| `Connection refused :5432` | Nie działa PostgreSQL – `docker compose up -d postgres minio`. |
| Testy Testcontainers nie startują | Docker nie jest uruchomiony. |
