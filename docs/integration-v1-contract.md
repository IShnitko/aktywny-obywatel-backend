# Kontrakt integracyjny v1 — `/api/v1/integration` (Faza 5)

Wersjonowany, stabilny kontrakt publicznej integracji portalu **Aktywny Obywatel**
dla zewnętrznych portali miejskich i superaplikacji mieszkańca.

- **Dokumentacja maszynowa (source of truth):** OpenAPI 3 via springdoc —
  grupa `integration-v1`: `/v3/api-docs/integrationV1` + Swagger UI `/swagger-ui.html`
  (osobna grupa „Integracja v1 — portale miejskie / superaplikacje").
- **Uwierzytelnienie:** nagłówek `X-Api-Key` (klucz instytucji; BCrypt w `departments.api_key_hash`,
  rotacja przez panel admina). Klucz ogranicza widok do zgłoszeń przypisanych instytucji.
- **Wersjonowanie:** numer wersji w ścieżce (`/api/v1/`). Zmiany łamiące → `/v2`;
  `v1` pozostaje stabilny. Wersja kontraktu również w odpowiedzi (`contractVersion`).

## Zasoby (JSON, camelCase, ISO-8601)

| Metoda | Ścieżka | Opis |
|---|---|---|
| GET | `/api/v1/integration/meta` | Discovery: wersja kontraktu, lista endpointów, cykl życia statusów, idempotencja |
| GET | `/api/v1/integration/reports?status=&q=&page=&size=` | Stronicowana lista zgłoszeń instytucji (PagedResponseDto) |
| GET | `/api/v1/integration/reports/{id}` | Pełny zasób zgłoszenia: status, historia (źródło zmian), adres + słownik statusów |
| GET | `/api/v1/integration/categories` | Słownik kategorii (odpowiednik `service_code` w Open311 GeoReport v2) |
| GET | `/api/v1/integration/statuses` | Słownik statusów kanonicznych cyklu życia |

## Cykl życia statusów (kanoniczny)

```
NEW → ROUTED → IN_PROGRESS → RESOLVED → ARCHIVED
```

Statusy zewnętrzne instytucji (własne słowniki, WF-85; Open311: `open`/`closed`)
mapowane są przez `StatusMappingService` — cofnięcie statusu i ARCHIVED z zewnątrz
są odrzucane z wpisem w `inbound_message_log`.

## Idempotencja i dostarczenie (WF-87, WNF-50)

Każde doręczenie zgłoszenia do instytucji (REST PUSH / Open311 / EMAIL) używa
klucza `Idempotency-Key` = `idem-complaint-{id}-{kod}` — niezmiennego między
próbami (ponowna wysyłka nie tworzy duplikatu sprawy). Odporny pipeline (Faza 5):

- **CircuitBreaker per instytucja** (`inst-<kod>`): próg 50%, okno 8 wywołań,
  OPEN na 60 s — awaria jednej instytucji nie zatrzymuje kolejki pozostałych;
- **Retry**: exponential backoff + jitter (500 ms, ×2.0, randomizacja 0.5),
  max 3 próby; ponawiane tylko błędy dostępności (timeout/transport/5xx/429);
- **TimeLimiter**: twarde 5 s na próbę;
- **Fallback e-mail**: automatyczny po wyczerpaniu prób / otwarciu obwodu
  (zdarzenie `DeliveryEmailFallbackEvent` → EmailSender, WF-26);
- **Rozliczalność**: pełna historia prób w `delivery` / `delivery_attempt`
  (SUCCESS / FAILED / TIMEOUT / CIRCUIT_OPEN / FALLBACK_EMAIL + status HTTP, czas).

## Adaptery instytucji (konfiguracja per wydział)

| Adapter | Opis |
|---|---|
| `REST_PUSH` | Kanoniczny JSON + nagłówki `X-Api-Key`/`Idempotency-Key` |
| `OPEN311` | GeoReport v2: `POST {apiUrl}/requests.{json\|xml}` + polling `GET {apiUrl}/requests/{id}.{fmt}` |
| `TEMPLATE` | Szablon pól z placeholderami `${pole}` (JSON/XML) |
| `EMAIL` | Powiadomienie e-mail (podstawowy lub awaryjny) |

Autoryzacja wychodząca: `API_KEY` (X-Api-Key) lub `OAUTH_CC` (OAuth 2.0
client_credentials — token cache'owany do `expires_in` z zapasem 60 s).
Konfiguracja: `GET/PUT /api/admin/institutions/{id}/integration`;
sekrety wyłącznie AES-256-GCM (`credentials_enc`).

## Narzędzia administratora

- `POST /api/admin/institutions/{id}/test-connection` — test dostępności i autoryzacji
  (SSRF-guard przed wywołaniem; OAuth weryfikowany pełnym przepływem tokena;
  wynik: `ok`, `reachable`, `authValid`, `httpStatus`, `latencyMs`).
- `GET /api/admin/integration/deliveries` — rejestr dostarczeń z rozliczeniem prób.
