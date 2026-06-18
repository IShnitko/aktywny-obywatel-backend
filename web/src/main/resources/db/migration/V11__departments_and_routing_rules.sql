-- Wydziały (urzędy). Maile puste - do uzupełnienia w panelu admina.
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

-- Dane startowe: wydziały (pełne nazwy, maile puste)
INSERT INTO departments (name, email) VALUES
    ('Miejskie Przedsiębiorstwo Komunikacyjne we Wrocławiu',                    NULL),
    ('Ekosystem Sp. z o.o.',                                                    NULL),
    ('Zarząd Zieleni Miejskiej we Wrocławiu',                                   NULL),
    ('Miejskie Przedsiębiorstwo Wodociągów i Kanalizacji we Wrocławiu',         NULL),
    ('Zarząd Dróg i Utrzymania Miasta we Wrocławiu',                            NULL),
    ('Straż Miejska Wrocławia',                                                 NULL),
    ('Wojewódzki Inspektorat Ochrony Środowiska we Wrocławiu',                  NULL),
    ('Państwowe Gospodarstwo Wodne Wody Polskie',                              NULL),
    ('Wrocławskie Centrum Sprawiedliwości Naprawczej',                          NULL),
    ('PKP Polskie Linie Kolejowe S.A.',                                         NULL),
    ('Towarzystwo Opieki nad Zwierzętami we Wrocławiu',                         NULL),
    ('Urząd Miejski Wrocławia',                                                 NULL);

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
    ('other',           'Urząd Miejski Wrocławia',                                         'email');
