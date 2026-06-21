-- Wydziały (urzędy) wraz z przypisanymi adresami email.
CREATE TABLE departments (
    id       BIGSERIAL    PRIMARY KEY,
    name     VARCHAR(255) NOT NULL UNIQUE,
    email    VARCHAR(255),
    api_url  VARCHAR(500)
);

-- Reguły routingu: kategoria zgłoszenia -> wydział + kanał.
CREATE TABLE routing_rules (
    id              BIGSERIAL    PRIMARY KEY,
    category        VARCHAR(100) NOT NULL UNIQUE,
    department_name VARCHAR(255),
    channel         VARCHAR(20)  NOT NULL DEFAULT 'email'
);

-- Dane startowe: wydziały wraz z adresami e-mail zdefiniowanymi uprzednio w kategoriach
INSERT INTO departments (name, email) VALUES
    ('Miejskie Przedsiębiorstwo Komunikacyjne we Wrocławiu',                    'bop@mpk.wroc.pl'),
    ('Ekosystem Sp. z o.o.',                                                    'ekosystem@ekosystem.wroc.pl'),
    ('Zarząd Zieleni Miejskiej we Wrocławiu',                                   'sekretariat@zzm.wroc.pl'),
    ('Miejskie Przedsiębiorstwo Wodociągów i Kanalizacji we Wrocławiu',         'pogotowie@mpwik.wroc.pl'),
    ('Zarząd Dróg i Utrzymania Miasta we Wrocławiu',                            'zgloszenia@zdium.wroc.pl'),
    ('Straż Miejska Wrocławia',                                                 'straz@smwroclaw.pl'),
    ('Wojewódzki Inspektorat Ochrony Środowiska we Wrocławiu',                  'wios@wroclaw.wios.gov.pl'),
    ('Państwowe Gospodarstwo Wodne Wody Polskie',                               'nw-wroclaw@wody.gov.pl'),
    ('Wrocławskie Centrum Sprawiedliwości Naprawczej',                          'kontakt@wcsn.pl'),
    ('PKP Polskie Linie Kolejowe S.A.',                                         'sekretariat.iif@plk-sa.pl'),
    ('Towarzystwo Opieki nad Zwierzętami we Wrocławiu',                         'czk@um.wroc.pl'),
    ('Urząd Miejski Wrocławia',                                                 'kum@um.wroc.pl'),
    ('Tauron Dystrybucja S.A.',                                                 'info@tauron-dystrybucja.pl');

-- Dane startowe: reguły kategoria -> wydział (klucze kategorii wg frontendu)
INSERT INTO routing_rules (category, department_name, channel) VALUES
    ('transport',       'Miejskie Przedsiębiorstwo Komunikacyjne we Wrocławiu',            'email'),
    ('cleaning',        'Ekosystem Sp. z o.o.',                                            'email'),
    ('greenery',        'Zarząd Zieleni Miejskiej we Wrocławiu',                           'email'),
    ('water',           'Miejskie Przedsiębiorstwo Wodociągów i Kanalizacji we Wrocławiu', 'email'),
    ('roads',           'Zarząd Dróg i Utrzymania Miasta we Wrocławiu',                    'email'),
    ('waste-burning',   'Straż Miejska Wrocławia',                                         'email'),
    ('parking',         'Straż Miejska Wrocławia',                                         'email'),
    ('no-entry',        'Straż Miejska Wrocławia',                                         'email'),
    ('illegal-dumping', 'Wojewódzki Inspektorat Ochrony Środowiska we Wrocławiu',          'email'),
    ('waterways',       'Państwowe Gospodarstwo Wodne Wody Polskie',                       'email'),
    ('animals',         'Towarzystwo Opieki nad Zwierzętami we Wrocławiu',                 'email'),
    ('hate-speech',     'Wrocławskie Centrum Sprawiedliwości Naprawczej',                  'email'),
    ('railway',         'PKP Polskie Linie Kolejowe S.A.',                                 'email'),
    ('power-outage',    'Tauron Dystrybucja S.A.',                                         'email'),
    ('other',           'Urząd Miejski Wrocławia',                                         'email');
