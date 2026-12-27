# WAYGO（维途）V1.0 数据库详细设计

| 项目 | 设计基线 |
| --- | --- |
| 适用范围 | WAYGO 首版单校试点 |
| 数据库 | MySQL 8.4 LTS，InnoDB，utf8mb4，默认排序规则 utf8mb4_0900_ai_ci |
| 数据访问 | MyBatis-Plus，锁定读、可见性过滤和批量状态变更使用显式 SQL |
| 时间 | UTC 写入 DATETIME(3)，按 Asia/Shanghai 解释表单、日期筛选和展示 |
| 版本 | V1 初始化基线加 V2 行程草稿迁移 |

设计依据为 [产品需求确认版](./WAYGO_产品需求文档_PRD_V1.0_确认版.md) 和 [系统架构设计](./WAYGO_系统架构设计文档_V1.0.md)。物理结构以 [初始化迁移](../db/migration/V1__init_waygo.sql) 和 [V2 行程草稿迁移](../db/migration/V2__trip_draft.sql) 为准。V1 已部署环境只追加执行 V2，不修改已执行脚本。

## 1. 物理设计约定

- 表名和字段使用小写下划线。独立实体用自增 BIGINT 主键，指针、关系和批次读位用业务键。对外传输的数据库 ID 使用十进制字符串，时间使用带时区的 ISO 8601。
- 应用在写入前统一处理邮箱两端空白并按登录规则转换大小写，再以二进制排序规则约束规范化邮箱唯一。公开资料查询单独投影，业务资料完成条件仅为昵称非空且非空白。学校和学院允许为空，填写内容标注未核验。
- 外键默认限制删除。只有群消息的屏蔽明细、举报的证据及处理明细随各自归属主记录清理。举报目标、审计对象、历史来源事件使用逻辑编号。保留时间互相独立。
- 账号注册在同一事务创建账号、空资料和日程锁行，停用账号使用状态并主动销毁会话。行程及用户编号作为历史引用保留。外键约束归属，交易状态、权限和跨行条件由服务事务复核。
- 首次安装按版本顺序执行初始化迁移及后续迁移，已部署版本的脚本按校验和管理。先建专用库并选择该库，再执行迁移。基础数据只初始化试点时区及运营角色权限，管理员账号由部署流程对已验证账户授予角色。

## 2. 实体关系

以下按模块展示核心关系。字段字典给出完整约束，图中的用户对、有效行程、当前参与和读位用于说明归属关系。

```mermaid
erDiagram
    USER_ACCOUNT ||--o| USER_PROFILE : has
    USER_ACCOUNT ||--o| USER_SCHEDULE_LOCK : locks
    USER_ACCOUNT ||--o{ TRIP : publishes
    USER_ACCOUNT ||--o{ TRIP_DRAFT : owns
    TRIP ||--o{ TRIP_APPLICATION : receives
    TRIP ||--o{ TRIP_PARTICIPATION : includes
    TRIP_APPLICATION ||--o| CURRENT_APPLICATION : pending
    TRIP_APPLICATION ||--o| APPLICATION_REJECTION : rejected
    TRIP_APPLICATION o|--o| TRIP_PARTICIPATION : approves
    TRIP_PARTICIPATION ||--o| CURRENT_PARTICIPATION : active
    TRIP ||--o| CONVERSATION : has_group
    USER_PAIR ||--o| CONVERSATION : has_private_chat
    CONVERSATION ||--o{ CHAT_MESSAGE : contains
    CHAT_MESSAGE ||--o{ GROUP_MESSAGE_HIDDEN : hides
    CONVERSATION ||--o{ GROUP_MEMBERSHIP : grants
    TRIP_PARTICIPATION ||--o| GROUP_MEMBERSHIP : joins
    TRIP ||--o{ CONTACT_REQUEST : scopes
    CONTACT_REQUEST ||--o{ CONTACT_CARD : grants
    CONTACT_CARD ||--o| CONTACT_CARD_SECRET : protects
    USER_ACCOUNT ||--o{ NOTIFICATION : receives
    REPORT_CASE ||--o{ REPORT_EVIDENCE : preserves
```

### 账号、资料及关系

```mermaid
erDiagram
    USER_ACCOUNT ||--o| USER_PROFILE : has
    USER_ACCOUNT ||--o{ AUTH_TOKEN : receives
    USER_ACCOUNT ||--o{ LOGIN_SESSION : opens
    USER_ACCOUNT ||--o{ USER_ROLE : holds
    ROLE ||--o{ USER_ROLE : grants
    ROLE ||--o{ ROLE_PERMISSION : groups
    PERMISSION ||--o{ ROLE_PERMISSION : includes
    USER_ACCOUNT ||--o{ USER_PAIR : participates
    USER_ACCOUNT ||--o{ USER_FOLLOW : follows
    USER_ACCOUNT ||--o{ USER_BLOCK : blocks
    USER_ACCOUNT ||--o{ USER_BLOCK_HISTORY : records
```

### 行程、名额及申请

```mermaid
erDiagram
    USER_ACCOUNT ||--o| USER_SCHEDULE_LOCK : owns
    USER_ACCOUNT ||--o{ TRIP : publishes
    USER_ACCOUNT ||--o{ TRIP_DRAFT : owns
    PLACE o|--o{ TRIP : origin
    PLACE o|--o{ TRIP : destination
    TRIP ||--o{ TRIP_APPLICATION : receives
    USER_ACCOUNT ||--o{ TRIP_APPLICATION : submits
    TRIP_APPLICATION ||--o| CURRENT_APPLICATION : pending
    TRIP_APPLICATION ||--o| APPLICATION_REJECTION : rejected
    TRIP_APPLICATION o|--o| TRIP_PARTICIPATION : approves
    TRIP ||--o{ TRIP_PARTICIPATION : includes
    TRIP_PARTICIPATION ||--o| CURRENT_PARTICIPATION : active
```

### 聊天及联系方式

```mermaid
erDiagram
    USER_PAIR ||--o| CONVERSATION : private
    TRIP ||--o| CONVERSATION : group_chat
    CONVERSATION ||--o{ CONVERSATION_READ : tracks
    CONVERSATION ||--o{ GROUP_MEMBERSHIP : grants
    TRIP_PARTICIPATION ||--o| GROUP_MEMBERSHIP : joins
    GROUP_MEMBERSHIP ||--o| GROUP_READ : tracks
    CONVERSATION ||--o{ CHAT_MESSAGE : contains
    CHAT_MESSAGE ||--o{ GROUP_MESSAGE_HIDDEN : hides
    USER_PAIR ||--o{ CONTACT_REQUEST : exchanges
    TRIP_PARTICIPATION ||--o{ CONTACT_REQUEST : authorizes
    CONTACT_REQUEST ||--o{ CONTACT_CARD : grants
    CONTACT_CARD ||--o| CONTACT_CARD_SECRET : protects
    CONTACT_CARD o|--o| CHAT_MESSAGE : referenced
```

### 通知、事件、举报及运营

```mermaid
erDiagram
    USER_ACCOUNT ||--o{ NOTIFICATION : receives
    TRIP ||--o{ NOTIFICATION : concerns
    TRIP_APPLICATION o|--o{ NOTIFICATION : concerns
    OUTBOX_EVENT ||..o{ NOTIFICATION : logical_source
    AUTH_TOKEN ||--o| MAIL_TASK : delivers
    USER_ACCOUNT ||--o{ REQUEST_IDEMPOTENCY : submits
    REPORT_CASE ||--o{ REPORT_ACCESS : authorizes
    REPORT_CASE ||--o{ REPORT_EVIDENCE : preserves
    REPORT_CASE ||--o{ REPORT_ACTION : resolves
    REPORT_CASE ||..o{ ADMIN_AUDIT : logical_target
```

## 3. 数据字典

字段定义列标注 SQL 类型、空值、默认值和字段主键。无显式默认值的必填业务字段由应用赋值。各表下方列出具有业务语义的索引和约束，外键需要的辅助索引由 InnoDB 补齐。DDL 的约束名以迁移脚本为准。

### `user_account` · 用户账号

| 字段 | 定义 | 含义 |
| --- | --- | --- |
| `id` | `BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY` | 账号编号 |
| `email_normalized` | `VARCHAR(254) COLLATE utf8mb4_bin NOT NULL` | 规范化邮箱 |
| `password_hash` | `VARCHAR(100) NOT NULL` | BCrypt 摘要 |
| `status` | `TINYINT NOT NULL DEFAULT 1` | 1 正常 2 停用 |
| `email_verified_at` | `DATETIME(3) NULL` | 邮箱验证时间 |
| `created_at` | `DATETIME(3) NOT NULL` | 创建时间 |

- `UNIQUE KEY (email_normalized)`
- `CHECK (status IN (1,2))`

### `user_profile` · 公开资料

