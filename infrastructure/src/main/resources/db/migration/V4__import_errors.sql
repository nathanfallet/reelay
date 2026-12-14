-- Why the latest import of an account's posts failed (null once one succeeds).
ALTER TABLE Accounts ADD COLUMN last_import_error TEXT NULL;
