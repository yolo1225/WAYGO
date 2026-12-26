ALTER TABLE contact_request
    DROP CHECK ck_contact_request_7,
    ADD COLUMN requester_card_decision TINYINT NOT NULL DEFAULT 0 COMMENT '请求方决定：0 未决定 1 已分享 2 不分享' AFTER status,
    ADD COLUMN recipient_card_decision TINYINT NOT NULL DEFAULT 0 COMMENT '接收方决定：0 未决定 1 已分享 2 不分享' AFTER requester_card_decision,
    ADD COLUMN closed_at DATETIME(3) NULL COMMENT '主动结束时间' AFTER responded_at,
    ADD CONSTRAINT ck_contact_request_7 CHECK (
        requester_id <> recipient_id
        AND status IN (1,2,3,4,5,6)
        AND requester_card_decision IN (0,1,2)
        AND recipient_card_decision IN (0,1,2)
    );