| 字段 | 定义 | 含义 |
| --- | --- | --- |
| `user_id` | `BIGINT PRIMARY KEY` | 用户编号 |
| `nickname` | `VARCHAR(50) NULL` | 昵称 |
| `school` | `VARCHAR(120) NULL` | 学校 |
| `college` | `VARCHAR(120) NULL` | 学院 |
| `avatar_key` | `VARCHAR(255) NULL` | 头像文件键 |
| `gender` | `TINYINT NULL` | 1 男 2 女 3 非二元 4 其他，空值不公开 |
| `updated_at` | `DATETIME(3) NOT NULL` | 更新时间 |

- `FOREIGN KEY (user_id) REFERENCES user_account (id) ON DELETE RESTRICT`
- `CHECK (gender IN (1,2,3,4))`

### `auth_token` · 一次性账号令牌

| 字段 | 定义 | 含义 |
| --- | --- | --- |
| `id` | `BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY` | 令牌编号 |
| `user_id` | `BIGINT NOT NULL` | 账号编号 |
| `kind` | `TINYINT NOT NULL` | 1 邮箱验证 2 密码重置 |
| `token_digest` | `BINARY(32) NOT NULL` | 令牌摘要 |
| `expires_at` | `DATETIME(3) NOT NULL` | 到期时间 |
| `used_at` | `DATETIME(3) NULL` | 使用或作废时间 |
| `created_at` | `DATETIME(3) NOT NULL` | 签发时间 |

- `FOREIGN KEY (user_id) REFERENCES user_account (id) ON DELETE RESTRICT`
- `UNIQUE KEY (token_digest)`
- `KEY (expires_at,id)`
- `CHECK (kind IN (1,2))`

### `login_session` · 服务端会话

| 字段 | 定义 | 含义 |
| --- | --- | --- |
| `id` | `BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY` | 会话编号 |
| `user_id` | `BIGINT NOT NULL` | 账号编号 |
| `session_digest` | `BINARY(32) NOT NULL` | 会话凭证摘要 |
| `csrf_secret` | `BINARY(32) NOT NULL` | 会话的 CSRF 校验材料 |
| `created_at` | `DATETIME(3) NOT NULL` | 创建时间 |
| `expires_at` | `DATETIME(3) NOT NULL` | 失效时间 |

- `FOREIGN KEY (user_id) REFERENCES user_account (id) ON DELETE RESTRICT`
- `UNIQUE KEY (session_digest)`
- `KEY (expires_at,id)`

### `role` · 角色字典

| 字段 | 定义 | 含义 |
| --- | --- | --- |
| `id` | `BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY` | 角色编号 |
| `code` | `VARCHAR(48) NOT NULL` | 角色代码 |

- `UNIQUE KEY (code)`

### `permission` · 权限字典

| 字段 | 定义 | 含义 |
| --- | --- | --- |
| `id` | `BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY` | 权限编号 |
| `code` | `VARCHAR(48) NOT NULL` | 权限代码 |

- `UNIQUE KEY (code)`

### `user_role` · 用户角色

| 字段 | 定义 | 含义 |
| --- | --- | --- |
| `user_id` | `BIGINT NOT NULL` | 用户编号 |
| `role_id` | `BIGINT NOT NULL` | 角色编号 |

- `PRIMARY KEY (user_id,role_id)`
- `FOREIGN KEY (user_id) REFERENCES user_account (id) ON DELETE RESTRICT`
- `FOREIGN KEY (role_id) REFERENCES role (id) ON DELETE RESTRICT`

### `role_permission` · 角色权限

| 字段 | 定义 | 含义 |
| --- | --- | --- |
| `role_id` | `BIGINT NOT NULL` | 角色编号 |
| `permission_id` | `BIGINT NOT NULL` | 权限编号 |

- `PRIMARY KEY (role_id,permission_id)`
- `FOREIGN KEY (role_id) REFERENCES role (id) ON DELETE RESTRICT`
- `FOREIGN KEY (permission_id) REFERENCES permission (id) ON DELETE RESTRICT`

### `user_schedule_lock` · 用户日程互斥

| 字段 | 定义 | 含义 |
| --- | --- | --- |
| `user_id` | `BIGINT PRIMARY KEY` | 注册时创建的用户锁行 |

- `FOREIGN KEY (user_id) REFERENCES user_account (id) ON DELETE RESTRICT`

### `user_pair` · 无序用户对

| 字段 | 定义 | 含义 |
| --- | --- | --- |
| `id` | `BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY` | 用户对编号 |
| `low_user_id` | `BIGINT NOT NULL` | 较小用户编号 |
| `high_user_id` | `BIGINT NOT NULL` | 较大用户编号 |
| `low_dm_used` | `TINYINT NOT NULL DEFAULT 0` | 较小编号方的陌生私信消耗 |
| `high_dm_used` | `TINYINT NOT NULL DEFAULT 0` | 较大编号方的陌生私信消耗 |

- `FOREIGN KEY (low_user_id) REFERENCES user_account (id) ON DELETE RESTRICT`
- `FOREIGN KEY (high_user_id) REFERENCES user_account (id) ON DELETE RESTRICT`
- `UNIQUE KEY (low_user_id,high_user_id)`
- `CHECK (low_user_id < high_user_id AND low_dm_used BETWEEN 0 AND 5 AND high_dm_used BETWEEN 0 AND 5)`

### `user_follow` · 关注关系

| 字段 | 定义 | 含义 |
| --- | --- | --- |
| `actor_id` | `BIGINT NOT NULL` | 关注者 |
| `target_id` | `BIGINT NOT NULL` | 被关注者 |
| `created_at` | `DATETIME(3) NOT NULL` | 关注时间 |

- `PRIMARY KEY (actor_id,target_id)`
- `FOREIGN KEY (actor_id) REFERENCES user_account (id) ON DELETE RESTRICT`
- `FOREIGN KEY (target_id) REFERENCES user_account (id) ON DELETE RESTRICT`
- `KEY (target_id,actor_id)`
- `CHECK (actor_id <> target_id)`

### `user_block` · 当前拉黑关系

| 字段 | 定义 | 含义 |
| --- | --- | --- |
| `actor_id` | `BIGINT NOT NULL` | 发起人 |
| `target_id` | `BIGINT NOT NULL` | 被拉黑人 |
| `created_at` | `DATETIME(3) NOT NULL` | 拉黑时间 |

- `PRIMARY KEY (actor_id,target_id)`
- `FOREIGN KEY (actor_id) REFERENCES user_account (id) ON DELETE RESTRICT`
- `FOREIGN KEY (target_id) REFERENCES user_account (id) ON DELETE RESTRICT`
- `KEY (target_id,actor_id)`
- `CHECK (actor_id <> target_id)`

### `user_block_history` · 拉黑操作历史

| 字段 | 定义 | 含义 |
| --- | --- | --- |
| `id` | `BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY` | 操作编号 |
| `actor_id` | `BIGINT NOT NULL` | 发起人 |
| `target_id` | `BIGINT NOT NULL` | 被拉黑人 |
| `action` | `TINYINT NOT NULL` | 1 拉黑 2 解除 |
| `created_at` | `DATETIME(3) NOT NULL` | 操作时间 |

- `FOREIGN KEY (actor_id) REFERENCES user_account (id) ON DELETE RESTRICT`
- `FOREIGN KEY (target_id) REFERENCES user_account (id) ON DELETE RESTRICT`
- `KEY (actor_id,target_id,id)`
- `CHECK (actor_id <> target_id AND action IN (1,2))`

### `place` · 常用地点

| 字段 | 定义 | 含义 |
| --- | --- | --- |
| `id` | `BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY` | 地点编号 |
| `name` | `VARCHAR(120) NOT NULL` | 显示名称 |
| `search_name` | `VARCHAR(120) NOT NULL` | 规范化检索名称 |
| `enabled` | `BOOLEAN NOT NULL DEFAULT TRUE` | 是否允许新选用 |

- `UNIQUE KEY (search_name)`
- `CHECK (enabled IN (0,1))`

### `trip` · 行程

