-- One stable lock row serializes management status changes and the last-manager check.
CREATE TABLE account_management_guard (
    id TINYINT NOT NULL PRIMARY KEY,
    CONSTRAINT ck_account_management_guard CHECK (id=1)
) ENGINE=InnoDB COMMENT='账号管理并发互斥';
INSERT INTO account_management_guard(id) VALUES(1);

ALTER TABLE contact_card DROP CHECK ck_contact_card_6;
ALTER TABLE contact_card ADD CONSTRAINT ck_contact_card_6 CHECK (
    (invalidated_at IS NULL AND invalid_reason IS NULL)
    OR (invalidated_at IS NOT NULL AND invalid_reason IS NOT NULL AND invalid_reason BETWEEN 1 AND 7)
);
