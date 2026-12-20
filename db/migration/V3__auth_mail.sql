ALTER TABLE mail_task
    ADD COLUMN recipient_email VARCHAR(254) COLLATE utf8mb4_bin NULL AFTER token_id;

UPDATE mail_task m
JOIN auth_token t ON t.id = m.token_id
JOIN user_account a ON a.id = t.user_id
SET m.recipient_email = a.email_normalized;

ALTER TABLE mail_task
    MODIFY recipient_email VARCHAR(254) COLLATE utf8mb4_bin NOT NULL;

INSERT IGNORE INTO user_profile (user_id, updated_at)
SELECT a.id, UTC_TIMESTAMP(3)
FROM user_account a
LEFT JOIN user_profile p ON p.user_id = a.id
WHERE p.user_id IS NULL;
