-- Add file attachments support to complaints module

CREATE TABLE file_attachments (
    id BIGSERIAL PRIMARY KEY,
    complaint_id BIGINT NOT NULL REFERENCES complaints(id) ON DELETE CASCADE,
    file_name VARCHAR(500) NOT NULL,
    minio_path VARCHAR(1000) NOT NULL,
    content_type VARCHAR(100),
    file_size BIGINT NOT NULL,
    uploaded_at TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_file_attachments_complaint_id ON file_attachments(complaint_id);
CREATE INDEX idx_file_attachments_uploaded_at ON file_attachments(uploaded_at);

