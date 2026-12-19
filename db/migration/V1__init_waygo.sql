-- WAYGO V1.0 数据库基线，目标 MySQL 8.4 InnoDB。
-- 先创建并选择专用空库，然后由迁移工具或 mysql 客户端执行本文件。
-- 应用写入 UTC。脚本不创建账号、不选择库、不覆盖已有数据。
SET NAMES utf8mb4 COLLATE utf8mb4_0900_ai_ci;

CREATE TABLE user_account (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '账号编号',
    email_normalized VARCHAR(254) COLLATE utf8mb4_bin NOT NULL COMMENT '规范化邮箱',
    password_hash VARCHAR(100) NOT NULL COMMENT 'BCrypt 摘要',
    status TINYINT NOT NULL DEFAULT 1 COMMENT '1 正常 2 停用',
    email_verified_at DATETIME(3) NULL COMMENT '邮箱验证时间',
    created_at DATETIME(3) NOT NULL COMMENT '创建时间',
    UNIQUE KEY uk_user_account_1 (email_normalized),
    CONSTRAINT ck_user_account_2 CHECK (status IN (1,2))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户账号';

CREATE TABLE user_profile (
    user_id BIGINT PRIMARY KEY COMMENT '用户编号',
    nickname VARCHAR(50) NULL COMMENT '昵称',
    school VARCHAR(120) NULL COMMENT '学校',
    college VARCHAR(120) NULL COMMENT '学院',
    avatar_key VARCHAR(255) NULL COMMENT '头像文件键',
    gender TINYINT NULL COMMENT '1 男 2 女 3 非二元 4 其他，空值不公开',
    updated_at DATETIME(3) NOT NULL COMMENT '更新时间',
    CONSTRAINT fk_user_profile_1 FOREIGN KEY (user_id) REFERENCES user_account (id) ON DELETE RESTRICT,
    CONSTRAINT ck_user_profile_2 CHECK (gender IN (1,2,3,4))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='公开资料';

CREATE TABLE auth_token (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '令牌编号',
    user_id BIGINT NOT NULL COMMENT '账号编号',
    kind TINYINT NOT NULL COMMENT '1 邮箱验证 2 密码重置',
    token_digest BINARY(32) NOT NULL COMMENT '令牌摘要',
    expires_at DATETIME(3) NOT NULL COMMENT '到期时间',
    used_at DATETIME(3) NULL COMMENT '使用或作废时间',
    created_at DATETIME(3) NOT NULL COMMENT '签发时间',
    CONSTRAINT fk_auth_token_1 FOREIGN KEY (user_id) REFERENCES user_account (id) ON DELETE RESTRICT,
    UNIQUE KEY uk_auth_token_2 (token_digest),
    KEY ix_auth_token_3 (expires_at,id),
    CONSTRAINT ck_auth_token_4 CHECK (kind IN (1,2))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='一次性账号令牌';

CREATE TABLE login_session (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '会话编号',
    user_id BIGINT NOT NULL COMMENT '账号编号',
    session_digest BINARY(32) NOT NULL COMMENT '会话凭证摘要',
    csrf_secret BINARY(32) NOT NULL COMMENT '会话的 CSRF 校验材料',
    created_at DATETIME(3) NOT NULL COMMENT '创建时间',
    expires_at DATETIME(3) NOT NULL COMMENT '失效时间',
    CONSTRAINT fk_login_session_1 FOREIGN KEY (user_id) REFERENCES user_account (id) ON DELETE RESTRICT,
    UNIQUE KEY uk_login_session_2 (session_digest),
    KEY ix_login_session_3 (expires_at,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='服务端会话';

CREATE TABLE role (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '角色编号',
    code VARCHAR(48) NOT NULL COMMENT '角色代码',
    UNIQUE KEY uk_role_1 (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='角色字典';

CREATE TABLE permission (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '权限编号',
    code VARCHAR(48) NOT NULL COMMENT '权限代码',
    UNIQUE KEY uk_permission_1 (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='权限字典';

CREATE TABLE user_role (
    user_id BIGINT NOT NULL COMMENT '用户编号',
    role_id BIGINT NOT NULL COMMENT '角色编号',
    PRIMARY KEY (user_id,role_id),
    CONSTRAINT fk_user_role_2 FOREIGN KEY (user_id) REFERENCES user_account (id) ON DELETE RESTRICT,
    CONSTRAINT fk_user_role_3 FOREIGN KEY (role_id) REFERENCES role (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户角色';

CREATE TABLE role_permission (
    role_id BIGINT NOT NULL COMMENT '角色编号',
    permission_id BIGINT NOT NULL COMMENT '权限编号',
    PRIMARY KEY (role_id,permission_id),
    CONSTRAINT fk_role_permission_2 FOREIGN KEY (role_id) REFERENCES role (id) ON DELETE RESTRICT,
    CONSTRAINT fk_role_permission_3 FOREIGN KEY (permission_id) REFERENCES permission (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='角色权限';

CREATE TABLE user_schedule_lock (
    user_id BIGINT PRIMARY KEY COMMENT '注册时创建的用户锁行',
    CONSTRAINT fk_user_schedule_lock_1 FOREIGN KEY (user_id) REFERENCES user_account (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户日程互斥';

CREATE TABLE user_pair (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '用户对编号',
    low_user_id BIGINT NOT NULL COMMENT '较小用户编号',
    high_user_id BIGINT NOT NULL COMMENT '较大用户编号',
    low_dm_used TINYINT NOT NULL DEFAULT 0 COMMENT '较小编号方的陌生私信消耗',
    high_dm_used TINYINT NOT NULL DEFAULT 0 COMMENT '较大编号方的陌生私信消耗',
    CONSTRAINT fk_user_pair_1 FOREIGN KEY (low_user_id) REFERENCES user_account (id) ON DELETE RESTRICT,
    CONSTRAINT fk_user_pair_2 FOREIGN KEY (high_user_id) REFERENCES user_account (id) ON DELETE RESTRICT,
    UNIQUE KEY uk_user_pair_3 (low_user_id,high_user_id),
    CONSTRAINT ck_user_pair_4 CHECK (low_user_id < high_user_id AND low_dm_used BETWEEN 0 AND 5 AND high_dm_used BETWEEN 0 AND 5)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='无序用户对';

CREATE TABLE user_follow (
    actor_id BIGINT NOT NULL COMMENT '关注者',
    target_id BIGINT NOT NULL COMMENT '被关注者',
    created_at DATETIME(3) NOT NULL COMMENT '关注时间',
    PRIMARY KEY (actor_id,target_id),
    CONSTRAINT fk_user_follow_2 FOREIGN KEY (actor_id) REFERENCES user_account (id) ON DELETE RESTRICT,
    CONSTRAINT fk_user_follow_3 FOREIGN KEY (target_id) REFERENCES user_account (id) ON DELETE RESTRICT,
    KEY ix_user_follow_4 (target_id,actor_id),
    CONSTRAINT ck_user_follow_5 CHECK (actor_id <> target_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='关注关系';

CREATE TABLE user_block (
    actor_id BIGINT NOT NULL COMMENT '发起人',
    target_id BIGINT NOT NULL COMMENT '被拉黑人',
    created_at DATETIME(3) NOT NULL COMMENT '拉黑时间',
    PRIMARY KEY (actor_id,target_id),
    CONSTRAINT fk_user_block_2 FOREIGN KEY (actor_id) REFERENCES user_account (id) ON DELETE RESTRICT,
    CONSTRAINT fk_user_block_3 FOREIGN KEY (target_id) REFERENCES user_account (id) ON DELETE RESTRICT,
    KEY ix_user_block_4 (target_id,actor_id),
    CONSTRAINT ck_user_block_5 CHECK (actor_id <> target_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='当前拉黑关系';

CREATE TABLE user_block_history (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '操作编号',
    actor_id BIGINT NOT NULL COMMENT '发起人',
    target_id BIGINT NOT NULL COMMENT '被拉黑人',
    action TINYINT NOT NULL COMMENT '1 拉黑 2 解除',
    created_at DATETIME(3) NOT NULL COMMENT '操作时间',
    CONSTRAINT fk_user_block_history_1 FOREIGN KEY (actor_id) REFERENCES user_account (id) ON DELETE RESTRICT,
    CONSTRAINT fk_user_block_history_2 FOREIGN KEY (target_id) REFERENCES user_account (id) ON DELETE RESTRICT,
    KEY ix_user_block_history_3 (actor_id,target_id,id),
    CONSTRAINT ck_user_block_history_4 CHECK (actor_id <> target_id AND action IN (1,2))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='拉黑操作历史';

CREATE TABLE place (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '地点编号',
    name VARCHAR(120) NOT NULL COMMENT '显示名称',
    search_name VARCHAR(120) NOT NULL COMMENT '规范化检索名称',
    enabled BOOLEAN NOT NULL DEFAULT TRUE COMMENT '是否允许新选用',
    UNIQUE KEY uk_place_1 (search_name),
    CONSTRAINT ck_place_2 CHECK (enabled IN (0,1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='常用地点';

CREATE TABLE trip (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '行程编号',
    owner_id BIGINT NOT NULL COMMENT '发布者',
    origin_place_id BIGINT NULL COMMENT '出发地库地点',
    destination_place_id BIGINT NULL COMMENT '目的地库地点',
    origin_text VARCHAR(120) NOT NULL COMMENT '出发地显示快照',
    destination_text VARCHAR(120) NOT NULL COMMENT '目的地显示快照',
    origin_search VARCHAR(120) NOT NULL COMMENT '规范化出发地',
    destination_search VARCHAR(120) NOT NULL COMMENT '规范化目的地',
    trip_date DATE NOT NULL COMMENT '出发窗口起点的北京时间日期',
    time_mode TINYINT NOT NULL COMMENT '1 精确时间 2 出发范围 3 最晚到达',
    departure_start DATETIME(3) NOT NULL COMMENT '出发窗口起点',
    departure_end DATETIME(3) NOT NULL COMMENT '出发窗口终点及过期时刻',
    arrival_deadline DATETIME(3) NULL COMMENT '最晚到达时刻',
    travel_mode TINYINT NOT NULL COMMENT '1 一起打车 2 已有车辆 3 均可',
    desired_companions INT NOT NULL COMMENT '期望同行人数',
    passenger_seats INT NULL COMMENT '发布者声明的乘客座位',
    paused BOOLEAN NOT NULL DEFAULT FALSE COMMENT '主动暂停招募',
    status TINYINT NOT NULL DEFAULT 1 COMMENT '1 有效 2 取消 3 过期',
    ended_at DATETIME(3) NULL COMMENT '取消或自然过期时刻',
    notes VARCHAR(1000) NULL COMMENT '备注',
    cost_notes VARCHAR(500) NULL COMMENT '费用说明',
    version BIGINT NOT NULL DEFAULT 1 COMMENT '乐观版本',
    created_at DATETIME(3) NOT NULL COMMENT '发布时间',
    updated_at DATETIME(3) NOT NULL COMMENT '更新时间',
    CONSTRAINT fk_trip_1 FOREIGN KEY (owner_id) REFERENCES user_account (id) ON DELETE RESTRICT,
    CONSTRAINT fk_trip_2 FOREIGN KEY (origin_place_id) REFERENCES place (id) ON DELETE RESTRICT,
    CONSTRAINT fk_trip_3 FOREIGN KEY (destination_place_id) REFERENCES place (id) ON DELETE RESTRICT,
    KEY ix_trip_4 (status,paused,trip_date,departure_start,id),
    KEY ix_trip_5 (status,departure_end,id),
    KEY ix_trip_6 (owner_id,id),
    CONSTRAINT ck_trip_7 CHECK (status IN (1,2,3) AND paused IN (0,1) AND ((status = 1 AND ended_at IS NULL) OR (status IN (2,3) AND ended_at IS NOT NULL))),
    CONSTRAINT ck_trip_8 CHECK (desired_companions > 0 AND ((travel_mode = 2 AND passenger_seats IS NOT NULL AND passenger_seats > 0) OR (travel_mode IN (1,3) AND passenger_seats IS NULL))),
    CONSTRAINT ck_trip_9 CHECK ((time_mode = 1 AND departure_start = departure_end AND arrival_deadline IS NULL) OR (time_mode = 2 AND departure_start < departure_end AND arrival_deadline IS NULL) OR (time_mode = 3 AND departure_start < departure_end AND arrival_deadline IS NOT NULL AND arrival_deadline >= departure_end))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='行程';

CREATE TABLE trip_application (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '申请编号',
    trip_id BIGINT NOT NULL COMMENT '目标行程',
    user_id BIGINT NOT NULL COMMENT '申请者',
    note VARCHAR(300) NULL COMMENT '申请说明',
    status TINYINT NOT NULL DEFAULT 1 COMMENT '1 待审 2 接受 3 拒绝 4 撤回 5 终止',
    close_reason TINYINT NULL COMMENT '1 主动撤回 2 时间冲突 3 拉黑 4 取消 5 过期',
    created_at DATETIME(3) NOT NULL COMMENT '提交时间',
    resolved_at DATETIME(3) NULL COMMENT '处理时间',
    CONSTRAINT fk_trip_application_1 FOREIGN KEY (trip_id) REFERENCES trip (id) ON DELETE RESTRICT,
    CONSTRAINT fk_trip_application_2 FOREIGN KEY (user_id) REFERENCES user_account (id) ON DELETE RESTRICT,
    UNIQUE KEY uk_trip_application_3 (trip_id,user_id,id),
    KEY ix_trip_application_4 (trip_id,status,id),
    KEY ix_trip_application_5 (user_id,id),
    CONSTRAINT ck_trip_application_6 CHECK ((status = 1 AND resolved_at IS NULL AND close_reason IS NULL) OR (status IN (2,3) AND resolved_at IS NOT NULL AND close_reason IS NULL) OR (status = 4 AND resolved_at IS NOT NULL AND close_reason IS NOT NULL AND close_reason IN (1,2)) OR (status = 5 AND resolved_at IS NOT NULL AND close_reason IS NOT NULL AND close_reason IN (3,4,5)))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='申请历史';

CREATE TABLE current_application (
    trip_id BIGINT NOT NULL COMMENT '行程编号',
    user_id BIGINT NOT NULL COMMENT '申请者',
    application_id BIGINT NOT NULL COMMENT '待审申请编号',
    PRIMARY KEY (trip_id,user_id),
    CONSTRAINT fk_current_application_2 FOREIGN KEY (trip_id,user_id,application_id) REFERENCES trip_application (trip_id,user_id,id) ON DELETE RESTRICT,
    KEY ix_current_application_3 (user_id,trip_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='当前待审指针';

CREATE TABLE application_rejection (
    trip_id BIGINT NOT NULL COMMENT '行程编号',
    user_id BIGINT NOT NULL COMMENT '申请者',
    application_id BIGINT NOT NULL COMMENT '被拒申请编号',
    PRIMARY KEY (trip_id,user_id),
    CONSTRAINT fk_application_rejection_2 FOREIGN KEY (trip_id,user_id,application_id) REFERENCES trip_application (trip_id,user_id,id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='拒绝记录';

CREATE TABLE trip_participation (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '当次参与编号',
    trip_id BIGINT NOT NULL COMMENT '行程编号',
    user_id BIGINT NOT NULL COMMENT '参与用户',
    application_id BIGINT NULL COMMENT '加入者获批申请',
    kind TINYINT NOT NULL COMMENT '1 发布者 2 加入者',
    joined_at DATETIME(3) NOT NULL COMMENT '参与开始时间',
    ended_at DATETIME(3) NULL COMMENT '参与结束时间',
    end_reason TINYINT NULL COMMENT '1 主动退出 2 取消 3 过期',
    CONSTRAINT fk_trip_participation_1 FOREIGN KEY (trip_id) REFERENCES trip (id) ON DELETE RESTRICT,
    CONSTRAINT fk_trip_participation_2 FOREIGN KEY (user_id) REFERENCES user_account (id) ON DELETE RESTRICT,
    CONSTRAINT fk_trip_participation_3 FOREIGN KEY (trip_id,user_id,application_id) REFERENCES trip_application (trip_id,user_id,id) ON DELETE RESTRICT,
    UNIQUE KEY uk_trip_participation_4 (application_id),
    UNIQUE KEY uk_trip_participation_5 (trip_id,user_id,id),
    KEY ix_trip_participation_6 (user_id,id),
    CONSTRAINT ck_trip_participation_7 CHECK ((kind = 1 AND application_id IS NULL) OR (kind = 2 AND application_id IS NOT NULL)),
    CONSTRAINT ck_trip_participation_8 CHECK ((ended_at IS NULL AND end_reason IS NULL) OR (ended_at IS NOT NULL AND end_reason IS NOT NULL AND end_reason IN (1,2,3)))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='参与历史';

CREATE TABLE current_participation (
    trip_id BIGINT NOT NULL COMMENT '行程编号',
    user_id BIGINT NOT NULL COMMENT '参与用户',
    participation_id BIGINT NOT NULL COMMENT '当次参与编号',
    PRIMARY KEY (trip_id,user_id),
    CONSTRAINT fk_current_participation_2 FOREIGN KEY (trip_id,user_id,participation_id) REFERENCES trip_participation (trip_id,user_id,id) ON DELETE RESTRICT,
    KEY ix_current_participation_3 (user_id,trip_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='当前参与指针';

CREATE TABLE conversation (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '会话编号',
    kind TINYINT NOT NULL COMMENT '1 私信 2 行程群',
    pair_id BIGINT NULL COMMENT '私信用户对',
    trip_id BIGINT NULL COMMENT '群聊行程',
    consultation_trip_id BIGINT NULL COMMENT '首次咨询来源',
    last_seq BIGINT NOT NULL DEFAULT 0 COMMENT '已分配最大消息序号',
    created_at DATETIME(3) NOT NULL COMMENT '创建时间',
    CONSTRAINT fk_conversation_1 FOREIGN KEY (pair_id) REFERENCES user_pair (id) ON DELETE RESTRICT,
    CONSTRAINT fk_conversation_2 FOREIGN KEY (trip_id) REFERENCES trip (id) ON DELETE RESTRICT,
    CONSTRAINT fk_conversation_3 FOREIGN KEY (consultation_trip_id) REFERENCES trip (id) ON DELETE RESTRICT,
    UNIQUE KEY uk_conversation_4 (pair_id),
    UNIQUE KEY uk_conversation_5 (trip_id),
    UNIQUE KEY uk_conversation_6 (trip_id,id),
    CONSTRAINT ck_conversation_7 CHECK (last_seq >= 0 AND ((kind = 1 AND pair_id IS NOT NULL AND trip_id IS NULL) OR (kind = 2 AND pair_id IS NULL AND trip_id IS NOT NULL AND consultation_trip_id IS NULL)))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='私信或行程群会话';

CREATE TABLE group_membership (
    participation_id BIGINT PRIMARY KEY COMMENT '当次参与编号',
    trip_id BIGINT NOT NULL COMMENT '行程编号',
    user_id BIGINT NOT NULL COMMENT '用户编号',
    conversation_id BIGINT NOT NULL COMMENT '群会话编号',
    first_visible_seq BIGINT NOT NULL COMMENT '可见的最小消息序号',
    revoked_at DATETIME(3) NULL COMMENT '主动退出群聊的撤权时刻',
    CONSTRAINT fk_group_membership_1 FOREIGN KEY (trip_id,user_id,participation_id) REFERENCES trip_participation (trip_id,user_id,id) ON DELETE RESTRICT,
    CONSTRAINT fk_group_membership_2 FOREIGN KEY (trip_id,conversation_id) REFERENCES conversation (trip_id,id) ON DELETE RESTRICT,
    KEY ix_group_membership_3 (conversation_id,revoked_at,user_id),
    KEY ix_group_membership_4 (user_id,revoked_at,conversation_id),
    CONSTRAINT ck_group_membership_5 CHECK (first_visible_seq > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='当次群聊资格';

CREATE TABLE conversation_read (
    conversation_id BIGINT NOT NULL COMMENT '会话编号',
    user_id BIGINT NOT NULL COMMENT '读取用户',
    read_seq BIGINT NOT NULL DEFAULT 0 COMMENT '已读至该序号',
    PRIMARY KEY (conversation_id,user_id),
    CONSTRAINT fk_conversation_read_2 FOREIGN KEY (conversation_id) REFERENCES conversation (id) ON DELETE RESTRICT,
    CONSTRAINT fk_conversation_read_3 FOREIGN KEY (user_id) REFERENCES user_account (id) ON DELETE RESTRICT,
    CONSTRAINT ck_conversation_read_4 CHECK (read_seq >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='私信已读位置';

CREATE TABLE group_read (
    participation_id BIGINT PRIMARY KEY COMMENT '群资格编号',
    read_seq BIGINT NOT NULL DEFAULT 0 COMMENT '已读至该序号',
    CONSTRAINT fk_group_read_1 FOREIGN KEY (participation_id) REFERENCES group_membership (participation_id) ON DELETE RESTRICT,
    CONSTRAINT ck_group_read_2 CHECK (read_seq >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='按入群批次保存的已读位置';

CREATE TABLE contact_request (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '请求编号',
    trip_id BIGINT NOT NULL COMMENT '授权行程',
    pair_id BIGINT NOT NULL COMMENT '双方用户对',
    requester_id BIGINT NOT NULL COMMENT '请求方',
    recipient_id BIGINT NOT NULL COMMENT '接收方',
    requester_participation_id BIGINT NOT NULL COMMENT '请求方当次参与',
    recipient_participation_id BIGINT NOT NULL COMMENT '接收方当次参与',
    status TINYINT NOT NULL DEFAULT 1 COMMENT '1 待处理 2 同意 3 拒绝 4 失效',
    created_at DATETIME(3) NOT NULL COMMENT '发起时间',
    responded_at DATETIME(3) NULL COMMENT '响应时间',
    invalidated_at DATETIME(3) NULL COMMENT '失效时间',
    CONSTRAINT fk_contact_request_1 FOREIGN KEY (pair_id) REFERENCES user_pair (id) ON DELETE RESTRICT,
    CONSTRAINT fk_contact_request_2 FOREIGN KEY (trip_id,requester_id,requester_participation_id) REFERENCES trip_participation (trip_id,user_id,id) ON DELETE RESTRICT,
    CONSTRAINT fk_contact_request_3 FOREIGN KEY (trip_id,recipient_id,recipient_participation_id) REFERENCES trip_participation (trip_id,user_id,id) ON DELETE RESTRICT,
    KEY ix_contact_request_4 (trip_id,pair_id,status,id),
    KEY ix_contact_request_5 (pair_id,status,id),
    KEY ix_contact_request_6 (recipient_id,id),
    CONSTRAINT ck_contact_request_7 CHECK (requester_id <> recipient_id AND status IN (1,2,3,4))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='联系方式交换请求';

CREATE TABLE contact_card (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '卡片编号',
    request_id BIGINT NOT NULL COMMENT '交换请求',
    sender_id BIGINT NOT NULL COMMENT '发送者',
    recipient_id BIGINT NOT NULL COMMENT '指定接收者',
    kind TINYINT NOT NULL COMMENT '1 微信号 2 手机号',
    created_at DATETIME(3) NOT NULL COMMENT '发送时间',
    invalidated_at DATETIME(3) NULL COMMENT '失效时间',
    invalid_reason TINYINT NULL COMMENT '1 撤回 2 退出 3 取消 4 过期 5 拉黑 6 恢复后失效',
    CONSTRAINT fk_contact_card_1 FOREIGN KEY (request_id) REFERENCES contact_request (id) ON DELETE RESTRICT,
    CONSTRAINT fk_contact_card_2 FOREIGN KEY (sender_id) REFERENCES user_account (id) ON DELETE RESTRICT,
    CONSTRAINT fk_contact_card_3 FOREIGN KEY (recipient_id) REFERENCES user_account (id) ON DELETE RESTRICT,
    UNIQUE KEY uk_contact_card_4 (request_id,sender_id),
    CONSTRAINT ck_contact_card_5 CHECK (sender_id <> recipient_id AND kind IN (1,2)),
    CONSTRAINT ck_contact_card_6 CHECK ((invalidated_at IS NULL AND invalid_reason IS NULL) OR (invalidated_at IS NOT NULL AND invalid_reason IS NOT NULL AND invalid_reason BETWEEN 1 AND 6))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='定向联系方式卡片';

CREATE TABLE contact_card_secret (
    card_id BIGINT PRIMARY KEY COMMENT '授权卡片编号',
    key_version VARCHAR(64) NOT NULL COMMENT '外部密钥版本',
    nonce BINARY(12) NOT NULL COMMENT 'AES-GCM 随机数',
    ciphertext VARBINARY(512) NOT NULL COMMENT '密文及认证标签',
    CONSTRAINT fk_contact_card_secret_1 FOREIGN KEY (card_id) REFERENCES contact_card (id) ON DELETE RESTRICT,
    UNIQUE KEY uk_contact_card_secret_2 (key_version,nonce)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='可单独排除备份的联系方式密文';

CREATE TABLE chat_message (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '消息编号',
    conversation_id BIGINT NOT NULL COMMENT '会话编号',
    seq_no BIGINT NOT NULL COMMENT '会话内序号',
    sender_id BIGINT NULL COMMENT '用户消息发送者',
    kind TINYINT NOT NULL COMMENT '1 文字 2 系统提示 3 卡片引用',
    client_message_id VARBINARY(64) NULL COMMENT '客户端消息标识',
    request_digest BINARY(32) NULL COMMENT '客户端消息摘要',
    body VARCHAR(2000) NULL COMMENT '纯文字内容',
    system_code VARCHAR(40) NULL COMMENT '系统提示模板代码',
    system_ref_id BIGINT NULL COMMENT '模板关联业务对象',
    contact_card_id BIGINT NULL COMMENT '定向卡片引用',
    created_at DATETIME(3) NOT NULL COMMENT '持久化时间',
    CONSTRAINT fk_chat_message_1 FOREIGN KEY (conversation_id) REFERENCES conversation (id) ON DELETE RESTRICT,
    CONSTRAINT fk_chat_message_2 FOREIGN KEY (sender_id) REFERENCES user_account (id) ON DELETE RESTRICT,
    CONSTRAINT fk_chat_message_3 FOREIGN KEY (contact_card_id) REFERENCES contact_card (id) ON DELETE RESTRICT,
    UNIQUE KEY uk_chat_message_4 (conversation_id,seq_no),
    UNIQUE KEY uk_chat_message_5 (conversation_id,sender_id,client_message_id),
    UNIQUE KEY uk_chat_message_6 (contact_card_id),
    KEY ix_chat_message_7 (created_at,id),
    CONSTRAINT ck_chat_message_8 CHECK (seq_no > 0),
    CONSTRAINT ck_chat_message_9 CHECK ((kind = 1 AND sender_id IS NOT NULL AND client_message_id IS NOT NULL AND request_digest IS NOT NULL AND body IS NOT NULL AND system_code IS NULL AND system_ref_id IS NULL AND contact_card_id IS NULL) OR (kind = 2 AND sender_id IS NULL AND client_message_id IS NULL AND request_digest IS NULL AND body IS NULL AND system_code IS NOT NULL AND contact_card_id IS NULL) OR (kind = 3 AND sender_id IS NOT NULL AND client_message_id IS NULL AND request_digest IS NULL AND body IS NULL AND system_code IS NULL AND system_ref_id IS NULL AND contact_card_id IS NOT NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='会话消息';

CREATE TABLE group_message_hidden (
    message_id BIGINT NOT NULL COMMENT '群消息编号',
    viewer_id BIGINT NOT NULL COMMENT '被屏蔽用户编号',
    PRIMARY KEY (message_id,viewer_id),
    CONSTRAINT fk_group_message_hidden_2 FOREIGN KEY (message_id) REFERENCES chat_message (id) ON DELETE CASCADE,
    CONSTRAINT fk_group_message_hidden_3 FOREIGN KEY (viewer_id) REFERENCES user_account (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='发送时群消息屏蔽对象';

CREATE TABLE outbox_event (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '事件编号',
    event_type VARCHAR(48) NOT NULL COMMENT '事件代码',
    aggregate_id BIGINT NOT NULL COMMENT '业务对象的逻辑编号',
    status TINYINT NOT NULL DEFAULT 1 COMMENT '1 待投递 2 已认领 3 已完成 4 失败',
    attempts TINYINT NOT NULL DEFAULT 0 COMMENT '尝试次数',
    next_attempt_at DATETIME(3) NOT NULL COMMENT '可重试时间或认领租约到期',
    claim_token BINARY(16) NULL COMMENT '认领者凭证',
    created_at DATETIME(3) NOT NULL COMMENT '写入时间',
    KEY ix_outbox_event_1 (status,next_attempt_at,id),
    CONSTRAINT ck_outbox_event_2 CHECK (status IN (1,2,3,4) AND attempts BETWEEN 0 AND 5)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='提交后投递事件';

CREATE TABLE notification (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '通知编号',
    recipient_id BIGINT NOT NULL COMMENT '接收用户',
    event_id BIGINT NOT NULL COMMENT '来源事件的逻辑编号',
    kind VARCHAR(48) NOT NULL COMMENT '通知模板代码',
    trip_id BIGINT NOT NULL COMMENT '相关行程',
    application_id BIGINT NULL COMMENT '相关申请',
    read_at DATETIME(3) NULL COMMENT '已读时间',
    created_at DATETIME(3) NOT NULL COMMENT '创建时间',
    CONSTRAINT fk_notification_1 FOREIGN KEY (recipient_id) REFERENCES user_account (id) ON DELETE RESTRICT,
    CONSTRAINT fk_notification_2 FOREIGN KEY (trip_id) REFERENCES trip (id) ON DELETE RESTRICT,
    CONSTRAINT fk_notification_3 FOREIGN KEY (application_id) REFERENCES trip_application (id) ON DELETE RESTRICT,
    UNIQUE KEY uk_notification_4 (event_id,recipient_id,kind),
    KEY ix_notification_5 (recipient_id,id),
    KEY ix_notification_6 (recipient_id,read_at,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='站内通知';

CREATE TABLE mail_task (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '任务编号',
    token_id BIGINT NOT NULL COMMENT '关联令牌',
    key_version VARCHAR(64) NOT NULL COMMENT '外部密钥版本',
    nonce BINARY(12) NOT NULL COMMENT 'AES-GCM 随机数',
    encrypted_token VARBINARY(256) NOT NULL COMMENT '临时加密的邮件令牌',
    attempts TINYINT NOT NULL DEFAULT 0 COMMENT '尝试次数',
    available_at DATETIME(3) NOT NULL COMMENT '可执行时间或认领租约到期',
    claim_token BINARY(16) NULL COMMENT '认领者凭证',
    CONSTRAINT fk_mail_task_1 FOREIGN KEY (token_id) REFERENCES auth_token (id) ON DELETE RESTRICT,
    UNIQUE KEY uk_mail_task_2 (token_id),
    UNIQUE KEY uk_mail_task_3 (key_version,nonce),
    KEY ix_mail_task_4 (available_at,id),
    CONSTRAINT ck_mail_task_5 CHECK (attempts BETWEEN 0 AND 5)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='验证及重置邮件任务';

CREATE TABLE request_idempotency (
    user_id BIGINT NOT NULL COMMENT '操作者',
    route_key VARBINARY(128) NOT NULL COMMENT 'HTTP 方法和规范路由代码',
    idempotency_key VARBINARY(128) NOT NULL COMMENT '客户端幂等键',
    request_digest BINARY(32) NOT NULL COMMENT '含路径参数和请求体的摘要',
    http_status SMALLINT NULL COMMENT '已完成时的 HTTP 状态',
    result_summary JSON NULL COMMENT '无敏感数据的重放结果',
    expires_at DATETIME(3) NOT NULL COMMENT '记录过期时间',
    PRIMARY KEY (user_id,route_key,idempotency_key),
    CONSTRAINT fk_request_idempotency_2 FOREIGN KEY (user_id) REFERENCES user_account (id) ON DELETE RESTRICT,
    KEY ix_request_idempotency_3 (expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='HTTP 关键操作幂等';

CREATE TABLE report_case (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '案件编号',
    reporter_id BIGINT NOT NULL COMMENT '举报者',
    target_kind TINYINT NOT NULL COMMENT '1 用户 2 行程 3 消息 4 反馈',
    target_id BIGINT NULL COMMENT '目标逻辑编号',
    reason VARCHAR(1000) NOT NULL COMMENT '举报原因或反馈',
    status TINYINT NOT NULL DEFAULT 1 COMMENT '1 待处理 2 处理中 3 已关闭',
    created_at DATETIME(3) NOT NULL COMMENT '提交时间',
    closed_at DATETIME(3) NULL COMMENT '结束时间',
    KEY ix_report_case_1 (reporter_id,id),
    KEY ix_report_case_2 (status,id),
    KEY ix_report_case_3 (created_at,id),
    CONSTRAINT ck_report_case_4 CHECK (status IN (1,2,3)),
    CONSTRAINT ck_report_case_5 CHECK ((target_kind IN (1,2,3) AND target_id IS NOT NULL) OR (target_kind = 4 AND target_id IS NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='举报或反馈案件';

CREATE TABLE report_evidence (
    report_id BIGINT NOT NULL COMMENT '案件编号',
    position_no TINYINT NOT NULL COMMENT '目标 0，可见上下文相对位置 -2 至 2',
    source_id BIGINT NOT NULL COMMENT '原对象逻辑编号',
    snapshot JSON NOT NULL COMMENT '最小必要证据，不含联系方式卡片内容',
    PRIMARY KEY (report_id,position_no),
    CONSTRAINT fk_report_evidence_2 FOREIGN KEY (report_id) REFERENCES report_case (id) ON DELETE CASCADE,
    CONSTRAINT ck_report_evidence_3 CHECK (position_no BETWEEN -2 AND 2)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='案件证据快照';

CREATE TABLE report_access (
    report_id BIGINT NOT NULL COMMENT '案件编号',
    admin_id BIGINT NOT NULL COMMENT '获授权管理员',
    granted_by BIGINT NOT NULL COMMENT '授权操作者',
    created_at DATETIME(3) NOT NULL COMMENT '授权时间',
    PRIMARY KEY (report_id,admin_id),
    CONSTRAINT fk_report_access_2 FOREIGN KEY (report_id) REFERENCES report_case (id) ON DELETE CASCADE,
    CONSTRAINT fk_report_access_3 FOREIGN KEY (admin_id) REFERENCES user_account (id) ON DELETE RESTRICT,
    CONSTRAINT fk_report_access_4 FOREIGN KEY (granted_by) REFERENCES user_account (id) ON DELETE RESTRICT,
    KEY ix_report_access_5 (admin_id,report_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='案件访问授权';

CREATE TABLE report_action (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '处理记录编号',
    report_id BIGINT NOT NULL COMMENT '案件编号',
    actor_id BIGINT NOT NULL COMMENT '处理者历史编号',
    action_code VARCHAR(48) NOT NULL COMMENT '操作代码',
    note VARCHAR(1000) NULL COMMENT '处理说明',
    created_at DATETIME(3) NOT NULL COMMENT '处理时间',
    CONSTRAINT fk_report_action_1 FOREIGN KEY (report_id) REFERENCES report_case (id) ON DELETE CASCADE,
    KEY ix_report_action_2 (report_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='案件处理记录';

CREATE TABLE admin_audit (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '审计记录编号',
    actor_id BIGINT NOT NULL COMMENT '操作者历史编号',
    action_code VARCHAR(48) NOT NULL COMMENT '操作代码',
    object_kind VARCHAR(48) NOT NULL COMMENT '管理对象类型代码',
    object_id BIGINT NOT NULL COMMENT '对象逻辑编号',
    created_at DATETIME(3) NOT NULL COMMENT '操作时间',
    KEY ix_admin_audit_1 (object_kind,object_id,id),
    KEY ix_admin_audit_2 (created_at,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='管理审计';

CREATE TABLE app_setting (
    setting_key VARCHAR(64) PRIMARY KEY COMMENT '配置代码',
    setting_value JSON NOT NULL COMMENT '配置值',
    updated_at DATETIME(3) NOT NULL COMMENT '配置更新时间'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='基础运营配置';

INSERT INTO role (code) VALUES ('operator');
INSERT INTO permission (code) VALUES
    ('REPORT_QUEUE_READ'), ('REPORT_ASSIGN'), ('REPORT_HANDLE'),
    ('USER_MANAGE'), ('TRIP_MANAGE'), ('PLACE_MANAGE');
INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id FROM role r CROSS JOIN permission p
WHERE r.code = 'operator'
  AND p.code IN ('REPORT_QUEUE_READ', 'REPORT_ASSIGN', 'REPORT_HANDLE',
                 'USER_MANAGE', 'TRIP_MANAGE', 'PLACE_MANAGE');

INSERT INTO app_setting (setting_key, setting_value, updated_at)
VALUES ('pilot_timezone', JSON_QUOTE('Asia/Shanghai'), UTC_TIMESTAMP(3));