| 字段 | 定义 | 含义 |
| --- | --- | --- |
| `id` | `BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY` | 行程编号 |
| `owner_id` | `BIGINT NOT NULL` | 发布者 |
| `origin_place_id` | `BIGINT NULL` | 出发地库地点 |
| `destination_place_id` | `BIGINT NULL` | 目的地库地点 |
| `origin_text` | `VARCHAR(120) NOT NULL` | 出发地显示快照 |
| `destination_text` | `VARCHAR(120) NOT NULL` | 目的地显示快照 |
| `origin_search` | `VARCHAR(120) NOT NULL` | 规范化出发地 |
| `destination_search` | `VARCHAR(120) NOT NULL` | 规范化目的地 |
| `trip_date` | `DATE NOT NULL` | 出发窗口起点的北京时间日期 |
| `time_mode` | `TINYINT NOT NULL` | 1 精确时间 2 出发范围 3 最晚到达 |
| `departure_start` | `DATETIME(3) NOT NULL` | 出发窗口起点 |
| `departure_end` | `DATETIME(3) NOT NULL` | 出发窗口终点及过期时刻 |
| `arrival_deadline` | `DATETIME(3) NULL` | 最晚到达时刻 |
| `travel_mode` | `TINYINT NOT NULL` | 1 一起打车 2 已有车辆 3 均可 |
| `desired_companions` | `INT NOT NULL` | 期望同行人数 |
| `passenger_seats` | `INT NULL` | 发布者声明的乘客座位 |
| `paused` | `BOOLEAN NOT NULL DEFAULT FALSE` | 主动暂停招募 |
| `status` | `TINYINT NOT NULL DEFAULT 1` | 1 有效 2 取消 3 过期 |
| `ended_at` | `DATETIME(3) NULL` | 取消或自然过期时刻 |
| `notes` | `VARCHAR(1000) NULL` | 备注 |
| `cost_notes` | `VARCHAR(500) NULL` | 费用说明 |
| `version` | `BIGINT NOT NULL DEFAULT 1` | 乐观版本 |
| `created_at` | `DATETIME(3) NOT NULL` | 发布时间 |
| `updated_at` | `DATETIME(3) NOT NULL` | 更新时间 |

- `FOREIGN KEY (owner_id) REFERENCES user_account (id) ON DELETE RESTRICT`
- `FOREIGN KEY (origin_place_id) REFERENCES place (id) ON DELETE RESTRICT`
- `FOREIGN KEY (destination_place_id) REFERENCES place (id) ON DELETE RESTRICT`
- `KEY (status,paused,trip_date,departure_start,id)`
- `KEY (status,departure_end,id)`
- `KEY (owner_id,id)`
- `CHECK (status IN (1,2,3) AND paused IN (0,1) AND ((status = 1 AND ended_at IS NULL) OR (status IN (2,3) AND ended_at IS NOT NULL)))`
- `CHECK (desired_companions > 0 AND ((travel_mode = 2 AND passenger_seats IS NOT NULL AND passenger_seats > 0) OR (travel_mode IN (1,3) AND passenger_seats IS NULL)))`
- `CHECK ((time_mode = 1 AND departure_start = departure_end AND arrival_deadline IS NULL) OR (time_mode = 2 AND departure_start < departure_end AND arrival_deadline IS NULL) OR (time_mode = 3 AND departure_start < departure_end AND arrival_deadline IS NOT NULL AND arrival_deadline >= departure_end))`

### `trip_draft` · 私有行程草稿

| 字段 | 定义 | 含义 |
| --- | --- | --- |
| `id` | `BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY` | 草稿编号 |
| `owner_id` | `BIGINT NOT NULL` | 草稿作者 |
| `draft_payload` | `JSON NOT NULL` | 行程编辑字段快照，允许缺少发布必填项 |
| `version` | `BIGINT NOT NULL DEFAULT 1` | 乐观并发版本 |
| `created_at` | `DATETIME(3) NOT NULL` | 创建时间 |
| `updated_at` | `DATETIME(3) NOT NULL` | 最近保存时间 |

- `FOREIGN KEY (owner_id) REFERENCES user_account (id) ON DELETE RESTRICT`
- `KEY (owner_id,updated_at,id)` 按本人最近保存时间列出草稿
- 草稿接口始终按当前用户过滤。草稿不关联公开行程，不参与大厅、申请、日程冲突、名额和群聊查询。
- 发布草稿在事务内锁定草稿、校验完整字段与时间冲突、创建 `trip` 并删除或标记该草稿已发布。重复请求通过幂等键及草稿状态防止重复生成行程。

### `trip_application` · 申请历史

| 字段 | 定义 | 含义 |
| --- | --- | --- |
| `id` | `BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY` | 申请编号 |
| `trip_id` | `BIGINT NOT NULL` | 目标行程 |
| `user_id` | `BIGINT NOT NULL` | 申请者 |
| `note` | `VARCHAR(300) NULL` | 申请说明 |
| `status` | `TINYINT NOT NULL DEFAULT 1` | 1 待审 2 接受 3 拒绝 4 撤回 5 终止 |
| `close_reason` | `TINYINT NULL` | 1 主动撤回 2 时间冲突 3 拉黑 4 取消 5 过期 |
| `created_at` | `DATETIME(3) NOT NULL` | 提交时间 |
| `resolved_at` | `DATETIME(3) NULL` | 处理时间 |

- `FOREIGN KEY (trip_id) REFERENCES trip (id) ON DELETE RESTRICT`
- `FOREIGN KEY (user_id) REFERENCES user_account (id) ON DELETE RESTRICT`
- `UNIQUE KEY (trip_id,user_id,id)`
- `KEY (trip_id,status,id)`
- `KEY (user_id,id)`
- `CHECK ((status = 1 AND resolved_at IS NULL AND close_reason IS NULL) OR (status IN (2,3) AND resolved_at IS NOT NULL AND close_reason IS NULL) OR (status = 4 AND resolved_at IS NOT NULL AND close_reason IS NOT NULL AND close_reason IN (1,2)) OR (status = 5 AND resolved_at IS NOT NULL AND close_reason IS NOT NULL AND close_reason IN (3,4,5)))`

### `current_application` · 当前待审指针

| 字段 | 定义 | 含义 |
| --- | --- | --- |
| `trip_id` | `BIGINT NOT NULL` | 行程编号 |
| `user_id` | `BIGINT NOT NULL` | 申请者 |
| `application_id` | `BIGINT NOT NULL` | 待审申请编号 |

- `PRIMARY KEY (trip_id,user_id)`
- `FOREIGN KEY (trip_id,user_id,application_id) REFERENCES trip_application (trip_id,user_id,id) ON DELETE RESTRICT`
- `KEY (user_id,trip_id)`

### `application_rejection` · 拒绝记录

| 字段 | 定义 | 含义 |
| --- | --- | --- |
| `trip_id` | `BIGINT NOT NULL` | 行程编号 |
| `user_id` | `BIGINT NOT NULL` | 申请者 |
| `application_id` | `BIGINT NOT NULL` | 被拒申请编号 |

- `PRIMARY KEY (trip_id,user_id)`
- `FOREIGN KEY (trip_id,user_id,application_id) REFERENCES trip_application (trip_id,user_id,id) ON DELETE RESTRICT`

### `trip_participation` · 参与历史

| 字段 | 定义 | 含义 |
| --- | --- | --- |
| `id` | `BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY` | 当次参与编号 |
| `trip_id` | `BIGINT NOT NULL` | 行程编号 |
| `user_id` | `BIGINT NOT NULL` | 参与用户 |
| `application_id` | `BIGINT NULL` | 加入者获批申请 |
| `kind` | `TINYINT NOT NULL` | 1 发布者 2 加入者 |
| `joined_at` | `DATETIME(3) NOT NULL` | 参与开始时间 |
| `ended_at` | `DATETIME(3) NULL` | 参与结束时间 |
| `end_reason` | `TINYINT NULL` | 1 主动退出 2 取消 3 过期 |

- `FOREIGN KEY (trip_id) REFERENCES trip (id) ON DELETE RESTRICT`
- `FOREIGN KEY (user_id) REFERENCES user_account (id) ON DELETE RESTRICT`
- `FOREIGN KEY (trip_id,user_id,application_id) REFERENCES trip_application (trip_id,user_id,id) ON DELETE RESTRICT`
- `UNIQUE KEY (application_id)`
- `UNIQUE KEY (trip_id,user_id,id)`
- `KEY (user_id,id)`
- `CHECK ((kind = 1 AND application_id IS NULL) OR (kind = 2 AND application_id IS NOT NULL))`
- `CHECK ((ended_at IS NULL AND end_reason IS NULL) OR (ended_at IS NOT NULL AND end_reason IS NOT NULL AND end_reason IN (1,2,3)))`

### `current_participation` · 当前参与指针

| 字段 | 定义 | 含义 |
| --- | --- | --- |
| `trip_id` | `BIGINT NOT NULL` | 行程编号 |
| `user_id` | `BIGINT NOT NULL` | 参与用户 |
| `participation_id` | `BIGINT NOT NULL` | 当次参与编号 |

- `PRIMARY KEY (trip_id,user_id)`
- `FOREIGN KEY (trip_id,user_id,participation_id) REFERENCES trip_participation (trip_id,user_id,id) ON DELETE RESTRICT`
- `KEY (user_id,trip_id)`

### `conversation` · 私信或行程群会话

