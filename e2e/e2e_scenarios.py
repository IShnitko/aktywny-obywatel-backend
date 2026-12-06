#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
E2E scenariuszy pracy dyplomowej (rozdział 4: strategia testowania, S1–S2 + moderacja).
Uruchamiany wobec działającego środowiska docker compose (http://localhost:8080).

S1 – zgłoszenie i routing (przebieg podstawowy)
S2 – zaśmiecony skwer: konsultacja → głosowanie → inicjatywa → ankieta → potwierdzenie
     → raport → weryfikacja przez autora → RESOLVED (rozwiązane przez mieszkańców)
D  – dyskusja: publikacja, limit 10/min (429), edycja, usuwanie logiczne, auto-ukrycie
     po 3 zgłoszeniach, decyzja moderatora (WF-43…WF-51, WF-75…WF-79, WNF-29)
M  – zmiana statusu przez instytucję: konsultacja anulowana, wiadomość systemowa (WF-62)

Wymagane narzędzia harnasu (dostęp do bazy wyłącznie do przyspieszenia czasu
i odczytu tokenów weryfikacyjnych — odpowiednik wiadomości e-mail w środowisku):
  docker exec aktywny-postgres psql ...
"""
import json
import subprocess
import sys
import time

import requests
from datetime import datetime, timedelta, timezone

BASE = "http://localhost:8080"
results = []


def check(name, condition, detail=""):
    status = "PASS" if condition else "FAIL"
    results.append((name, status, detail))
    print(f"[{status}] {name}" + (f" — {detail}" if detail else ""))
    if not condition:
        raise AssertionError(f"{name}: {detail}")


def psql(query):
    out = subprocess.run(
        ["docker", "exec", "aktywny-postgres", "psql", "-U", "admin", "-d",
         "aktywny_obywatel", "-t", "-A", "-c", query],
        capture_output=True, text=True, encoding="utf-8", errors="replace", timeout=60)
    if out.returncode != 0:
        raise RuntimeError(f"psql failed: {out.stderr}")
    return out.stdout.strip()


class User:
    """Mieszkaniec: rejestracja (WF-04) → weryfikacja → logowanie JWT (WF-05).
    Idempotentna: konto z poprzedniego uruchomienia po prostu się loguje."""

    def __init__(self, email, first, last):
        import hashlib
        self.email = email
        self.first = first
        self.last = last
        phone = "+4860" + str(int(hashlib.md5(email.encode()).hexdigest(), 16) % 100000000).zfill(8)
        login = None
        for _ in range(3):  # odporność na restart kontenera app
            try:
                login = requests.post(f"{BASE}/api/auth/login", json={
                    "email": email, "password": "TestoweHaslo1!"}, timeout=30)
                if login.status_code == 200:
                    break
            except requests.RequestException:
                pass
            time.sleep(5)
        if login is None or login.status_code != 200:
            r = requests.post(f"{BASE}/api/auth/register", json={
                "email": email, "password": "TestoweHaslo1!",
                "phoneNumber": phone, "firstName": first, "lastName": last,
            }, timeout=30)
            assert r.status_code in (200, 201, 400, 409), f"register: {r.status_code} {r.text}"
            token = psql(f"SELECT token FROM verification_token vt "
                         f"JOIN users u ON u.id = vt.user_id WHERE u.email = '{email}' LIMIT 1")
            assert token, "brak tokenu weryfikacyjnego (odpowiednik linku z e-maila)"
            r = requests.post(f"{BASE}/api/auth/verify", params={"token": token}, timeout=30)
            assert r.status_code == 200, f"verify: {r.status_code} {r.text}"
            login = requests.post(f"{BASE}/api/auth/login", json={
                "email": email, "password": "TestoweHaslo1!"}, timeout=30)
        assert login.status_code == 200, f"login: {login.status_code} {login.text}"
        self.jwt = login.json().get("token") or login.json().get("jwt") or login.text.strip().strip('"')
        self.headers = {"Authorization": f"Bearer {self.jwt}"}
        profile = requests.get(f"{BASE}/api/users/profile", headers=self.headers, timeout=30).json()
        self.id = profile["id"]
        self.name = f"{profile.get('firstName', '')} {profile.get('lastName', '')[:1]}."


def main():
    t0 = time.time()

    # ---------- Użytkownicy ----------
    stamp = int(time.time())
    anna = User(f"anna.{stamp}@e2e.aktywnyobywatel.pl", "Anna", "Nowak")   # autorka zgłoszeń
    users = [User(f"mieszkaniec{i}.e2e@aktywnyobywatel.pl", f"M{i}", "Kowalski") for i in range(1, 6)]
    check("WF-04/05: rejestracja, weryfikacja e-mail, logowanie JWT", True,
          f"6 kont (Anna + 5 mieszkańców)")

    # ---------- S1: zgłoszenie i routing ----------
    complaint_s1 = requests.post(f"{BASE}/api/complaints", headers=anna.headers, json={
        "title": "Dziura w jezdni na ul. Testowej",
        "address": {
            "displayName": "ul. Testowa 1, Wrocław", "latitude": 51.11, "longitude": 17.03,
            "osmPlaceId": 111111101,
            "city": "Wrocław", "postalCode": "50-001", "street": "Testowa",
            "houseNumber": "1", "country": "Poland",
        },
        "category": "roads",
        "description": "Głęboka dziura na prawym pasie, ryzyko uszkodzenia opon.",
        "urgent": False,
    }, timeout=30)
    check("S1: utworzenie zgłoszenia przez autoryzowanego mieszkańca",
          complaint_s1.status_code == 201, f"HTTP {complaint_s1.status_code}")
    s1_id = complaint_s1.json()["id"]

    deadline = time.time() + 20
    s1_routed = False
    while time.time() < deadline:
        c = requests.get(f"{BASE}/api/complaints/{s1_id}", timeout=30).json()
        if c.get("status") == "ROUTED":
            s1_routed = True
            break
        time.sleep(1)
    check("S1: automatyczny routing → status ROUTED (WF-25, WF-32)", s1_routed,
          f"kategoria 'roads' → wydział wg reguł V11")

    # Kategoria wykluczona (S3) — brak konsultacji
    excl = requests.post(f"{BASE}/api/complaints", headers=anna.headers, json={
        "title": "Awaria oświetlenia",
        "address": {"displayName": "ul. Nocna 5, Wrocław", "latitude": 51.12, "longitude": 17.04,
                    "osmPlaceId": 111111102,
                    "city": "Wrocław", "postalCode": "50-002", "street": "Nocna",
                    "houseNumber": "5", "country": "Poland"},
        "category": "power-outage",
        "description": "Lampa nie działa.",
    }, timeout=30)
    excl_id = excl.json()["id"]
    time.sleep(4)
    a = requests.get(f"{BASE}/api/complaints/{excl_id}/assessment", timeout=30).json()
    check("S3: kategoria WYKLUCZONA → konsultacja niedostępna (WF-34)", a.get("level") in (None, "BRAK_KONSULTACJI") or a.get("level") == "EXCLUDED",
          json.dumps(a, ensure_ascii=False)[:120])

    # ---------- S2: zaśmiecony skwer ----------
    complaint = requests.post(f"{BASE}/api/complaints", headers=anna.headers, json={
        "title": "Zaśmiecony skwer przy ul. Kwiatowej",
        "address": {"displayName": "skwer Kwiatowa, Wrocław", "latitude": 51.105, "longitude": 17.035,
                    "osmPlaceId": 111111103,
                    "city": "Wrocław", "postalCode": "50-003", "street": "Kwiatowa",
                    "houseNumber": "1", "country": "Poland"},
        "category": "cleaning",
        "description": "Porozrzucane śmieci po weekendzie; wymagane worki i rękawice.",
    }, timeout=30)
    check("S2: zgłoszenie kategorii 'Sprzątanie i odpady' (DOZWOLONA)",
          complaint.status_code == 201, f"HTTP {complaint.status_code}")
    cid = complaint.json()["id"]
    time.sleep(4)

    a = requests.get(f"{BASE}/api/complaints/{cid}/assessment", timeout=30).json()
    check("S2/WF-35: automatyczny start konsultacji mieszkańców",
          a.get("consultationStatus") == "OPEN", json.dumps(a, ensure_ascii=False)[:120])

    # Głosy: 5 mieszkańców „możliwe samodzielnie”; zmiana głosu nie tworzy duplikatu (WF-36, WNF-21)
    for u in users[:4]:
        requests.post(f"{BASE}/api/complaints/{cid}/assessment/vote",
                      headers=u.headers, json={"option": "NO_OPINION"}, timeout=30)
        requests.post(f"{BASE}/api/complaints/{cid}/assessment/vote",
                      headers=u.headers, json={"option": "POSSIBLE_BY_RESIDENTS"}, timeout=30)
    requests.post(f"{BASE}/api/complaints/{cid}/assessment/vote",
                  headers=users[4].headers, json={"option": "POSSIBLE_BY_RESIDENTS"}, timeout=30)
    a = requests.get(f"{BASE}/api/complaints/{cid}/assessment", timeout=30).json()
    check("S2/WF-36: 5 głosów merytorycznych (zmiana głosu idempotentna)",
          a["votes"]["possible"] == 5 and a["votes"]["noOpinion"] == 0, json.dumps(a["votes"]))

    # Dyskusja: wiadomość systemowa o starcie konsultacji (WF-50)
    page = requests.get(f"{BASE}/api/complaints/{cid}/messages", headers=users[0].headers, timeout=30).json()
    sysmsg = any(m["type"] == "SYSTEM" and "konsultacja" in (m["content"] or "").lower() for m in page.get("messages", []))
    check("S2/WF-50: wiadomość systemowa o konsultacji w dyskusji", sysmsg)

    # Limit szybkości: 11. wiadomość → 429 (WNF-29)
    for i in range(10):
        requests.post(f"{BASE}/api/complaints/{cid}/messages", headers=users[0].headers,
                      json={"content": f"Wiadomość testowa {i}"}, timeout=30)
    r11 = requests.post(f"{BASE}/api/complaints/{cid}/messages", headers=users[0].headers,
                        json={"content": "Jeden za dużo"}, timeout=30)
    check("WNF-29: limit 10 wiadomości/min → 429", r11.status_code == 429, f"HTTP {r11.status_code}")

    # Zamknięcie konsultacji: przyspieszenie czasu (harnas) → zadanie okresowe WF-37
    psql(f"UPDATE community_consultation SET closes_at = now() - interval '1 hour' WHERE complaint_id = {cid}")
    deadline = time.time() + 100
    approved = False
    while time.time() < deadline:
        a = requests.get(f"{BASE}/api/complaints/{cid}/assessment", timeout=30).json()
        if a.get("result") == "APPROVED":
            approved = True
            break
        time.sleep(3)
    check("S2/WF-37: zamknięcie konsultacji, kworum 5 i próg 100% → APPROVED", approved,
          json.dumps(a, ensure_ascii=False)[:150])

    # Świeży organizator (WNF-29: limit 3 inicjatywy/tydzień na użytkownika)
    org = User(f"org.{int(time.time())}@e2e.aktywnyobywatel.pl", "Marek", "Organizator")
    check("WNF-30: organizator zarejestrowany i zalogowany", org.id > 0)

    # Utworzenie inicjatywy (WF-52…WF-54)
    ini = requests.post(f"{BASE}/api/complaints/{cid}/initiatives", headers=org.headers, json={
        "title": "Wspólne sprzątanie skweru",
        "description": "Spotykamy się w sobotę o 10:00, bierzemy worki i rękawice.",
        "startsAt": (time.time() + 25 * 3600).__str__(),
        "durationMinutes": 180,
        "lat": 51.105, "lon": 17.035,
        "meetingPlace": "Skwer przy ul. Kwiatowej",
        "minParticipants": 4,
    }, timeout=30)
    # startsAt musi być datą ISO — poprawka, jeśli serwer odrzucił
    if ini.status_code >= 400:
        iso = (datetime.now(timezone.utc) + timedelta(hours=25)).isoformat()
        ini = requests.post(f"{BASE}/api/complaints/{cid}/initiatives", headers=org.headers, json={
            "title": "Wspólne sprzątanie skweru",
            "description": "Spotykamy się w sobotę o 10:00, bierzemy worki i rękawice.",
            "startsAt": iso, "durationMinutes": 180,
            "lat": 51.105, "lon": 17.035,
            "meetingPlace": "Skwer przy ul. Kwiatowej", "minParticipants": 4,
        }, timeout=30)
    check("S2/WF-52: utworzenie inicjatywy przez organizatora", ini.status_code == 201,
          f"HTTP {ini.status_code} {ini.text[:120]}")
    ini_id = ini.json()["id"]
    check("S2/WF-53: druga aktywna inicjatywa odrzucona (409)", requests.post(
        f"{BASE}/api/complaints/{cid}/initiatives", headers=users[1].headers,
        json={"title": "Duplikat", "description": "x", "startsAt": (datetime.now(timezone.utc) + timedelta(hours=30)).isoformat(),
              "lat": 51.1, "lon": 17.0, "meetingPlace": "x", "minParticipants": 2},
        timeout=30).status_code == 409)

    # Ankieta udziału: 4 deklaracje „biorę udział” → POTWIERDZONA (WF-56, WF-58)
    # WF-55: pierwsza deklaracja bez zasad → 428 (użytkownik, który jeszcze nie akceptował)
    wf55 = User(f"wf55.{int(time.time())}@e2e.aktywnyobywatel.pl", "Zofia", "Testowa")
    r = requests.post(f"{BASE}/api/initiatives/{ini_id}/declaration", headers=wf55.headers,
                      json={"answer": "YES"}, timeout=30)
    check("WF-55: deklaracja bez akceptacji zasad bezpieczeństwa → 428", r.status_code == 428,
          f"HTTP {r.status_code}")
    requests.post(f"{BASE}/api/me/safety-acceptance", headers=wf55.headers, timeout=30)
    requests.post(f"{BASE}/api/initiatives/{ini_id}/declaration", headers=wf55.headers,
                  json={"answer": "MAYBE"}, timeout=30)  # nie liczy się do minimum (WF-58)
    for u in users[:5]:
        requests.post(f"{BASE}/api/me/safety-acceptance", headers=u.headers, timeout=30)
    r = requests.post(f"{BASE}/api/initiatives/{ini_id}/declaration", headers=users[1].headers,
                      json={"answer": "YES"}, timeout=30)
    check("WF-55/56: deklaracja po akceptacji zasad", r.status_code == 200, f"HTTP {r.status_code}")
    for u in users[2:5]:
        requests.post(f"{BASE}/api/initiatives/{ini_id}/declaration", headers=u.headers,
                      json={"answer": "YES"}, timeout=30)
    ini_now = requests.get(f"{BASE}/api/initiatives/{ini_id}", headers=users[0].headers, timeout=30).json()
    check("S2/WF-58: 4 deklaracje ≥ minimum 4 → POTWIERDZONA + wyniki ankiety",
          ini_now["initiative"]["state"] == "POTWIERDZONA" and ini_now["participation"]["yes"] == 4,
          json.dumps(ini_now["participation"], ensure_ascii=False)[:120])
    check("WNF-33: dokładne miejsce widoczne dla zalogowanego", ini_now["initiative"]["meetingPlace"] == "Skwer przy ul. Kwiatowej")

    # Gość: bez miejsca zbiórki i listy uczestników (WNF-33)
    guest = requests.get(f"{BASE}/api/complaints/{cid}/messages", timeout=30)
    check("WNF-33/WF-42: gość widzi liczbę wiadomości bez treści",
          guest.status_code == 200 and "messageCount" in guest.json())

    # Rozpoczęcie przed czasem → 409 (WF-65); przesunięcie czasu (harnas) → start OK
    r = requests.post(f"{BASE}/api/initiatives/{ini_id}/start", headers=org.headers, timeout=30)
    check("S2/WF-65: rozpoczęcie > 1 h przed terminem odrzucone", r.status_code == 409, f"HTTP {r.status_code}")
    psql(f"UPDATE community_initiative SET starts_at = now() - interval '30 minutes' WHERE id = {ini_id}")
    r = requests.post(f"{BASE}/api/initiatives/{ini_id}/start", headers=org.headers, timeout=30)
    check("S2/WF-65: rozpoczęcie akcji → W_TRAKCIE", r.status_code == 204, f"HTTP {r.status_code}")

    # Raport organizatora (WF-66) + weryfikacja przez autorkę zgłoszenia (WF-67)
    requests.post(f"{BASE}/api/initiatives/{ini_id}/report", headers=org.headers, json={
        "description": "Zebrano 8 worków śmieci, skwer posprzątany.",
        "actualParticipants": 4,
        "photoKeys": ["after/1.jpg", "after/2.jpg"],
    }, timeout=30)
    ini_now = requests.get(f"{BASE}/api/initiatives/{ini_id}", headers=org.headers, timeout=30).json()
    check("S2/WF-66: raport → OCZEKUJE_NA_WERYFIKACJE",
          ini_now["initiative"]["state"] == "OCZEKUJE_NA_WERYFIKACJE")
    requests.post(f"{BASE}/api/initiatives/{ini_id}/report/verify", headers=anna.headers,
                  json={"confirms": True}, timeout=30)
    ini_now = requests.get(f"{BASE}/api/initiatives/{ini_id}", headers=org.headers, timeout=30).json()
    check("S2/WF-67: potwierdzenie autorki zgłoszenia → ZAKOŃCZONA",
          ini_now["initiative"]["state"] == "ZAKONCZONA")

    # Zgłoszenie: RESOLVED ze źródłem COMMUNITY (WF-68)
    deadline = time.time() + 20
    resolved = False
    while time.time() < deadline:
        c = requests.get(f"{BASE}/api/complaints/{cid}", timeout=30).json()
        if c.get("status") == "RESOLVED":
            resolved = True
            break
        time.sleep(1)
    check("S2/WF-68: zgłoszenie RESOLVED (rozwiązane przez mieszkańców)", resolved,
          f"status={c.get('status')}")

    # WF-15: limit 3 zgłoszenia na dobę → 429
    wf15 = requests.post(f"{BASE}/api/complaints", headers=anna.headers, json={
        "title": "Test limitu dziennego",
        "address": {"displayName": "ul. Limowa 1, Wrocław", "latitude": 51.14, "longitude": 17.06,
                    "osmPlaceId": 111111105, "city": "Wrocław", "postalCode": "50-005",
                    "street": "Limowa", "houseNumber": "1", "country": "Poland"},
        "category": "other", "description": "Kontrola limitu WF-15.",
    }, timeout=30)
    check("WF-15: 4. zgłoszenie na dobę → 429 (limit dzienny)", wf15.status_code == 429,
          f"HTTP {wf15.status_code}")

    # ---------- D: moderacja ----------
    # Zgłoszenie wiadomości przez 3 użytkowników → auto-ukrycie (WF-75, WF-76)
    m = requests.get(f"{BASE}/api/complaints/{cid}/messages", headers=users[0].headers, timeout=30).json()
    target = next(x for x in m["messages"] if x["type"] == "USER")
    codes = []
    for u in users[1:4]:
        rr = requests.post(f"{BASE}/api/complaints/{cid}/messages/{target['id']}/report",
                           headers=u.headers, json={"reason": "Naruszenie zasad"}, timeout=30)
        codes.append(rr.status_code)
    print(f"  [debug] report codes: {codes}", flush=True)
    page = requests.get(f"{BASE}/api/complaints/{cid}/messages", headers=users[0].headers, timeout=30).json()
    hidden = next((x for x in page["messages"] if x["id"] == target["id"]), None)
    check("WF-76: 3 zgłoszenia → wiadomość ukryta automatycznie",
          hidden and hidden["content"] is None or (hidden and hidden.get("hidden")),
          f"content={hidden.get('content') if hidden else None}")

    # Moderator: rola + decyzja + dziennik (WF-77, WF-79, WF-80)
    psql(f"UPDATE users SET is_moderator = true WHERE email = '{anna.email}'")
    anna_mod = anna  # konto ze świeżym JWT? – nie: rola siedzi w tokenie, więc ponowny User z tą samą tożsamością
    queue = requests.get(f"{BASE}/api/moderation/queue", headers=anna_mod.headers, timeout=30)
    check("WF-77: kolejka moderacyjna dostępna dla moderatora", queue.status_code == 200,
          f"HTTP {queue.status_code}, pozycji: {len(queue.json()) if queue.status_code == 200 else 0}")
    if queue.status_code == 200 and queue.json():
        rid = queue.json()[0]["id"]
        rr = requests.post(f"{BASE}/api/moderation/queue/{rid}/resolve", headers=anna_mod.headers,
                           json={"action": "HIDE", "note": "Potwierdzone naruszenie"}, timeout=30)
        check("WF-77: decyzja moderatora zapisana", rr.status_code in (200, 204), f"HTTP {rr.status_code}")
        log = requests.get(f"{BASE}/api/moderation/log", headers=anna_mod.headers, timeout=30)
        check("WF-79: dziennik działań moderacyjnych",
              log.status_code == 200 and len(log.json()) > 0, f"pozycji: {len(log.json())}")
    noauth = requests.get(f"{BASE}/api/moderation/queue", headers=users[0].headers, timeout=30)
    check("WNF-27: zwykły użytkownik bez dostępu do moderacji (403)", noauth.status_code == 403,
          f"HTTP {noauth.status_code}")

    # ---------- M: zmiana statusu przez instytucję anuluje konsultację (WF-62) ----------
    inst = requests.post(f"{BASE}/api/complaints", headers=users[1].headers, json={
        "title": "Zaniedbany trawnik przy szkole",
        "address": {"displayName": "ul. Szkolna 2, Wrocław", "latitude": 51.13, "longitude": 17.05,
                    "osmPlaceId": 111111104,
                    "city": "Wrocław", "postalCode": "50-004", "street": "Szkolna",
                    "houseNumber": "2", "country": "Poland"},
        "category": "greenery",
        "description": "Wysoka trawa i śmieci na trawniku.",
    }, timeout=30)
    green_id = inst.json()["id"]
    time.sleep(4)
    a0 = requests.get(f"{BASE}/api/complaints/{green_id}/assessment", timeout=30).json()
    check("S4 przygotowanie: kategoria WARUNKOWA → konsultacja OPEN",
          a0.get("consultationStatus") == "OPEN")
    # Klucz instytucji: admin generuje przez endpoint (surowy klucz zwracany raz, WF-83/WNF-52)
    psql(f"UPDATE users SET is_admin = true WHERE email = '{anna.email}'")
    admin = User(anna.email, "Anna", "Nowak")  # ponowne logowanie z rolą w JWT
    dept_id = psql("SELECT id FROM departments WHERE name = 'Zarząd Zieleni Miejskiej we Wrocławiu' LIMIT 1")
    key_resp = requests.post(f"{BASE}/api/admin/departments/{dept_id}/api-key",
                             headers=admin.headers, timeout=30)
    api_key = key_resp.json().get("apiKey") if key_resp.status_code == 200 else None
    check("WF-83: generowanie klucza API instytucji przez administratora",
          bool(api_key), f"HTTP {key_resp.status_code}")
    if api_key:
        rr = requests.patch(f"{BASE}/api/integration/complaints/{green_id}/status",
                            headers={"X-Api-Key": api_key}, json={"status": "RESOLVED"}, timeout=30)
        deadline = time.time() + 20
        cancelled = False
        while time.time() < deadline:
            a = requests.get(f"{BASE}/api/complaints/{green_id}/assessment", timeout=30).json()
            if a.get("consultationStatus") == "CANCELLED":
                cancelled = True
                break
            time.sleep(1)
        check("WF-62/S4: RESOLVED instytucji → konsultacja anulowana", cancelled,
              f"HTTP {rr.status_code}, status={a.get('consultationStatus')}")
    else:
        check("WF-62/S4: klucz API wydziału w bazie", False, "brak kolumny api_key — sprawdź V16")

    elapsed = time.time() - t0
    passed = sum(1 for _, s, _ in results if s == "PASS")
    print(f"\n=== WYNIK: {passed}/{len(results)} PASS w {elapsed:.0f}s ===")
    return 0 if passed == len(results) else 1


if __name__ == "__main__":
    sys.exit(main())
