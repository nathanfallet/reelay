-- When each account's posts were last imported, and when the next import is due (null = never imported).
ALTER TABLE Accounts ADD COLUMN last_import_at DATETIME(6) NULL;
ALTER TABLE Accounts ADD COLUMN next_import_at DATETIME(6) NULL;