| 字段 | 定义 | 含义 |
| --- | --- | --- |
| `id` | `BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY` | 会话编号 |
| `kind` | `TINYINT NOT NULL` | 1 私信 2 行程群 |
| `pair_id` | `BIGINT NULL` | 私信用户对 |
| `trip_id` | `BIGINT NULL` | 群聊行程 |
| `consultation_trip_id` | `BIGINT NULL` | 首次咨询来源 |
| `last_seq` | `BIGINT NOT NULL DEFAULT 0` | 已分配最大消息序号 |
| `created_at` | `DATETIME(3) NOT NULL` | 创建时间 |

- `FOREIGN KEY (pair_id) REFERENCES user_pair (id) ON DELETE RESTRICT`
- `FOREIGN KEY (trip_id) REFERENCES trip (id) ON DELETE RESTRICT`
- `FOREIGN KEY (consultation_trip_id) REFERENCES trip (id) ON DELETE RESTRICT`
- `UNIQUE KEY (pair_id)`
- `UNIQUE KEY (trip_id)`
- `UNIQUE KEY (trip_id,id)`
- `CHECK (last_seq >= 0 AND ((kind = 1 AND pair_id IS NOT NULL AND trip_id IS NULL) OR (kind = 2 AND pair_id IS NULL AND trip_id IS NOT NULL AND consultation_trip_id IS NULL)))`

### `group_membership` · 当次群聊资格

| 字段 | 定义 | 含义 |
| --- | --- | --- |
| `participation_id` | `BIGINT PRIMARY KEY` | 当次参与编号 |
| `trip_id` | `BIGINT NOT NULL` | 行程编号 |
| `user_id` | `BIGINT NOT NULL` | 用户编号 |
| `conversation_id` | `BIGINT NOT NULL` | 群会话编号 |
| `first_visible_seq` | `BIGINT NOT NULL` | 可见的最小消息序号 |
| `revoked_at` | `DATETIME(3) NULL` | 主动退出群聊的撤权时刻 |

- `FOREIGN KEY (trip_id,user_id,participation_id) REFERENCES trip_participation (trip_id,user_id,id) ON DELETE RESTRICT`
- `FOREIGN KEY (trip_id,conversation_id) REFERENCES conversation (trip_id,id) ON DELETE RESTRICT`
- `KEY (conversation_id,revoked_at,user_id)`
- `KEY (user_id,revoked_at,conversation_id)`
- `CHECK (first_visible_seq > 0)`

### `conversation_read` · 私信已读位置

| 字段 | 定义 | 含义 |
| --- | --- | --- |
| `conversation_id` | `BIGINT NOT NULL` | 会话编号 |
| `user_id` | `BIGINT NOT NULL` | 读取用户 |
| `read_seq` | `BIGINT NOT NULL DEFAULT 0` | 已读至该序号 |

- `PRIMARY KEY (conversation_id,user_id)`
- `FOREIGN KEY (conversation_id) REFERENCES conversation (id) ON DELETE RESTRICT`
- `FOREIGN KEY (user_id) REFERENCES user_account (id) ON DELETE RESTRICT`
- `CHECK (read_seq >= 0)`

### `group_read` · 按入群批次保存的已读位置

| 字段 | 定义 | 含义 |
| --- | --- | --- |
| `participation_id` | `BIGINT PRIMARY KEY` | 群资格编号 |
| `read_seq` | `BIGINT NOT NULL DEFAULT 0` | 已读至该序号 |

- `FOREIGN KEY (participation_id) REFERENCES group_membership (participation_id) ON DELETE RESTRICT`
- `CHECK (read_seq >= 0)`

### `contact_request` · 联系方式交换请求

| 字段 | 定义 | 含义 |
| --- | --- | --- |
| `id` | `BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY` | 请求编号 |
| `trip_id` | `BIGINT NOT NULL` | 授权行程 |
| `pair_id` | `BIGINT NOT NULL` | 双方用户对 |
| `requester_id` | `BIGINT NOT NULL` | 请求方 |
| `recipient_id` | `BIGINT NOT NULL` | 接收方 |
| `requester_participation_id` | `BIGINT NOT NULL` | 请求方当次参与 |
| `recipient_participation_id` | `BIGINT NOT NULL` | 接收方当次参与 |
| `status` | `TINYINT NOT NULL DEFAULT 1` | 1 待处理 2 同意 3 拒绝 4 完成 5 主动结束 6 失效 |
| `requester_card_decision` | `TINYINT NOT NULL DEFAULT 0` | 请求方决定：0 未决定 1 已分享 2 不分享 |
| `recipient_card_decision` | `TINYINT NOT NULL DEFAULT 0` | 接收方决定：0 未决定 1 已分享 2 不分享 |
| `created_at` | `DATETIME(3) NOT NULL` | 发起时间 |
| `responded_at` | `DATETIME(3) NULL` | 响应时间 |
| `closed_at` | `DATETIME(3) NULL` | 主动结束时间 |
| `invalidated_at` | `DATETIME(3) NULL` | 失效时间 |

- `FOREIGN KEY (pair_id) REFERENCES user_pair (id) ON DELETE RESTRICT`
- `FOREIGN KEY (trip_id,requester_id,requester_participation_id) REFERENCES trip_participation (trip_id,user_id,id) ON DELETE RESTRICT`
- `FOREIGN KEY (trip_id,recipient_id,recipient_participation_id) REFERENCES trip_participation (trip_id,user_id,id) ON DELETE RESTRICT`
- `KEY (trip_id,pair_id,status,id)`
- `KEY (pair_id,status,id)`
- `KEY (recipient_id,id)`
- `CHECK (requester_id <> recipient_id AND status IN (1,2,3,4,5,6) AND requester_card_decision IN (0,1,2) AND recipient_card_decision IN (0,1,2))`
- 活动请求唯一性由先锁行程、再锁用户对的事务规则保证，仅 PENDING 和尚未完成的 ACCEPTED 请求属于活动请求。完成、拒绝、主动结束和失效请求不阻止新请求。

### `contact_card` · 定向联系方式卡片

| 字段 | 定义 | 含义 |
| --- | --- | --- |
| `id` | `BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY` | 卡片编号 |
| `request_id` | `BIGINT NOT NULL` | 交换请求 |
| `sender_id` | `BIGINT NOT NULL` | 发送者 |
| `recipient_id` | `BIGINT NOT NULL` | 指定接收者 |
| `kind` | `TINYINT NOT NULL` | 1 微信号 2 手机号 |
| `created_at` | `DATETIME(3) NOT NULL` | 发送时间 |
| `invalidated_at` | `DATETIME(3) NULL` | 失效时间 |
| `invalid_reason` | `TINYINT NULL` | 1 撤回 2 退出 3 取消 4 过期 5 拉黑 6 恢复后失效 |

- `FOREIGN KEY (request_id) REFERENCES contact_request (id) ON DELETE RESTRICT`
- `FOREIGN KEY (sender_id) REFERENCES user_account (id) ON DELETE RESTRICT`
- `FOREIGN KEY (recipient_id) REFERENCES user_account (id) ON DELETE RESTRICT`
- `UNIQUE KEY (request_id,sender_id)`
- `CHECK (sender_id <> recipient_id AND kind IN (1,2))`
- `CHECK ((invalidated_at IS NULL AND invalid_reason IS NULL) OR (invalidated_at IS NOT NULL AND invalid_reason IS NOT NULL AND invalid_reason BETWEEN 1 AND 6))`

### `contact_card_secret` · 可单独排除备份的联系方式密文

| 字段 | 定义 | 含义 |
| --- | --- | --- |
| `card_id` | `BIGINT PRIMARY KEY` | 授权卡片编号 |
| `key_version` | `VARCHAR(64) NOT NULL` | 外部密钥版本 |
| `nonce` | `BINARY(12) NOT NULL` | AES-GCM 随机数 |
| `ciphertext` | `VARBINARY(512) NOT NULL` | 密文及认证标签 |

- `FOREIGN KEY (card_id) REFERENCES contact_card (id) ON DELETE RESTRICT`
- `UNIQUE KEY (key_version,nonce)`

### `chat_message` · 会话消息

| 字段 | 定义 | 含义 |
| --- | --- | --- |
| `id` | `BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY` | 消息编号 |
| `conversation_id` | `BIGINT NOT NULL` | 会话编号 |
| `seq_no` | `BIGINT NOT NULL` | 会话内序号 |
| `sender_id` | `BIGINT NULL` | 用户消息发送者 |
| `kind` | `TINYINT NOT NULL` | 1 文字 2 系统提示 3 卡片引用 |
| `client_message_id` | `VARBINARY(64) NULL` | 客户端消息标识 |
| `request_digest` | `BINARY(32) NULL` | 客户端消息摘要 |
| `body` | `VARCHAR(2000) NULL` | 纯文字内容 |
| `system_code` | `VARCHAR(40) NULL` | 系统提示模板代码 |
| `system_ref_id` | `BIGINT NULL` | 模板关联业务对象 |
| `contact_card_id` | `BIGINT NULL` | 定向卡片引用 |
| `created_at` | `DATETIME(3) NOT NULL` | 持久化时间 |

