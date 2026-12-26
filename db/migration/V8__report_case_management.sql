-- Fail on ambiguous historical assignments; operators must resolve them before retrying.
ALTER TABLE report_access ADD UNIQUE KEY uk_report_access_current (report_id);
ALTER TABLE report_action
    RENAME COLUMN note TO internal_note,
    ADD COLUMN public_result VARCHAR(1000) NULL COMMENT '本次结案公开结果',
    ADD COLUMN assignee_id BIGINT NULL COMMENT '分派目标历史编号';
ALTER TABLE admin_audit
    ADD COLUMN reason VARCHAR(1000) NULL COMMENT '必要管理理由，不保存举报原文',
    ADD COLUMN change_summary JSON NULL COMMENT '最小必要变更摘要';
