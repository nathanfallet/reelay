-- The last successful read of a publication's comments, and why the latest one failed (null once one works).
ALTER TABLE Publications ADD COLUMN comments_polled_at DATETIME(6) NULL;
ALTER TABLE Publications ADD COLUMN comments_error TEXT NULL;
-- Comment webhooks find the publication by the platform's media id.
CREATE INDEX Publications_platform_remote_id ON Publications (platform, remote_id);
