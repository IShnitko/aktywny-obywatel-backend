-- Hash (BCrypt) klucza API urzędu. Sam klucz pokazywany jest adminowi raz przy generowaniu.
ALTER TABLE departments ADD COLUMN api_key_hash VARCHAR(255);