- `FOREIGN KEY (conversation_id) REFERENCES conversation (id) ON DELETE RESTRICT`
- `FOREIGN KEY (sender_id) REFERENCES user_account (id) ON DELETE RESTRICT`
- `FOREIGN KEY (contact_card_id) REFERENCES contact_card (id) ON DELETE RESTRICT`
- `UNIQUE KEY (conversation_id,seq_no)`
- `UNIQUE KEY (conversation_id,sender_id,client_message_id)`
- `UNIQUE KEY (contact_card_id)`
- `KEY (created_at,id)`
- `CHECK (seq_no > 0)`
- `CHECK ((kind = 1 AND sender_id IS NOT NULL AND client_message_id IS NOT NULL AND request_digest IS NOT NULL AND body IS NOT NULL AND system_code IS NULL AND system_ref_id IS NULL AND contact_card_id IS NULL) OR (kind = 2 AND sender_id IS NULL AND client_message_id IS NULL AND request_digest IS NULL AND body IS NULL AND system_code IS NOT NULL AND contact_card_id IS NULL) OR (kind = 3 AND sender_id IS NOT NULL AND client_message_id IS NULL AND request_digest IS NULL AND body IS NULL AND system_code IS NULL AND system_ref_id IS NULL AND contact_card_id IS NOT NULL))`

### `group_message_hidden` · 发送时群消息屏蔽对象

| 字段 | 定义 | 含义 |
| --- | --- | --- |
| `message_id` | `BIGINT NOT NULL` | 群消息编号 |
| `viewer_id` | `BIGINT NOT NULL` | 被屏蔽用户编号 |

- `PRIMARY KEY (message_id,viewer_id)`
- `FOREIGN KEY (message_id) REFERENCES chat_message (id) ON DELETE CASCADE`
- `FOREIGN KEY (viewer_id) REFERENCES user_account (id) ON DELETE RESTRICT`

### `outbox_event` · 提交后投递事件

| 字段 | 定义 | 含义 |
| --- | --- | --- |
| `id` | `BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY` | 事件编号 |
| `event_type` | `VARCHAR(48) NOT NULL` | 事件代码 |
| `aggregate_id` | `BIGINT NOT NULL` | 业务对象的逻辑编号 |
| `status` | `TINYINT NOT NULL DEFAULT 1` | 1 待投递 2 已认领 3 已完成 4 失败 |
| `attempts` | `TINYINT NOT NULL DEFAULT 0` | 尝试次数 |
| `next_attempt_at` | `DATETIME(3) NOT NULL` | 可重试时间或认领租约到期 |
| `claim_token` | `BINARY(16) NULL` | 认领者凭证 |
| `created_at` | `DATETIME(3) NOT NULL` | 写入时间 |

- `KEY (status,next_attempt_at,id)`
- `CHECK (status IN (1,2,3,4) AND attempts BETWEEN 0 AND 5)`

### `notification` · 站内通知

| 字段 | 定义 | 含义 |
| --- | --- | --- |
| `id` | `BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY` | 通知编号 |
| `recipient_id` | `BIGINT NOT NULL` | 接收用户 |
| `event_id` | `BIGINT NOT NULL` | 来源事件的逻辑编号 |
| `kind` | `VARCHAR(48) NOT NULL` | 通知模板代码，包含联系方式请求和卡片状态事件 |
| `trip_id` | `BIGINT NULL` | 相关行程 |
| `application_id` | `BIGINT NULL` | 相关申请 |
| `report_id` | `BIGINT NULL` | 相关举报 |
| `contact_request_id` | `BIGINT NULL` | 相关联系方式请求 |
| `contact_card_id` | `BIGINT NULL` | 相关联系方式卡片 |
| `read_at` | `DATETIME(3) NULL` | 已读时间 |
| `created_at` | `DATETIME(3) NOT NULL` | 创建时间 |

- `FOREIGN KEY (recipient_id) REFERENCES user_account (id) ON DELETE RESTRICT`
- `FOREIGN KEY (trip_id) REFERENCES trip (id) ON DELETE RESTRICT`
- `FOREIGN KEY (application_id) REFERENCES trip_application (id) ON DELETE RESTRICT`
- `FOREIGN KEY (report_id) REFERENCES report_case (id) ON DELETE RESTRICT`
- `FOREIGN KEY (contact_request_id) REFERENCES contact_request (id) ON DELETE RESTRICT`
- `FOREIGN KEY (contact_card_id) REFERENCES contact_card (id) ON DELETE RESTRICT`
- `UNIQUE KEY (event_id,recipient_id,kind)`
- `KEY (recipient_id,id)`
- `KEY (recipient_id,read_at,id)`

### `mail_task` · 验证及重置邮件任务

| 字段 | 定义 | 含义 |
| --- | --- | --- |
| `id` | `BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY` | 任务编号 |
| `token_id` | `BIGINT NOT NULL` | 关联令牌 |
| `key_version` | `VARCHAR(64) NOT NULL` | 外部密钥版本 |
| `nonce` | `BINARY(12) NOT NULL` | AES-GCM 随机数 |
| `encrypted_token` | `VARBINARY(256) NOT NULL` | 临时加密的邮件令牌 |
| `attempts` | `TINYINT NOT NULL DEFAULT 0` | 尝试次数 |
| `available_at` | `DATETIME(3) NOT NULL` | 可执行时间或认领租约到期 |
| `claim_token` | `BINARY(16) NULL` | 认领者凭证 |

- `FOREIGN KEY (token_id) REFERENCES auth_token (id) ON DELETE RESTRICT`
- `UNIQUE KEY (token_id)`
- `UNIQUE KEY (key_version,nonce)`
- `KEY (available_at,id)`
- `CHECK (attempts BETWEEN 0 AND 5)`

### `request_idempotency` · HTTP 关键操作幂等

| 字段 | 定义 | 含义 |
| --- | --- | --- |
| `user_id` | `BIGINT NOT NULL` | 操作者 |
| `route_key` | `VARBINARY(128) NOT NULL` | HTTP 方法和规范路由代码 |
| `idempotency_key` | `VARBINARY(128) NOT NULL` | 客户端幂等键 |
| `request_digest` | `BINARY(32) NOT NULL` | 含路径参数和请求体的摘要 |
| `http_status` | `SMALLINT NULL` | 已完成时的 HTTP 状态 |
| `result_summary` | `JSON NULL` | 无敏感数据的重放结果 |
| `expires_at` | `DATETIME(3) NOT NULL` | 记录过期时间 |

- `PRIMARY KEY (user_id,route_key,idempotency_key)`
- `FOREIGN KEY (user_id) REFERENCES user_account (id) ON DELETE RESTRICT`
- `KEY (expires_at)`

### `report_case` · 举报或反馈案件

| 字段 | 定义 | 含义 |
| --- | --- | --- |
| `id` | `BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY` | 案件编号 |
| `reporter_id` | `BIGINT NOT NULL` | 举报者 |
| `target_kind` | `TINYINT NOT NULL` | 1 用户 2 行程 3 消息 4 反馈 |
| `target_id` | `BIGINT NULL` | 目标逻辑编号 |
| `reason` | `VARCHAR(1000) NOT NULL` | 举报原因或反馈 |
| `status` | `TINYINT NOT NULL DEFAULT 1` | 1 待处理 2 处理中 3 已关闭 |
| `created_at` | `DATETIME(3) NOT NULL` | 提交时间 |
| `closed_at` | `DATETIME(3) NULL` | 结束时间 |

- `KEY (reporter_id,id)`
- `KEY (status,id)`
- `KEY (created_at,id)`
- `CHECK (status IN (1,2,3))`
- `CHECK ((target_kind IN (1,2,3) AND target_id IS NOT NULL) OR (target_kind = 4 AND target_id IS NULL))`

### `report_evidence` · 案件证据快照

| 字段 | 定义 | 含义 |
| --- | --- | --- |
| `report_id` | `BIGINT NOT NULL` | 案件编号 |
| `position_no` | `TINYINT NOT NULL` | 目标 0，可见上下文相对位置 -2 至 2 |
| `source_id` | `BIGINT NOT NULL` | 原对象逻辑编号 |
| `snapshot` | `JSON NOT NULL` | 最小必要证据，不含联系方式卡片内容 |

- `PRIMARY KEY (report_id,position_no)`
- `FOREIGN KEY (report_id) REFERENCES report_case (id) ON DELETE CASCADE`
- `CHECK (position_no BETWEEN -2 AND 2)`

### `report_access` · 案件访问授权

