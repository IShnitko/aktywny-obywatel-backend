-- Add embedded AddressData fields to complaints table
ALTER TABLE complaints ADD COLUMN IF NOT EXISTS display_name VARCHAR(255);
ALTER TABLE complaints ADD COLUMN IF NOT EXISTS latitude DOUBLE PRECISION;
ALTER TABLE complaints ADD COLUMN IF NOT EXISTS longitude DOUBLE PRECISION;
ALTER TABLE complaints ADD COLUMN IF NOT EXISTS osm_place_id BIGINT;
ALTER TABLE complaints ADD COLUMN IF NOT EXISTS street VARCHAR(255);
ALTER TABLE complaints ADD COLUMN IF NOT EXISTS house_number VARCHAR(255);
ALTER TABLE complaints ADD COLUMN IF NOT EXISTS city VARCHAR(255);
ALTER TABLE complaints ADD COLUMN IF NOT EXISTS postal_code VARCHAR(255);
ALTER TABLE complaints ADD COLUMN IF NOT EXISTS country VARCHAR(255);

-- Clean up obsolete columns
ALTER TABLE complaints DROP COLUMN IF EXISTS address;
ALTER TABLE complaints DROP COLUMN IF EXISTS user_first_name;
ALTER TABLE complaints DROP COLUMN IF EXISTS user_last_name;
