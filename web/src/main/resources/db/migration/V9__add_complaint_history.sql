CREATE TABLE complaint_status_history (
    id SERIAL PRIMARY KEY,
    complaint_id BIGINT NOT NULL,
    old_status VARCHAR(50),
    new_status VARCHAR(50) NOT NULL,
    source VARCHAR(50),
    comment TEXT,
    changer_id BIGINT,
    created_at TIMESTAMP WITHOUT TIME ZONE NOT NULL,
    CONSTRAINT fk_complaint_history_complaint FOREIGN KEY (complaint_id) REFERENCES complaints (id) ON DELETE CASCADE
);