| 字段 | 定义 | 含义 |
| --- | --- | --- |
| `report_id` | `BIGINT NOT NULL` | 案件编号 |
| `admin_id` | `BIGINT NOT NULL` | 获授权管理员 |
| `granted_by` | `BIGINT NOT NULL` | 授权操作者 |
| `created_at` | `DATETIME(3) NOT NULL` | 授权时间 |

- `PRIMARY KEY (report_id,admin_id)`
- `FOREIGN KEY (report_id) REFERENCES report_case (id) ON DELETE CASCADE`
- `FOREIGN KEY (admin_id) REFERENCES user_account (id) ON DELETE RESTRICT`
- `FOREIGN KEY (granted_by) REFERENCES user_account (id) ON DELETE RESTRICT`
- `KEY (admin_id,report_id)`

### `report_action` · 案件处理记录

| 字段 | 定义 | 含义 |
| --- | --- | --- |
| `id` | `BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY` | 处理记录编号 |
| `report_id` | `BIGINT NOT NULL` | 案件编号 |
| `actor_id` | `BIGINT NOT NULL` | 处理者历史编号 |
| `action_code` | `VARCHAR(48) NOT NULL` | 操作代码 |
| `note` | `VARCHAR(1000) NULL` | 处理说明 |
| `created_at` | `DATETIME(3) NOT NULL` | 处理时间 |

- `FOREIGN KEY (report_id) REFERENCES report_case (id) ON DELETE CASCADE`
- `KEY (report_id,id)`

### `admin_audit` · 管理审计

| 字段 | 定义 | 含义 |
| --- | --- | --- |
| `id` | `BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY` | 审计记录编号 |
| `actor_id` | `BIGINT NOT NULL` | 操作者历史编号 |
| `action_code` | `VARCHAR(48) NOT NULL` | 操作代码 |
| `object_kind` | `VARCHAR(48) NOT NULL` | 管理对象类型代码 |
| `object_id` | `BIGINT NOT NULL` | 对象逻辑编号 |
| `created_at` | `DATETIME(3) NOT NULL` | 操作时间 |

- `KEY (object_kind,object_id,id)`
- `KEY (created_at,id)`

### `app_setting` · 基础运营配置

| 字段 | 定义 | 含义 |
| --- | --- | --- |
| `setting_key` | `VARCHAR(64) PRIMARY KEY` | 配置代码 |
| `setting_value` | `JSON NOT NULL` | 配置值 |
| `updated_at` | `DATETIME(3) NOT NULL` | 配置更新时间 |

## 4. 业务状态和事务

### 4.1 共用规则

关键写操作使用 READ COMMITTED。先按用例读取所需 ID，再依次锁定用户日程锁、行程、用户对、申请或参与、会话、联系方式授权。同类资源按主键升序逐条以主键锁定，禁止持有后序锁再补前序锁。锁后重新查询并校验集合、状态和当前时间，如需补锁则回滚重取。死锁或集合变化最多重试两次，之后返回可重试错误。外键也可能引入内部锁，提交前的所有写入一起回滚。时间条件以获取业务锁后采样的服务端 UTC 为准。

幂等登记在业务锁前认领，用账号、HTTP 方法及规范路由、客户端键做唯一键。首次完成时在同一事务记录 HTTP 状态和脱敏结果。相同键比较包含路径参数及规范化请求体的摘要，内容不同返回 `IDEMPOTENCY_CONFLICT`。重放前重新鉴权，结果只含可重新授权的标识及必要状态。24 小时后仍以原申请 ID、原参与 ID 与业务唯一性约束拒绝旧请求影响新一轮记录。消息发送使用独立的会话级客户端 ID 去重，重放前验权并比较摘要，命中时返回原序号。

### 4.2 行程、申请与名额

| 操作 | 锁和校验 | 同事务变更 |
| --- | --- | --- |
| 发布 | 锁发布者日程，检查本人的有效占用和窗口终点 | 写行程、发布者参与历史及当前指针 |
| 改关键条件 | 锁发布者、已确认参与者和待审相关用户及目标行程，复核版本、时间冲突和有效加入人数为零 | 更新窗口、地点或容量并通知待审者。备注和费用可更新并通知相关用户 |
| 申请 | 锁申请者、发布者和行程，校验双方可见、未暂停、余位、当前申请及拒绝记录 | 写申请和当前指针，写通知及事件 |
| 审核 | 按日程锁保护发布者、申请者，锁定目标和该申请者其他待审行程，重读集合及当前指针 | 拒绝时写拒绝标记。接受时写参与及当前指针，移除待审指针，自动撤回并通知冲突的其他待审申请，建群或入群，写通知及事件 |
| 主动撤回或退出 | 撤回以待审申请 ID 为准。退出锁退出者和行程，只允许本人在终点前退出当次参与 | 撤回移除待审指针。退出结束当次参与，移除当前参与指针，撤销群资格和关联授权，写通知或群提示 |
| 取消 | 锁发布者、待审者、当前参与者和行程，锁后比对清单 | 关闭待审与当前参与，释放占用，立即失效联系方式，保留取消时仍在群内的阅读资格，写通知及事件 |
| 自然过期 | 读取时实时按终点判断。任务按状态和终点索引分批固化，以与取消相同的锁顺序执行 | 写过期状态及终点时间，关闭待审与参与、清除密文，群资格保留；发言延长期以原窗口终点计算 |

- 有效行程要求状态为 1 且 `now < departure_end`。搜索只展示有效、未暂停、有位且双方可见的行程。暂停仍可审核旧申请，满员不清除暂停状态。
- 当前参与指针包含发布者。统计余位只计算加入者，已有车辆取期望人数与乘客座位的较小值，其他方式取期望人数。名额从事务内统计结果推导。主动退出后的申请保留曾接受状态，当前资格和退出原因由参与表提供。
- 申请历史记录待审与结果，当前待审指针按行程和用户唯一。拒绝标记禁止重申。主动撤回、主动退出和冲突解除后可以按规则重新申请，解除拉黑后重新提交。接受、撤回、重入均操作本次 ID。
- 冲突检查使用闭区间交集。精确出发的起止相等，最晚到达不参与比较。跨日窗口整体参与冲突。大厅的日期条件使用窗口起点的北京时间日期，出发时段再与实际窗口比较。

以下查询均为 Mapper 的参数化示例，以冒号开头的名称代表运行时绑定参数。事务内须先按上表取得全部适用的锁。

```sql
-- 通过用户日程锁串行化同一个人的有效时间安排
SELECT user_id FROM user_schedule_lock WHERE user_id = :userId FOR UPDATE;
-- 按已发现的行程 ID 逐条锁定，含其他待审行程
SELECT id, status, paused, departure_end
FROM trip WHERE id = :tripId FOR UPDATE;

SELECT t.id
FROM current_participation cp
JOIN trip t ON t.id = cp.trip_id
WHERE cp.user_id = :userId
  AND (:exceptTripId IS NULL OR t.id <> :exceptTripId)
  AND t.status = 1 AND t.departure_end > :now
  AND t.departure_start <= :candidateEnd
  AND t.departure_end >= :candidateStart
LIMIT 1;

SELECT COUNT(*) AS confirmed
FROM current_participation cp
JOIN trip_participation p ON p.id = cp.participation_id
WHERE cp.trip_id = :tripId AND p.kind = 2;
```

### 4.3 消息、拉黑及群聊

- 私信按规范化用户对建一个会话。未互关时首次咨询须验证发起者能访问对应行程，目标为行程发布者。发送持用户对锁，复核互关、拉黑和发送方额度。非互关文字成功落库时对发送方累计值加 1，达到 5 后停止，互关或交换请求不扣额度。
- 群在发布者加两名有效成员时建立。会话行锁持有期间为用户消息和系统提示分配递增序号。新资格的 `first_visible_seq = last_seq + 1`，随后写入群提示。个人退出只撤本次资格，重入新建资格及读位。取消时仍在群内的资格保留，只读。自然过期后，保留资格达到三人且当前时间早于窗口终点加 24 小时时才允许发送。资格人数从群表未撤销记录计算，清理参与指针不影响延长期。
- 拉黑关闭两方向关注和双方互为发布者及申请者的待审，失效所有双方交换请求和卡片。原关注关系与旧授权在解除后均保持终止。仍确认同行者通过「我的行程」保留必要安排、系统提示和退出入口。
- 拉黑或解除同时锁定双方当前共同群涉及的行程，包含仍可发言的自然过期群。按统一顺序复查集合。群发信持行程锁及会话锁，从未撤销资格中枚举收件用户，在同一事务为发送时存在任一方向拉黑的用户记录屏蔽。任一方向当前仍拉黑时也隐藏双方群文字，全部解除后仍排除已有屏蔽记录的文字。系统提示不执行该过滤。过期任务与重入操作使用同一行程锁。
- 历史、预览、未读、实时通知和举报使用同一个可见性条件。私信读位按用户保存，群读位按参与保存。已读推进使用校验后的序号与旧序号的最大值，以该会话对本人可见的消息作为提交目标。未读排除本人发送和屏蔽消息。
- 解除拉黑时把当前可见但恢复于拉黑之前的消息排除于新增实时提醒。历史按有效资格和当前屏蔽规则查询。提交后只投递有权限的会话变化提示，客户端通过已认证查询取得正文。

