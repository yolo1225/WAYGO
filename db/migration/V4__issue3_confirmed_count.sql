ALTER TABLE trip ADD COLUMN confirmed_count INT NOT NULL DEFAULT 0 COMMENT '已确认同行人数' AFTER passenger_seats;
UPDATE trip t SET confirmed_count = (SELECT COUNT(*) FROM current_participation cp JOIN trip_participation p ON p.id=cp.participation_id WHERE cp.trip_id=t.id AND p.kind=2);
