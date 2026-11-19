-- Gamifikacja (rozdział pracy 4.x): punkty Aktywnego Obywatela, sklep nagród,
-- potwierdzenia pilności zgłoszeń. Tabele + katalog nagród (seed).

CREATE TABLE IF NOT EXISTS points_ledger (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    reason VARCHAR(40) NOT NULL,
    amount INTEGER NOT NULL,
    ref_id BIGINT,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    CONSTRAINT uq_points_user_reason_ref UNIQUE (user_id, reason, ref_id)
);
CREATE INDEX IF NOT EXISTS idx_points_ledger_user ON points_ledger (user_id);

CREATE TABLE IF NOT EXISTS rewards (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    description TEXT,
    icon VARCHAR(16),
    cost_pkt INTEGER NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE
);

INSERT INTO rewards (id, name, description, icon, cost_pkt, active) VALUES
    (1, 'Bilet 24h MPK Wrocław', 'Nielimitowane przejazdy komunikacją miejską MPK przez 24 godziny.', '🚋', 200, TRUE),
    (2, 'Bilet miesięczny MPK Wrocław (rabat 50%)', 'Zniżka 50% na bilet miesięczny sieci MPK Wrocław.', '🎫', 800, TRUE),
    (3, 'Bon rabatowy 30 zł — Biedronka / Żabka', 'Bon o wartości 30 zł do wykorzystania w sklepach partnerskich.', '🛒', 350, TRUE),
    (4, 'Bilet do ZOO Wrocław / Afrykarium', 'Jednorazowy bilet wstępu do ZOO Wrocław lub Afrykarium.', '🦁', 600, TRUE),
    (5, 'Wejściówka 2h — Aquapark Wrocław', 'Dwugodzinne wejście na strefę basenową Aquaparku Wrocław.', '🏊', 450, TRUE),
    (6, 'Darmowa kawa w partnerskich kawiarniach', 'Kupon na darmową kawę w wybranych kawiarniach Wrocławia.', '☕', 150, TRUE)
ON CONFLICT (id) DO NOTHING;

CREATE TABLE IF NOT EXISTS reward_redemptions (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    reward_id BIGINT NOT NULL REFERENCES rewards (id),
    code VARCHAR(32) NOT NULL UNIQUE,
    created_at TIMESTAMP NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_reward_redemptions_user ON reward_redemptions (user_id);

CREATE TABLE IF NOT EXISTS complaint_urgent_votes (
    id BIGSERIAL PRIMARY KEY,
    complaint_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    CONSTRAINT uq_urgent_vote UNIQUE (complaint_id, user_id)
);
CREATE INDEX IF NOT EXISTS idx_urgent_votes_complaint ON complaint_urgent_votes (complaint_id);
