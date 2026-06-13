-- Add first_name and last_name columns to users table
ALTER TABLE users ADD COLUMN IF NOT EXISTS first_name VARCHAR(255);
ALTER TABLE users ADD COLUMN IF NOT EXISTS last_name VARCHAR(255);

-- Add user metadata columns to complaints table
-- These store user info at the time complaint was created (denormalized for modularity)
ALTER TABLE complaints ADD COLUMN IF NOT EXISTS user_id BIGINT;
ALTER TABLE complaints ADD COLUMN IF NOT EXISTS user_first_name VARCHAR(255);
ALTER TABLE complaints ADD COLUMN IF NOT EXISTS user_last_name VARCHAR(255);

-- Create index for user_id lookups
CREATE INDEX IF NOT EXISTS idx_complaints_user_id ON complaints(user_id);




