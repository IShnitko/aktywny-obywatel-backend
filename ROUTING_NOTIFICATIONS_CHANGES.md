# Routing & Notifications — zmiany naniesione na wersję dev

Zmiany dopasowano do architektury dev (status zgłoszenia na `Complaint` + historia
`complaint_status_history`, JWT/Security, role ADMIN). **Nie zmieniono schematu bazy**,
więc nie ma nowej migracji Flyway i `ddl-auto=validate` nadal przejdzie.

## Co dodano / zmieniono

### events
- `ComplaintRoutedEvent` — dodano pole `departmentCode` (potrzebne do filtrowania per urząd).
- `ComplaintStatusChangedEvent` — NOWY event publikowany przy zmianie statusu przez urząd.

### routing
- **Naprawiono błąd**: w `RoutingService` argumenty `ComplaintRoutedEvent` były podane
  w odwrotnej kolejności (email trafiał do pola name). Teraz poprawnie + dochodzi `departmentCode`.
- `RouteDecisionRepository` — `findByDepartmentCode`, `findByComplaintId`.
- `RoutingService` — metody: `getComplaintIdsForDepartment`, `getDecisionForComplaint`,
  `belongsToDepartment`.

### complaints
- `ComplaintsService.getByIds(ids, statusFilter)` — zgłoszenia dla widoku urzędu (filtr statusu).
- `ComplaintsService.changeStatusByDepartment(...)` — zmiana statusu przez urząd:
  zapisuje wpis w historii ze źródłem `DEPARTMENT:<KOD>` i publikuje `ComplaintStatusChangedEvent`.

### web
- `controller/admin/RoutingController` — REST panelu urzędu (pod `/api/admin/**`, więc rola ADMIN):
  - `GET  /api/admin/routing/departments/{kod}/complaints[?status=...]` — lista zgłoszeń urzędu
  - `PATCH /api/admin/routing/complaints/{id}/status` — potwierdzenie/zmiana statusu

### notifications
- `SendGridConfig` — bean `SendGrid` tworzony warunkowo (tylko gdy ustawiony `sendgrid.api-key`).
- `EmailSender` — wysyła przez SendGrid jeśli skonfigurowany, inaczej loguje treść (działa bez klucza).
- `NotificationsService` — realna wysyłka maila o skierowaniu (`ComplaintRoutedEvent`)
  oraz NOWY nasłuch `ComplaintStatusChangedEvent` (powiadomienie o potwierdzeniu/zmianie statusu).

### testy
- Zaktualizowano konstrukcje `ComplaintRoutedEvent` (4 argumenty) w testach
  `ComplaintStatusUpdaterTest` i `AnalyticsServiceTest`.

## Kody urzędów (mapowanie z kategorii)
`road→ROADS`, `lighting→LIGHTS`, `garbage→WASTE`, pozostałe `→GENERAL`.

## Przepływ
```
POST /api/complaints
  → ComplaintCreatedEvent
     → RoutingService: zapis RouteDecision + ComplaintRoutedEvent(.. departmentCode)
        → ComplaintStatusUpdater: status complaint = ROUTED
        → NotificationsService: mail do urzędu (lub log)
        → AnalyticsService: statystyki

GET  /api/admin/routing/departments/ROADS/complaints      (token ADMIN)
PATCH /api/admin/routing/complaints/{id}/status {"status":"RESOLVED","comment":"..."}
  → ComplaintsService: zmiana statusu + wpis w historii (source=DEPARTMENT:ROADS)
     → ComplaintStatusChangedEvent
        → NotificationsService: mail o zmianie statusu (lub log)
```

Przykłady żądań dopisane na końcu `test-api.http` (sekcja ROUTING / PANEL URZĘDU).
Token ADMIN uzyskasz logując się kontem z `is_admin=true` (`POST /api/auth/login`) i wstawiasz w `{{admin_token}}`.
```
```