群历史核心查询如下。查询前需校验账户可用、为指定群成员、具有阅读资格。

```sql
SELECT m.id, m.seq_no, m.kind, m.sender_id, m.body, m.system_code
FROM group_membership gm
JOIN chat_message m ON m.conversation_id = gm.conversation_id
WHERE gm.participation_id = :participationId
  AND gm.user_id = :viewerId AND gm.revoked_at IS NULL
  AND m.seq_no >= gm.first_visible_seq AND m.seq_no < :beforeSeq
  AND (m.kind = 2 OR (
    m.kind = 1
    AND NOT EXISTS (SELECT 1 FROM group_message_hidden h
                    WHERE h.message_id = m.id AND h.viewer_id = :viewerId)
    AND NOT EXISTS (SELECT 1 FROM user_block b
                    WHERE b.actor_id = :viewerId AND b.target_id = m.sender_id)
    AND NOT EXISTS (SELECT 1 FROM user_block b
                    WHERE b.actor_id = m.sender_id AND b.target_id = :viewerId)
  ))
ORDER BY m.seq_no DESC
LIMIT :pageSize;
```

### 4.4 联系方式、通知与举报

- 请求、同意、拒绝、分享决定、结束、发送、撤回均先锁行程，再锁用户对及相应下游记录。同一行程与用户对同时最多一项待处理或尚未完成的已同意请求，由行程及用户对锁保护。请求双方必须匹配用户对并具备当次有效参与。双方各自独立决定分享一张卡片或不分享；双方均作出决定后请求完成。任一方可提前结束未完成请求，结束后禁止新增卡片，但不影响已发送卡片的独立有效期。完成、拒绝、结束或失效后可重新发起新请求。
- 明文在应用加密，卡片密文采用 AES-GCM，附加认证数据绑定卡片、发送方、接收方和类型。不同用途使用不同密钥。读取必须同时验证指定接收方、卡片未失效、已同意请求、双方当前仍是请求中的参与 ID、行程有效、任一方向均无拉黑且密文存在。正文、日志、通知、幂等应答只保存必要标识。主动失效同事务删除密文，读时校验覆盖自然过期清理延迟。
- 业务变更与站内通知、投递事件同时提交。事件轮询按状态和触发时间认领，写入租约及随机认领凭证，提交后执行投递，再用凭证更新结果。失败退避，最多五次。重试可能重复发出变化提示，客户端按资源游标补拉，通知按事件、收件人和类型去重。邮件任务同样认领，发送完毕或令牌失效后删除加密明文。
- 举报至少校验目标存在且举报者有权访问。保存目标及其前后各两条当时可见的消息，只有最小必要文字和上下文元数据。排除卡片内容与密文。管理员同时具备举报权限和案件授权才能访问证据，查询证据与处理动作分别写入审计。

## 5. 查询、清理和恢复

| 查询路径 | 索引或扫描策略 |
| --- | --- |
| 大厅 | 按状态、暂停、北京时间日期及出发起点缩小候选，使用规范化地点文本作精确、前缀及包含匹配，按匹配度、出发时刻、ID 游标。文本包含匹配在日期候选内完成 |
| 个人行程及申请 | 发布按发布者与行程 ID，申请或参与历史按用户和记录 ID，发布者审核按行程、申请状态、申请 ID。本人草稿按作者、更新时间和 ID |
| 冲突、名额 | 当前参与索引按用户找行程，按行程衍生有效加入人数。当前待审索引按用户定位其他待审行程 |
| 消息及群资格 | 会话与序号唯一索引上下翻页，群资格由用户或会话索引定位，屏蔽按消息和用户查 |
| 通知、任务和清理 | 通知按收件人和 ID，未读按收件人、已读时间和 ID。事件按状态和下次执行时间。消息、举报和审计按创建时间分批清理 |
| 联系方式 | 请求按行程及用户对定位，过期时从行程终点索引扫描并清理该行程的请求和密文 |

用接近试点的数据对高频查询运行 `EXPLAIN ANALYZE`，核查索引选择、扫描量、回表、排序和总时间。大厅排序的最终得分和作为平局键的出发起点、行程 ID 一起进入分页游标。游标与筛选条件绑定，排序及可见过滤在分页前执行。

| 数据 | 保存与清理 |
| --- | --- |
| 验证及重置 | 密码保存 BCrypt 摘要。邮箱验证令牌 24 小时，密码重置令牌 30 分钟，令牌表仅保存 SHA-256 摘要，待发邮件任务临时保存加密令牌 |
| 登录会话、幂等 | 会话到期按索引清理，退出、重置及停用时作废。幂等记录保留 24 小时 |
| 普通消息及群屏蔽 | 保留 180 天，按创建时间批量清理，屏蔽记录随消息删除。案件快照独立保存 |
| 联系方式密文 | 主动失效同事务清除，过期立即拒绝读取，每分钟兜底清理。卡片元数据保留失效原因。发起恢复后将缺失密文的旧卡片标记失效 |
| 举报及管理审计 | 保留两年。案件附属证据和处理记录随案件清理，管理审计独立清理。上线前复核留存 |
| 备份 | 每日数据库与头像异地加密备份，保留 14 份，导出排除 `contact_card_secret`，同时排除待发邮件令牌密文 |

空库迁移失败时在隔离环境重建并从头验证。部署升级采用先增后迁再清理，部署前备份并记录迁移版本。恢复时先停外发和实时投递，作废会话、一次性令牌和旧外发任务，复核恢复窗口内关系、群授权和过期状态，再开放访问。通过恢复演练验证 RPO ≤ 24 小时、RTO ≤ 4 小时。

## 6. 验收追踪

V1 已在隔离的 MySQL 8.0.42 空库执行，核对 39 张表、约束及基础数据，并通过重复待审、复合外键归属、重复建群、字段检查及消息清理后举报证据留存测试。V2 增加 `trip_draft`。目标版本 MySQL 8.4 上执行 V1 与 V2 的空库复验、V1 升级路径复验和应用层并发集成测试待执行。

在真实 MySQL 8.4 专用空库执行脚本并对照 `information_schema` 核对字段、约束和种子记录。双连接集成测试在每次运行后同时断言当前指针、历史、名额、通知和事件，确保回滚和重试保持一致。用户流程及页面权限由后续应用集成测试覆盖。

| 验收编号 | 数据结构与应断言的结果 |
| --- | --- |
| A01 | 账号、验证和资料。邮箱验证且昵称已设置后可浏览，学校和学院可空且仅作未核验展示 |
| A02 | 令牌和会话。重置后旧会话失效，退出后受保护页面不可读 |
| A03 | 资料。可不公开性别，邮箱和联系方式不进入公开投影 |
| A04 | 地点、行程和当前参与。常用与自定义可查，暂停、满员、取消、过期和拉黑不进入大厅 |
| A05 | 出发窗口、到达期限。缺窗口拒绝，搜索和到期均使用出发窗口 |
| A06 | 账号、行程、消息和申请。移动端完成主流程，桌面重读同一持久化结果 |
| A07 | `trip_draft`。未完成内容持久化且仅本人可读，转发布事务不重复建行程，不参与日程冲突 |
| A08 | 行程查询。空结果状态保留筛选参数并可清除或放宽，不泄露隐藏行程 |
| B01 | 申请指针、参与和上限。座位正确、重复申请唯一、待审不占位 |
| B02 | 申请结果、拒绝标记和通知。撤回或拒绝后不可接受 |
| B03 | 行程加锁。最后一位只获批一次，重复接受无重复成员或通知 |
| B04 | 暂停状态和余位。暂停时可审核，退出后仍暂停，无自动递补 |
| B05 | 日程锁和冲突撤回。并发只生效一条，非冲突申请保留 |
| B06 | 时间窗口。本人发布与同行共同占用时间，测试相接、单点、不重叠 |
| B07 | 当前参与、版本和通知。有成员时拒绝更改关键条件，允许改费用 |
| B08 | 取消与接受并发。两种提交顺序最终均无有效占用或待审 |
| B09 | 自然过期。到点后即使任务延迟也无法申请、审核或继续授权 |
| B10 | `trip_application` 和 `trip`。本人可查全状态，资源失权时仅返回必要摘要 |
| C01 | 用户对、咨询来源和读位。陌生咨询从行程发起，离线消息可补拉 |
| C02 | `user_pair.low_dm_used`、`high_dm_used`。跨行程共享，双方分别最多五条，最后一条并发只扣一次 |
| C03 | 关注和额度。互关时免扣，解除互关仍沿用旧余额 |
| C04 | 交换请求。同行后额度不会增长，耗尽仍可发起交换 |
| C05 | 请求、卡片、密文。仅主动发送方向的指定接收者可见 |
| C06 | 失效规则。五种失效事件均禁止从历史引用及直接接口读取 |
| C07 | 拉黑、同行和通知。禁止社交，保留必要安排和退出权 |
| C08 | 用户角色和业务归属。越权操作无数据或审计以外的业务写入 |
| C09 | 举报、独立证据及审计。限制管理员查看范围并记录访问 |
| C10 | `report_case`。举报人仅能查询本人案件状态和公开处理结果 |
| D01 | 行程唯一会话。并发跨过三人阈值时只建一个群 |
| D02 | 群资格和私信额度。行程详情和消息列表进入同一会话，群聊不扣额度 |
| D03 | 起始序号、读位。申请时不可读，加入后能读取新消息及正确未读 |
| D04 | 参与、群资格。退出立即失权，补员恢复原群，重入从新边界阅读 |
| D05 | 取消。停止发言，保留取消时在群者的合规阅读范围 |
| D06 | 自然过期。截止前一毫秒可发，到截止即只读，未满三人继续禁言 |
| D07 | 群消息屏蔽。双方交错拉黑及解除，期间消息始终隐藏，第三方与系统提示不受影响 |
| D08 | 群消息举报。只能举报当时可见消息，证据有限且可追溯 |

