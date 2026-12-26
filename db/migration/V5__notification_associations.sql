ALTER TABLE notification
    MODIFY trip_id BIGINT NULL COMMENT '相关行程',
    ADD COLUMN report_id BIGINT NULL COMMENT '相关举报' AFTER application_id,
    ADD COLUMN contact_request_id BIGINT NULL COMMENT '相关联系方式请求' AFTER report_id,
    ADD COLUMN contact_card_id BIGINT NULL COMMENT '相关联系方式卡片' AFTER contact_request_id,
    ADD CONSTRAINT fk_notification_report FOREIGN KEY (report_id)
        REFERENCES report_case (id) ON DELETE RESTRICT,
    ADD CONSTRAINT fk_notification_contact_request FOREIGN KEY (contact_request_id)
        REFERENCES contact_request (id) ON DELETE RESTRICT,
    ADD CONSTRAINT fk_notification_contact_card FOREIGN KEY (contact_card_id)
        REFERENCES contact_card (id) ON DELETE RESTRICT;
