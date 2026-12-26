ALTER TABLE report_case
    ADD COLUMN public_result VARCHAR(1000) NULL COMMENT '仅向举报人公开的结果',
    ADD COLUMN updated_at DATETIME(3) NULL COMMENT '公开状态更新时间';
UPDATE report_case SET updated_at=created_at;
ALTER TABLE report_case MODIFY COLUMN updated_at DATETIME(3) NOT NULL;

-- Independent of the two-year retention of cases/evidence: no reporter or content.
CREATE TABLE trip_report_fact (
    trip_id BIGINT NOT NULL PRIMARY KEY COMMENT '曾被直接举报的行程',
    first_reported_at DATETIME(3) NOT NULL COMMENT '可靠记录中首次直接举报时刻',
    CONSTRAINT fk_trip_report_fact_1 FOREIGN KEY (trip_id) REFERENCES trip (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='行程级直接举报统计事实';

INSERT INTO trip_report_fact (trip_id,first_reported_at)
SELECT r.target_id,MIN(r.created_at) FROM report_case r JOIN trip t ON t.id=r.target_id
WHERE r.target_kind=2 GROUP BY r.target_id;

-- Older retained rows are backfilled, but deleted historical cases cannot be recovered.
INSERT INTO app_setting (setting_key,setting_value,updated_at)
VALUES ('trip_report_fact_coverage_start',JSON_QUOTE(DATE_FORMAT(UTC_TIMESTAMP(3),'%Y-%m-%dT%H:%i:%s.%fZ')),UTC_TIMESTAMP(3));
