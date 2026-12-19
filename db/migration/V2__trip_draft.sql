-- WAYGO V2：增加仅作者可访问的行程草稿。
-- 按迁移顺序在 V1__init_waygo.sql 成功后执行，不修改已部署的 V1 基线。

CREATE TABLE trip_draft (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '草稿编号',
    owner_id BIGINT NOT NULL COMMENT '草稿作者',
    draft_payload JSON NOT NULL COMMENT '行程编辑字段快照，可不完整',
    version BIGINT NOT NULL DEFAULT 1 COMMENT '乐观并发版本',
    created_at DATETIME(3) NOT NULL COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL COMMENT '最近保存时间',
    CONSTRAINT fk_trip_draft_1 FOREIGN KEY (owner_id) REFERENCES user_account (id) ON DELETE RESTRICT,
    KEY ix_trip_draft_2 (owner_id,updated_at,id),
    CONSTRAINT ck_trip_draft_3 CHECK (version > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='私有行程草稿';
