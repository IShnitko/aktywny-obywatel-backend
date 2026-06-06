-- Add missing columns to complaints table
ALTER TABLE complaints ADD COLUMN IF NOT EXISTS description TEXT;
ALTER TABLE complaints ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP;

-- If updated_at is null, set it to created_at
UPDATE complaints SET updated_at = created_at WHERE updated_at IS NULL;

-- Make updated_at NOT NULL after setting default values
ALTER TABLE complaints ALTER COLUMN updated_at SET NOT NULL;

