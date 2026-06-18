# Wydziały + konfigurowalny routing — co dodano

Routing jest teraz **w pełni konfigurowalny z panelu admina**: tworzysz wydziały, a potem
przypisujesz kategorie zgłoszeń do wydziałów (kilka kategorii może iść do jednego wydziału).
Twoja lista posłużyła jako dane startowe (pełne nazwy wydziałów, **maile puste** — do uzupełnienia).
Pozycje 112 / awaria prądu / wspólnota zostały pominięte zgodnie z ustaleniem.

## Nowe encje (moduł routing)
- `Department` — wydział: `id, name (unikat), email, apiUrl`.
- `RoutingRule` — reguła: `category (unikat), departmentName, channel ('api'|'email')`.

## Nowe endpointy (web), zgodne z frontendowym adminService

### Wydziały — `/api/admin/departments`
- `GET` — lista `[{id,name,email,apiUrl}]`
- `POST` — utworzenie (body `{name,email,apiUrl}`)
- `PUT /{id}` — edycja
- `DELETE /{id}` — usunięcie

### Routing — `/api/admin/routing`
- `GET` — reguły `[{category,department,channel}]`
- `PUT` — zapis (body `{ "rules": [...] }`, upsert po kategorii)

### Skrzynka urzędu — `/api/admin/inbox`  (zmiana adresu!)
Wcześniejszy `/api/admin/routing/departments/...` przeniesiony tutaj, żeby nie kolidował
z konfiguracją routingu:
- `GET /departments/{nazwaWydzialu}/complaints[?status=...]` — zgłoszenia wydziału
- `PATCH /complaints/{id}/status` — potwierdzenie/zmiana statusu

Wszystkie pod `/api/admin/**` → wymagają roli ADMIN.

## Jak teraz działa routing zgłoszenia
`RoutingService.onComplaintCreated`:
1. szuka `RoutingRule` dla kategorii zgłoszenia → nazwa wydziału,
2. pobiera dane wydziału (email) z `Department`,
3. zapisuje `RouteDecision` (`departmentCode = nazwa wydziału`),
4. publikuje `ComplaintRoutedEvent` → notyfikacja + status ROUTED.

Brak reguły → fallback „Urząd Gminy". Skoro `departmentCode` = nazwa wydziału,
skrzynka urzędu działa po nazwie wydziału.

## Dane startowe (migracja V11) — mapowanie kategoria → wydział
- roads → Zarząd Dróg i Utrzymania Miasta we Wrocławiu
- transport → Miejskie Przedsiębiorstwo Komunikacyjne we Wrocławiu
- cleaning → Ekosystem Sp. z o.o.
- greenery → Zarząd Zieleni Miejskiej we Wrocławiu
- water → Miejskie Przedsiębiorstwo Wodociągów i Kanalizacji we Wrocławiu
- waste-burning, parking, no-entry → Straż Miejska Wrocławia
- illegal-dumping → Wojewódzki Inspektorat Ochrony Środowiska we Wrocławiu
- waterways → Państwowe Gospodarstwo Wodne Wody Polskie
- animals → Towarzystwo Opieki nad Zwierzętami we Wrocławiu
- hate-speech → Wrocławskie Centrum Sprawiedliwości Naprawczej
- railway → PKP Polskie Linie Kolejowe S.A.
- other → Urząd Miejski Wrocławia

Maile wszystkich wydziałów są puste — uzupełnij w panelu „Wydziały" lub w migracji.

## Uwaga o kategoriach „zwierzęta"
Twoja lista rozbija zwierzęta na 3 urzędy (ranne/martwe/bezdomne), ale backend ma jedną
kategorię `animals` → na starcie kieruje do jednego wydziału (TOZ). Rozróżnienie ranne/martwe
można doprecyzować później (osobne kategorie albo opis zgłoszenia).

Przykłady żądań: koniec `test-api.http` (sekcja „WYDZIAŁY I ROUTING").
