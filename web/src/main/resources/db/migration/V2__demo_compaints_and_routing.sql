CREATE TABLE complaints (
                            id          BIGSERIAL    PRIMARY KEY,
                            title       VARCHAR(255) NOT NULL,
                            address     VARCHAR(500) NOT NULL,
                            category    VARCHAR(50)  NOT NULL,
                            status      VARCHAR(50)  NOT NULL DEFAULT 'NEW',
                            created_at  TIMESTAMP    NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_complaints_status   ON complaints(status);
CREATE INDEX idx_complaints_category ON complaints(category);

CREATE TABLE route_decisions (
                                 id               BIGSERIAL    PRIMARY KEY,
                                 complaint_id     BIGINT       NOT NULL REFERENCES complaints(id) ON DELETE CASCADE,
                                 department_code  VARCHAR(50)  NOT NULL,
                                 department_email VARCHAR(255) NOT NULL,
                                 department_name  VARCHAR(255) NOT NULL,
                                 decided_at       TIMESTAMP    NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_route_decisions_complaint_id ON route_decisions(complaint_id);

CREATE TABLE analytics_stats (
                                 id               BIGSERIAL    PRIMARY KEY,
                                 category         VARCHAR(50)  NOT NULL UNIQUE,
                                 total_complaints BIGINT       NOT NULL DEFAULT 0,
                                 total_routed     BIGINT       NOT NULL DEFAULT 0,
                                 last_updated_at  TIMESTAMP    NOT NULL DEFAULT NOW()
);

INSERT INTO analytics_stats (category, total_complaints, total_routed)
VALUES
    ('road',     0, 0),
    ('lighting', 0, 0),
    ('garbage',  0, 0),
    ('general',  0, 0);

