-- What Instagram returned when the DM was sent (message id, recipient), and when the person opened it.
ALTER TABLE TriggerDeliveries ADD COLUMN dm_message_id VARCHAR(255) NULL;
ALTER TABLE TriggerDeliveries ADD COLUMN dm_recipient_id VARCHAR(255) NULL;
ALTER TABLE TriggerDeliveries ADD COLUMN dm_seen_at DATETIME(6) NULL;
-- Read receipts find the DM by its message id, or by the person it went to.
CREATE INDEX TriggerDeliveries_dm_message_id ON TriggerDeliveries (dm_message_id);
CREATE INDEX TriggerDeliveries_dm_recipient_id ON TriggerDeliveries (dm_recipient_id);
