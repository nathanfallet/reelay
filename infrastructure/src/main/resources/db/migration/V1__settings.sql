-- Runtime settings: everything about the platforms is configured from the dashboard, not the environment.
-- A secret's value is a sealed AES-256-GCM envelope (see SecretCipher), never plain text.
CREATE TABLE IF NOT EXISTS Settings (setting_key VARCHAR(100), setting_value text NOT NULL, is_sealed BOOLEAN NOT NULL, updated_at DATETIME(6) NOT NULL, CONSTRAINT pk_Settings PRIMARY KEY (setting_key));
