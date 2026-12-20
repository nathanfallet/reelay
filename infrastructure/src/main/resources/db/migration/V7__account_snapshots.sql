-- When each account's followers are read next, and the history of those readings.
ALTER TABLE Accounts ADD COLUMN next_stats_at DATETIME(6) NULL;
CREATE TABLE IF NOT EXISTS AccountSnapshots (id BIGINT AUTO_INCREMENT PRIMARY KEY, account_id BIGINT NOT NULL, captured_at DATETIME(6) NOT NULL, followers_count BIGINT NULL, following_count BIGINT NULL, media_count BIGINT NULL, CONSTRAINT fk_AccountSnapshots_account_id__id FOREIGN KEY (account_id) REFERENCES Accounts(id) ON DELETE CASCADE ON UPDATE RESTRICT);
CREATE INDEX AccountSnapshots_account_id_captured_at ON AccountSnapshots (account_id, captured_at);