另覆盖改时与接受并发、旧参与 ID 在重入后重放、重复消息、事件租约被抢占、历史消息删除后证据仍可读，以及从空库恢复后旧卡片密文不可取得。


## #14–#17 已确认持久化补充

依据 [已确认需求](WAYGO_Issue7_剩余Ticket需求确认.md)。#14 已新增 `V7__report_public_details_and_trip_facts.sql`，实现 report_case 的 public_result/updated_at、trip_report_fact 及可靠覆盖起点配置；#15 新增 `V8__report_case_management.sql`，实现 report_access 单人约束、report_action 内部/公开字段分离及 admin_audit 理由/最小摘要。另已编写 #16 的 `V9__account_moderation_guard.sql`，新增账号管理互斥锁行并扩展卡片失效原因至账号停用。上述迁移本轮均未在数据库执行。其他下表项目仍为后续迁移设计。已部署迁移校验和保持不变，通过新增版本实现。

| 对象 | 迁移设计 |
| --- | --- |
| report_case | 增 public_result VARCHAR(1000) NULL、updated_at DATETIME(3) NOT NULL；历史 updated_at 从 created_at 回填。公开结果仅结案填写，和内部备注分离 |
| report_access | 增 report_id 单列唯一约束以保证每案一个当前处理人；保留原复合主键和归属外键。上线前核对历史多授权记录并明确处理人，不能任意丢弃历史授权后宣称已完成迁移 |
| report_action | 旧 note 迁移为 internal_note VARCHAR(1000) NULL，增 public_result VARCHAR(1000) NULL、assignee_id BIGINT NULL。历史 note 仅视为内部备注，不推断为公开结果；记录 ASSIGN/REASSIGN/READ_EVIDENCE/START/CLOSE，按 created_at/id 排序 |
| admin_audit | 增 reason VARCHAR(1000) NULL 及 change_summary JSON NULL，按动作类型校验实际状态变更的有效理由，摘要仅必要字段，不记录联系方式、消息原文或完整请求体 |
| trip_report_fact | 新增 trip_id BIGINT 主键及行程外键、first_reported_at DATETIME(3) NOT NULL，只保存曾有直接行程举报的事实，不引用 report_case 或 reporter。首次 TRIP 举报与案件/证据同事务插入，后续重复举报不覆盖首次时间 |
| app_setting | 保存直接行程举报事实的可靠历史覆盖起点，历史回填仅基于仍存在的 TRIP 举报，不能凭空补齐已清理历史 |
| contact_card | invalid_reason 增账号停用原因代码 7，约束相应扩展。停用使该用户所有卡片失效，删除密文，恢复不复活；请求失效状态沿用 INVALIDATED |

举报目标和证据按已确认白名单保存，MESSAGE 只收集当前可见 TEXT 及前后各最多两条可见 TEXT，SYSTEM/CARD 不入证据。案件、证据、幂等记录及首次行程举报事实同事务；后续消息清理不改案件快照。

分派、改派及状态变更以案件锁串行化，改派原子替换当前授权。证据访问先写审计再返回，失败不泄露证据。START/CLOSE 的状态、公开结果、内部备注、审计、REPORT_UPDATED 通知和幂等结果同事务提交。仅状态实际改变产生通知。

账号停用/恢复与授权校验、会话撤销、卡片清理、审计及幂等保持一致。并发停用须保护最后一个正常 USER_MANAGE 账号的检查，既有同行不自动关闭，待审申请记录保留但按账号状态禁止接受。会话与连接撤销沿用身份模块提交后失效机制，后续受保护请求仍逐次校验账号正常。

地点 search_name 沿用首尾去空白、连续空白合并和小写规则，启停项共用唯一约束。新增/变更地点与审计同事务，行程快照不随地点改名更新。管理员取消沿用普通取消生命周期，并与原因审计、通知及幂等一致提交。

统计按发布时间 UTC 范围选定同一批行程并使用一致读视图。曾申请从 trip_application 历史判断，曾确认和重复用户从非发布者 trip_participation 历史判断，首次确认取最早获批加入时刻；不依赖 current_application/current_participation 指针。行程举报率使用 trip_report_fact，案件两年清理不删除该事实。日期和八指标公式详见接口已确认补充。


### #17 地点唯一性与统计查询落实

V10 Java 迁移 `PlaceNormalizationMigration` 将 place.search_name 扩为 VARCHAR(360)、utf8mb4_0900_bin，容纳 120 码点显示名小写后可能扩展的检索串，并保留所有启停行唯一约束。对已有显示名合并空白并回填小写检索名；若旧数据规范化后碰撞，迁移失败，需显式处理，禁止静默合并或改写行程快照。V10 尚未执行数据库验证。

新选择的发布流程对启用 place 行持有共享锁，地点停用/改名持有排他锁，使选择快照和启用校验与管理更新串行；地点变更不更新 trip 的 origin_text/destination_text。原 placeId 未变更时保留原快照及外键。草稿仅校验字段格式，发布重新校验启用状态。

统计在只读 REPEATABLE_READ 事务内按 trip.created_at 的 UTC 半开区间读取一致视图；申请查询 trip_application 全历史，曾确认/首次确认查询 kind=2 的 trip_participation 全历史，重复用户按不同 trip_id 去重，直接举报查询 V7 trip_report_fact。取消不计自然过期，任务尚未处理但 departure_end 已到的有效行程计自然过期。响应无个人级明细，事实历史覆盖起点来自 app_setting。

#16 并发补充：稳定账号管理锁也用于新授权和受理申请；账号状态查询为当前锁定读，避免外层事务旧快照绕过停用。黑名单维护使用独立的关系锁入口，停用不妨碍解除本人拉黑，且不会恢复社交授权。实时连接在建立时即登记，即使尚未初始化也会被停用关闭；业务提示只投递给已初始化连接。


V10 以 Spring Boot 注册的 JavaMigration Bean 执行，独立部署迁移时也须注册该 Java 迁移，不能只扫描 SQL 目录。旧名称采用冻结的 Java Unicode 空白及 Locale.ROOT 规则，与写入一致（例如 İ 小写会扩展为 i + 组合点，不能用数据库 LOWER 代替）。先在内存预检空值/长度/碰撞，再通过临时 search_name_v10 列分阶段回填并原子替换唯一索引，避免旧键暂态冲突。MySQL DDL 非事务；若 DDL/连接中断需根据 Flyway 失败状态与临时列进行人工修复后再运行，不宣称失败能自动回滚整个迁移。迁移尚未执行，MigrationIT 已补空库/升级版本、长度及 Unicode 回填断言，PlaceNormalizationMigrationTest 已补映射/碰撞前不写入断言，均待验。


### 头像 OSS 存储补充

user_profile.avatar_key 继续保存随机 PNG 文件键（VARCHAR(255)），不保存 URL、Bucket 或凭据，无需数据库迁移。存储适配层使用配置的 OSS 前缀拼接对象键，旧头像沿用文件名迁移。迁移与恢复只读数据库引用，更新头像仍经身份模块原 Mapper 完成。详见 [OSS 存储迁移与恢复](WAYGO_OSS存储迁移与恢复.md)。

### Issue #18 数据库兼容说明

本轮无表结构、索引或迁移变更。高德编号、坐标和地址不持久化。授权开关开启后的名称回填沿用用户文字字段，其许可不由数据库字段或用户点选推定。需要跨页面恢复地图时再按明确许可单独设计。
