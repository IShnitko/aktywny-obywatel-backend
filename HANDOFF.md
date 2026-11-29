# HANDOFF – zadania dla agenta AI na maszynie z pełnym środowiskiem

Kontekst: praca dyplomowa „Aktywny Obywatel” (Politechnika Wrocławska). Kod i dokumentacja zostały zsynchronizowane, ale na poprzedniej maszynie **nie było** Node.js/npm ani Dockera, więc część rzeczy nie została uruchomiona. Zadaniem jest ich weryfikacja i naprawa ewentualnych błędów.

Repozytoria: `aktywny-obywatel-backend` (master) i `aktywny-obywatel-frontend` (main). Pełna instrukcja uruchomienia: `docs/PROJECT_SETUP.md` (backend repo).

## Wymagane narzędzia
JDK 21, Maven 3.9+, Node.js 20+, npm, Docker + Compose, (opcjonalnie) k6.

## Co zostało zmienione (skrót)
Backend:
- Reset hasła (`POST /api/auth/request-password-reset`, `/confirm-password-reset`), zmiana hasła, edycja profilu, preferencje powiadomień (`/api/users/...`), `GET/DELETE /api/admin/users`; migracja `V21__password_reset_notification_preferences.sql`; `AccountService`.
- Telefon: HMAC-SHA256 (`PhoneHasher`, klucz `PHONE_HASH_KEY`) zamiast MD5.
- `JWT_SECRET` wyłącznie ze zmiennej środowiskowej (min. 32 znaki, bez wartości domyślnej).
- CORS i WebSocket ograniczone do `CORS_ALLOWED_ORIGINS`.
- `SendGridConfig`: bean tylko przy niepustym kluczu; `Dockerfile`: dodano `community/pom.xml`; `application.properties` czyta `.env`.
Frontend:
- `discussionService.js` + `components/Discussion/DiscussionPanel.jsx` (klient WebSocket na stronie zgłoszenia), proxy `/ws` w `vite.config.js`.
- `ProfileSettingsPage.jsx` (ładowanie preferencji, pole e-mail zablokowane), regex telefonu `\d{9,14}`, `docs/API.md` przepisany.

## Zadania (w tej kolejności)

### 1. Konfiguracja
```powershell
cd aktywny-obywatel-backend
Copy-Item .env.example .env
# wygeneruj 2 różne sekrety i wpisz do JWT_SECRET oraz PHONE_HASH_KEY:
$b = New-Object byte[] 48; [Security.Cryptography.RandomNumberGenerator]::Fill($b); [Convert]::ToBase64String($b)
```
`docker-compose.yaml` montuje `config/firebase-credentials.json` – jeśli pliku brak, utwórz `config/firebase-credentials.json` z zawartością `{}` albo usuń montowanie (Firebase nie jest używany).

### 2. Backend
```powershell
mvn clean verify
```
Wymaga Dockera (Testcontainers: `PhaseSevenPostgresIntegrationTest`, `ComplaintIntegrationTest`, `AddressIntegrationTest`). Szczególnie sprawdź, że migracja **V21** przechodzi na prawdziwym PostgreSQL i że `spring.jpa.hibernate.ddl-auto=validate` nie zgłasza błędów dla nowych encji (`PasswordResetToken`, `NotificationPreferences`, `User.createdAt`). Przy ścieżce z nie-ASCII znakami użyj `-Djacoco.skip=true`.
Dodatkowo (brakujące testy, do uzupełnienia): MockMvc dla `AuthController` (reset hasła), `UserController` (profil/hasło/powiadomienia), `AdminUserController`.

### 3. Frontend
```powershell
cd aktywny-obywatel-frontend
npm install
npx vitest run
npm run lint
npm run build
```
Napraw wszelkie błędy. Szczególnie: `ProfileSettingsPage.test.jsx` (nowy mock `getNotificationPreferences`), `discussionService.test.js` (nowy), `RegisterPage.test.jsx`. Dodaj test komponentu `DiscussionPanel` (mock `discussionService`).

### 4. Test end-to-end
```powershell
cd aktywny-obywatel-backend; docker compose up -d --build        # lub: docker compose up -d postgres minio; mvn -pl web -am spring-boot:run
cd ../aktywny-obywatel-frontend; npm run dev                      # http://localhost:5173
npm run cy:open                                                   # Cypress: auth.cy.js, admin.cy.js
```
Ręcznie sprawdź: rejestracja → weryfikacja → logowanie → zgłoszenie z załącznikiem → reset hasła (link w logach backendu, gdy brak `SENDGRID_API_KEY`) → zmiana hasła → preferencje powiadomień → panel admina (użytkownicy, departamenty) → dyskusja WebSocket na stronie zgłoszenia (dwie karty przeglądarki).

### 5. Testy obciążeniowe (opcjonalnie)
Zob. `README.md` w backendzie (`k6 run load-tests/k6/api.js`, itd.).

## Znane ograniczenia / do decyzji
- Dyskusja WebSocket jest publicznym relayem (bez zapisu i bez uwierzytelniania); pole `author` ustawia klient.
- Telefon nie jest zwracany w profilu (przechowywany tylko jako skrót).
- Zmiana adresu e-mail jest celowo niewspierana (backend zwraca 400).
- Stary `jwt.secret` był w historii gita – uznaj go za skompromitowany (nie używaj; ewentualnie wyczyść historię).
- Pozostałe rzeczy do ewentualnego sprzątnięcia: pusty folder `aktywny-obyватel-backend` (cyrylica w nazwie) w katalogu nadrzędnym, `frontend/README.md` to szablon Vite, `PHASE_STATUS.md` jest po rosyjsku i nieaktualny.

## Zasady
Zmiany minimalne i chirurgiczne; nie commituj `.env` ani sekretów; po zmianie kontraktu zaktualizuj `aktywny-obywatel-frontend/docs/API.md`. Dokument dyplomowy (`2_Karta_Shnitko (1).docx`) jest poza repozytoriami.
