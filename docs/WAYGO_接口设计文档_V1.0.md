# WAYGO（维途）V1.0 接口设计文档

**状态：研发设计基线，待实现联调。** 读者为前端、后端和测试。目录中的「基线」对应架构第 08 节已命名的操作，「补充」是为完成 V1 页面或业务流程新增的接口设计。字段名、示例、上传限制及补充路由均作为本版联调约定。

依据：[确认版 PRD](./WAYGO_产品需求文档_PRD_V1.0_确认版.md) · [系统架构 §08–09](./WAYGO_系统架构设计文档_V1.0.md) · [数据库设计](./WAYGO_数据库设计文档_V1.0.md) · [UI 与前端规范](./WAYGO_UI与前端规范_V1.0.md)。

## 1. 调用约定

- REST 同源前缀为 `/api/v1`，下文示例省略此前缀。默认请求与响应媒体类型为 `application/json`，204 无响应体。路径中所有 ID 和 JSON 资源 ID 均为十进制正整数字符串；消息序号和版本号也以十进制字符串传输，读位初值为 `"0"`。人数和额度为 JSON 整数。
- **访客**可调用账号入口。**会话**要求账号正常且已登录，可补全资料。**用户**还须昵称已设置。**本人、发布者、成员**均在端点规定的资格上进一步校验。邮箱验证状态保留展示，不作为用户准入条件。**运营**须账号正常并具备指定权限。权限、资源可见性以及过期判断均按服务端处理时的状态执行。
- 浏览器先获取 CSRF 令牌，同源写请求（包括登录、注册、退出）发送 `X-CSRF-Token`，自动携带服务端 Cookie。访客令牌通过匿名 Cookie 校验。登录成功后，客户端丢弃缓存的令牌，后续令牌绑定当前服务端会话，并随该会话失效。只有写请求返回 `CSRF_INVALID` 时，客户端才重新取令牌并重试一次原请求。会话 Cookie 使用 HttpOnly、Secure、SameSite=Lax。退出、重置密码和停用使相关会话与连接失效。受保护响应、令牌及卡片返回 `Cache-Control: no-store`。
- 标为 **K** 的请求必须携带 `Idempotency-Key`（1–128 字节 ASCII）。同一账号、方法、规范路由和键在 24 小时内，路径参数与正文相同可在重新鉴权后重放原状态码和脱敏结果；内容不同返回 409 IDEMPOTENCY_CONFLICT。编辑行程/草稿须提交读取到的 version，过期返回 409 STATE_CHANGED，刷新后由用户重新应用变更。示例省略 Cookie、令牌和幂等头。
- 列表通用查询为可选 `limit`（1–100，默认 20）和不透明 `cursor`，响应为 `{items,nextCursor}`，末页 nextCursor 为 null。游标绑定账号、排序与筛选；改变条件从首页开始。先验权过滤再分页。写入和返回的时刻采用带时区 ISO 8601，响应统一 UTC；日期为 YYYY-MM-DD，按 Asia/Shanghai 解释。
- 下文「入参」列出允许提交的字段，注明可选的字段均可省略，其他字段必填。PATCH 省略表示保留，可空字段显式 null 表示清除。示例用虚构账号与令牌占位。每个操作均返回响应头 `X-Request-Id`，错误示例见下。错误附录与逐端点的业务错误共同适用。

```json
{"code":"VALIDATION_FAILED","message":"最晚到达模式必须填写出发窗口","requestId":"req-104","fieldErrors":[{"field":"departureEnd","message":"请填写最晚出发时间"}]}
```

| HTTP | code 与处理 |
| --- | --- |
| 400 | VALIDATION_FAILED（字段、无效游标或缺少必需请求头），TOKEN_INVALID（令牌无效、过期或已用） |
| 401 | AUTH_REQUIRED（缺少有效会话，清理客户端登录状态并引导重新登录），INVALID_CREDENTIALS（凭据无效，检查登录输入） |
| 403 | FORBIDDEN（功能权限不足、未完成业务准入），CSRF_INVALID（重新取令牌） |
| 404 | NOT_FOUND；资源不存在、应隐藏或无权获知其存在时使用同一响应 |
| 409 | STATE_CHANGED（含版本或资格变化）、TRIP_FULL、TIME_CONFLICT、TRIP_EXPIRED、IDEMPOTENCY_CONFLICT、DM_LIMIT_REACHED、GROUP_READ_ONLY；刷新当前资源或按具体原因提示 |
| 413 / 415 | FILE_TOO_LARGE / UNSUPPORTED_MEDIA_TYPE；缩小文件或更换图像格式 |
| 429 / 503 | RATE_LIMITED / RETRY_LATER；按 Retry-After 秒数退避，关键操作沿用原键 |
| 500 | INTERNAL_ERROR；服务端未预期异常，客户端只展示通用提示并携带 requestId 联系排查，不根据该码重试写操作 |

## 2. 共享字段

| 对象 | 字段与约束 |
| --- | --- |
| Profile | userId、nickname（1–50 字）、school、college（各最多 120 字，可空，均为自行填写未核验）、gender（MALE/FEMALE/NON_BINARY/OTHER 或 null 表示未公开）、avatarUrl（可空，受权限保护）。公开资料不含登录邮箱。 |
| TripInput | origin、destination 各选一种形式：`{"placeId":"9"}` 或 `{"text":"校南门"}`（1–120 字）。timeMode 为 EXACT/WINDOW/ARRIVE_BY；departureStart、departureEnd 必填，精确模式相等，范围严格递增；仅 ARRIVE_BY 必须另给 arrivalDeadline ≥ departureEnd。日期从窗口起点推导。travelMode 为 TAXI/HAS_CAR/EITHER；desiredCompanions 为正整数，仅 HAS_CAR 要求正整数 passengerSeats；notes、costNotes 可空，上限 1000、500 字。 |
| Trip 输出 | 起终点含 placeId（可空）及发布时的 text；行程摘要含 tripId、发布者公开摘要、出发窗口、方式、余位。详情增补输入字段、version、status（ACTIVE/CANCELLED/EXPIRED）、paused、capacity、confirmedCount、updatedAt 及本人可访问的 groupConversationId。capacity 在已有车时取人数与座位数较小值；confirmedCount 只计当前加入者。 |
| Application / Participation | applicationId 与 participationId 分属申请和当次同行。申请状态 PENDING/ACCEPTED/REJECTED/WITHDRAWN/TERMINATED，closeReason 可为 USER_WITHDRAWAL/TIME_CONFLICT/BLOCKED/CANCELLED/EXPIRED 或 null。参与结束原因 LEFT/CANCELLED/EXPIRED。退出后保留曾被接受的申请，重入分配新 participationId。 |
| Contact / Report | 交换状态 PENDING/ACCEPTED/REJECTED/COMPLETED/CLOSED/INVALIDATED；参与方决定 UNDECIDED/SHARED/SKIPPED。卡片类型 WECHAT/PHONE。举报目标 USER/TRIP/MESSAGE/FEEDBACK；案件状态 PENDING/PROCESSING/CLOSED。举报人仅接收案件编号、目标类别、公开状态、时间及可公开结果。 |

## 3. 账号、资料与关系

### `GET /auth/csrf`

补充 · 访客或会话。无参数。

请求示例：`GET /auth/csrf`，无请求体。

响应示例：`200`

```json
{"token":"example-csrf","userId":"11"}
```

无有效会话时，token 与匿名 Cookie 配对，userId 为 null。登录后旧令牌失效，接口可重复返回当前会话的令牌，直到会话失效或被替换。令牌所属账号与前端已加载的登录账号不一致时，客户端结束本地登录状态并要求重新登录。

### `POST /auth/register`

基线 · 访客。email 为有效邮箱（最多 254 字符），password 为密码，本版约定 8–72 UTF-8 字节。

请求示例：`POST /auth/register`

```json
{"email":"lin@example.org","password":"ExampleOnly123"}
```

响应示例：`202`

```json
{"accepted":true}
```

注册正常受理后创建账号，不发送邮件；已注册邮箱使用同一受理响应。注册完成后需手动登录。格式错误 400，频繁请求 429。

### `POST /auth/verify`

基线 · 访客。token 为邮件中的一次性字符串。

请求示例：`POST /auth/verify`

```json
{"token":"example-verification-token"}
```

响应示例：`204`，无响应体。

成功后账号标为已验证。令牌有效 24 小时，过期或再次使用返回 TOKEN_INVALID。

### `POST /auth/login`

基线 · 访客或会话。email、password 均为字符串。

请求示例：`POST /auth/login`

```json
{"email":"lin@example.org","password":"ExampleOnly123"}
```

响应示例：`200`

```json
{"userId":"11","profileComplete":true}
```

凭据验证成功后建立服务端会话，替换请求携带的已有会话，并在事务提交后发送会话 Cookie。客户端使用 userId 标识当前账号，使用 profileComplete 决定是否进入资料补全页。本人资料通过 `GET /me` 读取。凭据错误或停用统一返回 INVALID_CREDENTIALS。邮箱未验证账号可登录，未填昵称的账号后续需补全资料。

### `POST /auth/logout`

基线 · 会话。无参数。

请求示例：`POST /auth/logout`，无请求体。

响应示例：`204`，无响应体。

注销当前会话并关闭关联连接，客户端清理用户缓存。失效会话返回 AUTH_REQUIRED。

### `POST /auth/password/reset-request`

基线 · 访客。email 为有效邮箱。

请求示例：`POST /auth/password/reset-request`

```json
{"email":"lin@example.org"}
```

响应示例：`202`

```json
{"accepted":true}
```

无论邮箱是否注册均返回相同受理结果；频繁发送返回 RATE_LIMITED。

### `POST /auth/password/reset`

基线 · 访客。token 为重置令牌，newPassword 遵循注册密码长度。

请求示例：`POST /auth/password/reset`

```json
{"token":"example-reset-token","newPassword":"NewExample123"}
```

响应示例：`204`，无响应体。

重置令牌 30 分钟有效且一次使用，成功后清除该账号的已有会话。失败 TOKEN_INVALID。

### `GET /me`

基线 · 会话。无参数。

请求示例：`GET /me`，无请求体。

响应示例：`200`

```json
{"userId":"11","nickname":"小林","school":null,"college":null,"gender":null,"avatarUrl":null,"email":"lin@example.org","emailVerified":true,"profileComplete":true,"roles":[],"permissions":[]}
```

仅本人可见邮箱及权限码。首次登录 nickname 可为 null，profileComplete 为 false。

### `PATCH /me/profile`

基线 · 会话本人。提交 Profile 中一个或多个可编辑字段 nickname、school、college、gender，长度和枚举见共享字段。

请求示例：`PATCH /me/profile`

```json
{"nickname":"小林"}
```

响应示例：`200`

```json
{"userId":"11","nickname":"小林","school":null,"college":null,"gender":null,"avatarUrl":null}
```

成功返回本人资料。昵称不可清空，字段非法返回 VALIDATION_FAILED。

### `GET /users/{userId}/profile`

补充 · 用户。路径 userId 指定资料所有者。

请求示例：`GET /users/11/profile`，无请求体。

响应示例：`200`

```json
{"userId":"11","nickname":"小林","school":null,"college":null,"gender":null,"avatarUrl":null}
```

双方任一方向拉黑时返回 NOT_FOUND。

### `PUT /me/avatar`

补充 · 会话本人。multipart/form-data，必填 file；本版约定 JPEG/PNG，最大 2 MiB。

请求示例：`PUT /me/avatar`，multipart/form-data 文件字段 `file=@avatar.png`。

响应示例：`200`

```json
{"avatarUrl":"/api/v1/users/11/avatar"}
```

请求体示例为 multipart 文件字段 file=@avatar.png（image/png）。服务端解码重编码。超限 413，类型不支持 415，文件损坏 400。生产文件保存至私有 OSS（本地开发为磁盘），数据库仅保存文件键；接口不返回 OSS 地址。存储故障返回 503 / STORAGE_UNAVAILABLE，数据库保存失败返回 503 / AVATAR_SAVE_UNAVAILABLE；维护时 WAYGO_AVATAR_UPLOAD_ENABLED=false，返回 503 / AVATAR_UPLOAD_PAUSED，不影响读取。

### `GET /users/{userId}/avatar`

补充 · 本人会话或有权查看资料的用户。路径 userId。

请求示例：`GET /users/11/avatar`，无请求体。

响应示例：`200`，Content-Type: image/png，正文为重新编码的 PNG 图像字节。

未设置、对象缺失或不可见返回 404 / NOT_FOUND。先检查会话和双向拉黑再读文件，返回 Cache-Control: no-store；OSS 超时、权限或服务故障返回 503 / STORAGE_UNAVAILABLE，不误报为对象缺失。

### `PUT /me/follows/{userId}`

基线 · 用户本人。路径 userId 为对方账号，无业务请求体。

请求示例：`PUT /me/follows/12`，无请求体。

响应示例：`204`，无响应体。

建立关注，重复设置相同目标状态可安全重试。不能操作自己（400）。拉黑时无法新增关注（404）。

### `DELETE /me/follows/{userId}`

基线 · 用户本人。路径 userId 为对方账号，无业务请求体。

请求示例：`DELETE /me/follows/12`，无请求体。

响应示例：`204`，无响应体。

解除关注，重复设置相同目标状态可安全重试。不能操作自己（400）。拉黑时无法新增关注（404）。

### `PUT /me/blocks/{userId}`

基线 · 用户本人。路径 userId 为对方账号，无业务请求体。

请求示例：`PUT /me/blocks/12`，无请求体。

响应示例：`204`，无响应体。

建立拉黑，重复设置相同目标状态可安全重试。不能操作自己（400）。拉黑终止双方关注、双方互为申请人与发布者的待审申请及卡片，保留已确认同行的必要安排。解除后旧关注与授权持续失效。

### `DELETE /me/blocks/{userId}`

基线 · 用户本人。路径 userId 为对方账号，无业务请求体。

请求示例：`DELETE /me/blocks/12`，无请求体。

响应示例：`204`，无响应体。

解除拉黑，重复设置相同目标状态可安全重试。不能操作自己（400）。拉黑终止双方关注、双方互为申请人与发布者的待审申请及卡片，保留已确认同行的必要安排。解除后旧关注与授权持续失效。

## 4. 地点、草稿与行程

### `GET /places`

补充 · 用户。可选 q（名称关键词）、通用分页。

请求示例：`GET /places?q=高铁`，无请求体。

响应示例：`200`

```json
{"items":[{"placeId":"9","name":"高铁站"}],"nextCursor":null}
```

仅列出启用地点；无匹配返回空页，发布表单可改用自定义文本。

### `POST /trip-drafts`

基线 · 用户。fields 为部分 TripInput，可为空对象。

请求示例：`POST /trip-drafts`

```json
{"fields":{"origin":{"text":"校南门"}}}
```

响应示例：`201`

```json
{"draftId":"41","version":"1","fields":{"origin":{"text":"校南门"}}}
```

保存不完整值，已提供的字段须满足类型和长度；不占用时间、名额，不向其他人展示。

### `GET /trip-drafts`

基线 · 用户本人。通用分页。

请求示例：`GET /trip-drafts?limit=20`，无请求体。

响应示例：`200`

```json
{"items":[{"draftId":"41","version":"1","fields":{"origin":{"text":"校南门"}}}],"nextCursor":null}
```

最近修改优先，按 draftId 打破并列。

### `GET /trip-drafts/{id}`

基线 · 草稿作者。路径为 draftId。

请求示例：`GET /trip-drafts/41`，无请求体。

响应示例：`200`

```json
{"draftId":"41","version":"1","fields":{"origin":{"text":"校南门"}}}
```

其他用户或已发布的草稿返回 NOT_FOUND。

### `PATCH /trip-drafts/{id}`

基线 · 草稿作者。version、fields（部分编辑字段）；fields 按顶层字段合并，null 清空该草稿值。

请求示例：`PATCH /trip-drafts/41`

```json
{"version":"1","fields":{"desiredCompanions":2}}
```

响应示例：`200`

```json
{"draftId":"41","version":"2","fields":{"origin":{"text":"校南门"},"desiredCompanions":2}}
```

版本不符返回 STATE_CHANGED；允许跨设备刷新后继续填写。

### `DELETE /trip-drafts/{id}`

基线 · 草稿作者。路径为 draftId。

请求示例：`DELETE /trip-drafts/41`，无请求体。

响应示例：`204`，无响应体。

已删除、已发布或非本人返回 NOT_FOUND。

### `POST /trip-drafts/{id}/publish`

基线 · 草稿作者 · K。version 为最后保存的草稿版本；以该版本已保存的字段发布。

请求示例：`POST /trip-drafts/41/publish`

```json
{"version":"3"}
```

响应示例：`201`

```json
{"tripId":"101","version":"1","status":"ACTIVE","paused":false,"capacity":2,"confirmedCount":0,"remainingSeats":2}
```

执行完整发布校验。一次事务生成行程并移除草稿；相同键重放原 tripId。失败保留草稿。错误 VALIDATION_FAILED、STATE_CHANGED、TIME_CONFLICT。

### `POST /trips`

基线 · 用户 · K。完整 TripInput。

请求示例：`POST /trips`

```json
{"origin":{"text":"校南门"},"destination":{"placeId":"9"},"timeMode":"WINDOW","departureStart":"2027-01-08T08:00:00Z","departureEnd":"2027-01-08T08:30:00Z","travelMode":"TAXI","desiredCompanions":2}
```

响应示例：`201`

```json
{"tripId":"101","version":"1","status":"ACTIVE","paused":false,"capacity":2,"confirmedCount":0,"remainingSeats":2}
```

返回新行程状态快照。窗口已结束返回 TRIP_EXPIRED；与本人有效行程闭区间相交返回 TIME_CONFLICT。

### `GET /trips`

基线 · 用户。可选 origin、destination（关键词）、date（校区日期）、from、to（ISO 时刻的出发区间）、travelMode、minSeats（正整数）、sort（MATCH 默认或 DEPARTURE）、通用分页。

请求示例：`GET /trips?date=2027-01-08&minSeats=2`，无请求体。

响应示例：`200`

```json
{"items":[{"tripId":"101","origin":{"placeId":null,"text":"校南门"},"destination":{"placeId":"9","text":"高铁站"},"departureStart":"2027-01-08T08:00:00Z","departureEnd":"2027-01-08T08:30:00Z","travelMode":"TAXI","remainingSeats":2,"owner":{"userId":"11","nickname":"小林","school":null,"college":null,"gender":null,"avatarUrl":null}}],"nextCursor":null}
```

只返回可申请的可见行程；日期取窗口起点，时段判交集。默认按地点匹配度降序，再按出发时间和 ID 升序；DEPARTURE 直接按后两者。

### `GET /trips/{id}`

基线 · 用户，行程可见。路径为 tripId。

请求示例：`GET /trips/101`，无请求体。

响应示例：`200`

```json
{"origin":{"placeId":null,"text":"校南门"},"destination":{"placeId":"9","text":"高铁站"},"timeMode":"WINDOW","departureStart":"2027-01-08T08:00:00Z","departureEnd":"2027-01-08T08:30:00Z","travelMode":"TAXI","desiredCompanions":2,"tripId":"101","version":"1","status":"ACTIVE","paused":false,"capacity":2,"confirmedCount":0,"remainingSeats":2,"owner":{"userId":"11","nickname":"小林","school":null,"college":null,"gender":null,"avatarUrl":null},"passengerSeats":null,"arrivalDeadline":null,"notes":null,"costNotes":null,"updatedAt":"2027-01-07T01:00:00Z","groupConversationId":null,"viewerApplicationStatus":null}
```

groupConversationId 仅在本人拥有阅读资格时给出。分享链接复用本端点；隐藏行程返回 NOT_FOUND。

### `GET /me/trips`

基线 · 用户本人。可选 role（OWNER/MEMBER）、scope（CURRENT/HISTORY，省略含两者）、通用分页。

请求示例：`GET /me/trips?role=MEMBER`，无请求体。

响应示例：`200`

```json
{"items":[{"tripId":"101","participationId":"301","role":"MEMBER","status":"ACTIVE","originText":"校南门","destinationText":"高铁站","departureStart":"2027-01-08T08:00:00Z","departureEnd":"2027-01-08T08:30:00Z","endedAt":null,"endReason":null,"canLeave":true,"groupConversationId":null}],"nextCursor":null}
```

按参与批次返回本人必要安排。拉黑后继续展示时间、地点、状态及有权执行的操作，隐藏对方公开资料。

### `PATCH /trips/{id}`

基线 · 发布者 · K。version 与部分 TripInput；按合并后的完整行程校验。

请求示例：`PATCH /trips/101`

```json
{"version":"1","notes":"南门集合"}
```

响应示例：`200`

```json
{"tripId":"101","version":"2","status":"ACTIVE","paused":false,"capacity":2,"confirmedCount":0,"remainingSeats":2}
```

有确认成员时仅允许改备注和费用说明。更新关键条件复核冲突，并通知受影响者。错误 STATE_CHANGED、TIME_CONFLICT、TRIP_EXPIRED。

### `POST /trips/{id}/pause`

基线 · 发布者 · K。无业务请求体。

请求示例：`POST /trips/101/pause`，无请求体。

响应示例：`200`

```json
{"tripId":"101","version":"2","status":"ACTIVE","paused":true,"capacity":2,"confirmedCount":0,"remainingSeats":2}
```

暂停新申请，可审核存量申请。返回最新快照；终态或过期返回 STATE_CHANGED 或 TRIP_EXPIRED。

### `POST /trips/{id}/resume`

基线 · 发布者 · K。无业务请求体。

请求示例：`POST /trips/101/resume`，无请求体。

响应示例：`200`

```json
{"tripId":"101","version":"2","status":"ACTIVE","paused":false,"capacity":2,"confirmedCount":0,"remainingSeats":2}
```

恢复接收新申请；满员时仍无法申请。返回最新快照；终态或过期返回 STATE_CHANGED 或 TRIP_EXPIRED。

### `POST /trips/{id}/cancel`

基线 · 发布者 · K。confirmed 必须为 true。

请求示例：`POST /trips/101/cancel`

```json
{"confirmed":true}
```

响应示例：`200`

```json
{"tripId":"101","version":"2","status":"CANCELLED","paused":false,"capacity":2,"confirmedCount":0,"remainingSeats":2}
```

取消后关闭待审及参与，群聊按资格只读，卡片立即失效。返回最新快照；终态或过期返回 STATE_CHANGED 或 TRIP_EXPIRED。

## 5. 申请、审核与退出

### `POST /trips/{id}/applications`

基线 · 用户 · K。路径为 tripId，可选 note（最多 300 字），申请者取自会话。

请求示例：`POST /trips/101/applications`

```json
{"note":"一人同行"}
```

响应示例：`201`

```json
{"applicationId":"201","tripId":"101","userId":"12","status":"PENDING","closeReason":null}
```

待审不占位。本人发布、重复待审、已拒绝或已暂停时返回 STATE_CHANGED，满员 TRIP_FULL，过期 TRIP_EXPIRED。

### `GET /trips/{id}/applications`

基线 · 发布者。可选 status（申请状态）、通用分页。

请求示例：`GET /trips/101/applications?status=PENDING`，无请求体。

响应示例：`200`

```json
{"items":[{"applicationId":"201","tripId":"101","userId":"12","status":"PENDING","closeReason":null,"note":"一人同行","createdAt":"2027-01-07T01:00:00Z","applicant":{"userId":"12","nickname":"小周"}}],"nextCursor":null}
```

按申请 ID 倒序。待审记录可操作；不具有相应公开资料权限时仅保留业务所需摘要。

### `GET /me/applications`

基线 · 会话本人。可选 status、通用分页。

请求示例：`GET /me/applications`，无请求体。

响应示例：`200`

```json
{"items":[{"applicationId":"201","tripId":"101","userId":"12","status":"PENDING","closeReason":null,"tripSummary":{"originText":"校南门","destinationText":"高铁站","departureStart":"2027-01-08T08:00:00Z","status":"ACTIVE"},"participationId":null,"endReason":null}],"nextCursor":null}
```

失去详情访问权限后仍返回申请结果及最小摘要；曾获批记录按当次参与补充退出原因。

### `POST /applications/{id}/accept`

基线 · 发布者 · K。路径为当次 applicationId。

请求示例：`POST /applications/201/accept`，无请求体。

响应示例：`200`

```json
{"applicationId":"201","tripId":"101","userId":"12","status":"ACCEPTED","closeReason":null,"participationId":"301","groupConversationId":null}
```

原子占一个名额，撤回该人其他冲突待审；发布者加两名成员时建群。最后一席并发仅一次成功。失败 TRIP_FULL、TIME_CONFLICT、TRIP_EXPIRED、STATE_CHANGED。

已完成资源和操作者鉴权后，若行程已自然过期，即使过期任务已将待审申请终止，接受操作仍返回 TRIP_EXPIRED；其他申请状态变化返回 STATE_CHANGED。

### `POST /applications/{id}/reject`

基线 · 发布者 · K。路径为当次 applicationId。

请求示例：`POST /applications/201/reject`，无请求体。

响应示例：`200`

```json
{"applicationId":"201","tripId":"101","userId":"12","status":"REJECTED","closeReason":null}
```

同一行程拒绝后禁止重申。已处理或迟到的旧 ID 返回 STATE_CHANGED。

### `POST /applications/{id}/withdraw`

基线 · 申请者 · K。路径为当次 applicationId。

请求示例：`POST /applications/201/withdraw`，无请求体。

响应示例：`200`

```json
{"applicationId":"201","tripId":"101","userId":"12","status":"WITHDRAWN","closeReason":"USER_WITHDRAWAL"}
```

主动撤回后允许重新提交。已处理或迟到的旧 ID 返回 STATE_CHANGED。

### `POST /participations/{id}/leave`

基线 · 当次加入者本人 · K。路径为 participationId；confirmed=true。

请求示例：`POST /participations/301/leave`

```json
{"confirmed":true}
```

响应示例：`200`

```json
{"participationId":"301","tripId":"101","endReason":"LEFT"}
```

仅窗口终点前可退，释放一席并立即撤销历史群读写及卡片访问。发布者不能据此移除他人。旧参与 ID 返回 STATE_CHANGED；到期 TRIP_EXPIRED。

## 6. 会话、消息与联系方式

### `POST /trips/{id}/consultation`

基线 · 用户。路径为可见行程 ID，对方由发布者确定。

请求示例：`POST /trips/101/consultation`，无请求体。

响应示例：`200`

```json
{"conversationId":"401","kind":"DIRECT","unreadCount":0,"lastVisibleMessage":null,"canSend":true,"remainingDirectMessages":5}
```

取得或复用同一用户对的私信会话。更换行程不重置额度，拉黑返回 NOT_FOUND。

### `POST /users/{userId}/conversation`

补充 · 互关用户。路径为对方 userId。

请求示例：`POST /users/11/conversation`，无请求体。

响应示例：`200`

```json
{"conversationId":"401","kind":"DIRECT","unreadCount":0,"lastVisibleMessage":null,"canSend":true,"remainingDirectMessages":null}
```

取得或创建双方唯一的私信会话。未互关返回 FORBIDDEN，拉黑或资料隐藏返回 NOT_FOUND。

### `GET /conversations`

基线 · 用户。通用分页。

请求示例：`GET /conversations`，无请求体。

响应示例：`200`

```json
{"items":[{"conversationId":"401","kind":"DIRECT","unreadCount":0,"lastVisibleMessage":null,"canSend":true,"remainingDirectMessages":5}],"nextCursor":null}
```

kind 为 DIRECT/GROUP，按本人最后可见活动倒序；群摘要另含 tripId。只计算本人可见且非本人发出的未读消息；互关时额度返回 null。

### `GET /conversations/{id}/messages`

基线 · 有阅读资格的用户。可选 beforeSeq（向前翻，不含该序号）或 afterSeq（断线向后补，不含该序号），二者互斥；支持 limit、cursor，续页保持原方向。

请求示例：`GET /conversations/402/messages?afterSeq=3`，无请求体。

响应示例：`200`

```json
{"items":[{"messageId":"901","seq":"4","kind":"TEXT","senderId":"12","text":"我在南门等","createdAt":"2027-01-07T04:00:00Z"}],"nextCursor":null}
```

默认取最近一页，向前取较旧消息，页内按 seq 升序。SYSTEM 提供 systemCode、refId；CARD 提供 cardId；这两类均无 text。只返回入群后可见消息，拉黑屏蔽适用于列表、预览、未读及实时提示；序号允许跳跃。退出返回 NOT_FOUND。

### `PUT /conversations/{id}/read`

基线 · 有阅读资格的用户。readSeq 为本会话本人可见的目标序号。

请求示例：`PUT /conversations/402/read`

```json
{"readSeq":"4"}
```

响应示例：`200`

```json
{"readSeq":"4","unreadCount":0}
```

取原读位与有效目标的最大值；群读位绑定当次资格。不可见或越界序号返回 VALIDATION_FAILED。

### `GET /conversations/{id}/members`

基线 · 有阅读资格的群成员。通用分页。

请求示例：`GET /conversations/402/members`，无请求体。

响应示例：`200`

```json
{"items":[{"userId":"11","nickname":"小林","role":"OWNER"}],"nextCursor":null}
```

返回有权查看的成员摘要，拉黑时不展开公开资料。私信不适用（STATE_CHANGED），无资格返回 NOT_FOUND。

### `GET /trips/{id}/members`

补充 · 发布者或有效成员。路径为 tripId，通用分页。

请求示例：`GET /trips/101/members`，无请求体。

响应示例：`200`

```json
{"items":[{"participationId":"301","userId":"12","role":"MEMBER","nickname":"小周"}],"nextCursor":null}
```

可在建群前查看已确认同行者；筛除已结束参与，拉黑后仅展示必要成员关系。

### `POST /trips/{id}/contact-requests`

基线 · 有效同行者 · K。recipientId 为同一行程中的另一位当前成员。

请求示例：`POST /trips/101/contact-requests`

```json
{"recipientId":"12"}
```

响应示例：`201`

```json
{"requestId":"601","tripId":"101","requesterId":"11","recipientId":"12","status":"PENDING"}
```

绑定双方当次参与。一个行程与用户对同时最多一个待处理或已同意且未完成请求。重复活动请求 STATE_CHANGED，行程过期 TRIP_EXPIRED，拉黑 NOT_FOUND。已拒绝、已完成、已结束或已失效的请求不阻止重新发起。

### `GET /me/contact-requests`

补充 · 用户本人。可选 direction（SENT/RECEIVED）、status、tripId、通用分页。

请求示例：`GET /me/contact-requests?direction=RECEIVED`，无请求体。

响应示例：`200`

```json
{"items":[{"requestId":"601","tripId":"101","requesterId":"11","recipientId":"12","status":"PENDING","requesterDecision":"UNDECIDED","recipientDecision":"UNDECIDED","cards":[]}],"nextCursor":null}
```

仅交换双方可见。cards 为已分享卡片的 cardId、senderId 与有效状态列表，号码仅由定向读取接口返回。

### `POST /contact-requests/{id}/accept`

基线 · 指定接收者 · K。路径为交换请求 ID。

请求示例：`POST /contact-requests/601/accept`，无请求体。

响应示例：`200`

```json
{"requestId":"601","tripId":"101","requesterId":"11","recipientId":"12","status":"ACCEPTED"}
```

只允许处理 PENDING；过期、旧参与或已处理返回 TRIP_EXPIRED 或 STATE_CHANGED。同意后仍需双方各自主动选择分享或明确选择不分享。双方各自最多发送一张卡片。

### `POST /contact-requests/{id}/reject`

基线 · 指定接收者 · K。路径为交换请求 ID。

请求示例：`POST /contact-requests/601/reject`，无请求体。

响应示例：`200`

```json
{"requestId":"601","tripId":"101","requesterId":"11","recipientId":"12","status":"REJECTED"}
```

只允许处理 PENDING；过期、旧参与或已处理返回 TRIP_EXPIRED 或 STATE_CHANGED。拒绝不会展示联系方式。

### `POST /contact-requests/{id}/skip-card`

基线 · 已同意请求的一方 · K。明确选择本次不分享自己的联系方式。重复调用幂等；已选择分享、请求已结束或已完成后返回 STATE_CHANGED。向另一方发送不含联系方式值的 CONTACT_CARD_SKIPPED 通知。双方均已作出“分享”或“不分享”决定后，请求自动变为 COMPLETED，并向双方发送 CONTACT_REQUEST_COMPLETED 通知。

请求示例：`POST /contact-requests/601/skip-card`，无请求体。响应 `200`，返回更新后的请求状态和双方决定。

### `POST /contact-requests/{id}/close`

补充 · 已同意请求的任一方 · K。结束尚未完成的交换请求。重复调用幂等。结束后禁止新增卡片，已有卡片仍按独立卡片规则有效或失效。接收方收到状态通知。已拒绝、已完成或已失效请求返回 STATE_CHANGED。

### `POST /contact-requests/{id}/cards`

基线 · 交换双方之一 · K。kind 为 WECHAT/PHONE，value 为相应非空文本（本版上限 64 字），confirmed=true。

请求示例：`POST /contact-requests/601/cards`

```json
{"kind":"WECHAT","value":"example_only","confirmed":true}
```

响应示例：`201`

```json
{"cardId":"602","senderId":"11","recipientId":"12","kind":"WECHAT"}
```

每项已同意请求每人最多分享一张；超出或该方已选择不分享时返回 STATE_CHANGED。发送成功即将该方决定记为 SHARED；双方均已作出决定后请求自动变为 COMPLETED。幂等重放、消息和通知均不含 value。

### `GET /contact-cards/{id}`

基线 · 指定接收者。路径为 cardId。

请求示例：`GET /contact-cards/602`，无请求体。

响应示例：`200`

```json
{"cardId":"602","kind":"WECHAT","value":"example_only"}
```

逐次校验指定接收者、双方原参与、行程、拉黑、卡片撤回及密文存在；请求处于 ACCEPTED、COMPLETED 或 CLOSED 时可继续读取未失效卡片，无权或失效统一 NOT_FOUND。响应 no-store。

### `DELETE /contact-cards/{id}`

基线 · 发送者本人。路径为 cardId。

请求示例：`DELETE /contact-cards/602`，无请求体。

响应示例：`204`，无响应体。

撤回立即清除内容，接收者重开旧消息同样无法读取。非发送者返回 NOT_FOUND。

## 7. 通知与举报

### `GET /notifications`

基线 · 用户本人。可选 unreadOnly（布尔）、通用分页。

请求示例：`GET /notifications?unreadOnly=true`，无请求体。

响应示例：`200`

```json
{"items":[{"notificationId":"501","kind":"APPLICATION_ACCEPTED","tripId":"101","applicationId":"201","reportId":null,"contactRequestId":null,"contactCardId":null,"createdAt":"2027-01-07T03:00:00Z","readAt":null}],"nextCursor":null,"unreadCount":1}
```

按 ID 倒序；unreadCount 为本人未读总数。kind 可取 APPLICATION_NEW/ACCEPTED/REJECTED/WITHDRAWN（均带 APPLICATION_ 前缀）、MEMBER_JOINED、MEMBER_LEFT、TRIP_UPDATED、TRIP_CANCELLED、TRIP_EXPIRED、CONTACT_REQUEST_CREATED/ACCEPTED/REJECTED/CLOSED/COMPLETED、CONTACT_CARD_SHARED/WITHDRAWN/SKIPPED、REPORT_UPDATED。联系方式通知关联 contactRequestId 或 contactCardId，并可带 tripId；通知不含联系方式值、消息正文或预览。举报通知关联 reportId，tripId 可空；必要行程通知在拉黑后仍可送达。联系方式请求创建通知发给接收方；接受/拒绝通知发给发起方；结束和完成通知发给另一方或双方；分享/撤回通知发给卡片接收方；不分享通知发给另一方。

### `PUT /notifications/{id}/read`

基线 · 收件人本人。路径为 notificationId。

请求示例：`PUT /notifications/501/read`，无请求体。

响应示例：`200`

```json
{"notificationId":"501","readAt":"2027-01-07T04:00:00Z"}
```

重复调用保留首次已读时间；其他人的通知返回 NOT_FOUND。

### `PUT /notifications/read`

补充 · 收件人本人。throughId 为本次看到的最新通知 ID。

请求示例：`PUT /notifications/read`

```json
{"throughId":"501"}
```

响应示例：`200`

```json
{"unreadCount":0}
```

将本人 ID 不大于 throughId 的通知标记已读；之后并发收到的通知保留未读。

### `POST /reports`

基线 · 用户 · K。targetKind、reason（1–1000 字）；举报须给 targetId，FEEDBACK 不传 targetId。

请求示例：`POST /reports`

```json
{"targetKind":"MESSAGE","targetId":"901","reason":"不当内容"}
```

响应示例：`201`

```json
{"reportId":"701","targetKind":"MESSAGE","status":"PENDING","createdAt":"2027-01-07T05:00:00Z","publicResult":null}
```

消息必须在举报时可见，隐藏目标返回 NOT_FOUND。证据仅取目标与前后各最多两条可见上下文，排除联系方式。

### `GET /me/reports`

基线 · 会话本人。可选 status、通用分页。

请求示例：`GET /me/reports`，无请求体。

响应示例：`200`

```json
{"items":[{"reportId":"701","targetKind":"MESSAGE","status":"PENDING","createdAt":"2027-01-07T05:00:00Z","publicResult":null}],"nextCursor":null}
```

按案件编号倒序，公开处理结果可空；不返回内部备注或其他案件。

## 8. 运营管理

### `GET /admin/reports`

补充 · 运营 · REPORT_QUEUE_READ。可选 status、通用分页。

请求示例：`GET /admin/reports?status=PENDING`，无请求体。

响应示例：`200`

```json
{"items":[{"reportId":"701","targetKind":"MESSAGE","status":"PENDING","assigneeId":null}],"nextCursor":null}
```

返回队列摘要。证据仅通过案件详情单独鉴权。缺少权限 FORBIDDEN。

### `PUT /admin/reports/{id}/assignee`

补充 · 运营 · REPORT_ASSIGN。adminId 为可处理案件的管理员。

请求示例：`PUT /admin/reports/701/assignee`

```json
{"adminId":"81"}
```

响应示例：`200`

```json
{"reportId":"701","assigneeId":"81"}
```

分派写审计，改派收回前处理人的案件授权，目标无处理权限返回 VALIDATION_FAILED。

### `GET /admin/reports/{id}`

基线 · 运营 · REPORT_HANDLE 且有案件授权。路径为 reportId。

请求示例：`GET /admin/reports/701`，无请求体。

响应示例：`200`

```json
{"reportId":"701","targetKind":"MESSAGE","status":"PENDING","createdAt":"2027-01-07T05:00:00Z","publicResult":null,"targetId":"901","reason":"不当内容","evidence":[{"position":0,"messageId":"901","text":"示例文字"}],"actions":[]}
```

证据查看写入审计。缺功能权限 403，不在本人授权范围 404。actions 按时间列出处理动作、操作者、内部备注及公开结果。

### `POST /admin/reports/{id}/actions`

基线 · 运营 · REPORT_HANDLE 且有案件授权 · K。action 为 START 或 CLOSE，internalNote 可选（最多 1000 字）；CLOSE 必填 publicResult（1–1000 字）。

请求示例：`POST /admin/reports/701/actions`

```json
{"action":"CLOSE","publicResult":"已完成核查","internalNote":"已复核上下文"}
```

响应示例：`200`

```json
{"reportId":"701","status":"CLOSED","publicResult":"已完成核查"}
```

START 将待处理转为处理中；CLOSE 关闭处理中案件。两种状态变化均向举报人创建 REPORT_UPDATED 通知。非法转换 STATE_CHANGED，内部备注仅对获授权人员可见。

### `GET /admin/users`

补充 · 运营 · USER_MANAGE。可选 userId、status（ACTIVE/DISABLED）、通用分页。

请求示例：`GET /admin/users?status=ACTIVE`，无请求体。

响应示例：`200`

```json
{"items":[{"userId":"12","nickname":"小周","status":"ACTIVE","emailVerified":true}],"nextCursor":null}
```

仅提供管理所需摘要。缺权限 FORBIDDEN。

### `PUT /admin/users/{id}/status`

补充 · 运营 · USER_MANAGE · K。status 为 ACTIVE/DISABLED，reason 为 1–1000 字操作原因。

请求示例：`PUT /admin/users/12/status`

```json
{"status":"DISABLED","reason":"经核查停用"}
```

响应示例：`200`

```json
{"userId":"12","status":"DISABLED"}
```

停用立即使相关会话与连接失效。恢复后须重新登录，两类操作均写审计。

### `GET /admin/trips`

补充 · 运营 · TRIP_MANAGE。可选 tripId、ownerId、status（行程状态）、通用分页。

请求示例：`GET /admin/trips?tripId=101`，无请求体。

响应示例：`200`

```json
{"items":[{"tripId":"101","version":"1","status":"ACTIVE","paused":false,"capacity":2,"confirmedCount":0,"remainingSeats":2,"ownerId":"11","originText":"校南门","destinationText":"高铁站"}],"nextCursor":null}
```

可查暂停或终态行程；结果限运营所需摘要。缺权限 FORBIDDEN。

### `POST /admin/trips/{id}/cancel`

补充 · 运营 · TRIP_MANAGE · K。confirmed=true，reason 为 1–1000 字操作原因。

请求示例：`POST /admin/trips/101/cancel`

```json
{"confirmed":true,"reason":"已核实并取消"}
```

响应示例：`200`

```json
{"tripId":"101","version":"2","status":"CANCELLED","paused":false,"capacity":2,"confirmedCount":0,"remainingSeats":2}
```

执行与发布者取消相同的参与、授权、通知及群聊变更，同时记录操作者和原因；终态 STATE_CHANGED。

### `GET /admin/places`

补充 · 运营 · PLACE_MANAGE。可选 q、enabled（布尔）、通用分页。

请求示例：`GET /admin/places?enabled=true`，无请求体。

响应示例：`200`

```json
{"items":[{"placeId":"9","name":"高铁站","enabled":true}],"nextCursor":null}
```

管理列表包含启用与停用项。缺权限 FORBIDDEN。

### `POST /admin/places`

补充 · 运营 · PLACE_MANAGE · K。name 为 1–120 字地点名称。

请求示例：`POST /admin/places`

```json
{"name":"高铁站"}
```

响应示例：`201`

```json
{"placeId":"9","name":"高铁站","enabled":true}
```

新建默认启用；规范化名称重复返回 STATE_CHANGED。

### `PATCH /admin/places/{id}`

补充 · 运营 · PLACE_MANAGE · K。至少提交 name（1–120 字）、enabled（布尔）之一。

请求示例：`PATCH /admin/places/9`

```json
{"enabled":false}
```

响应示例：`200`

```json
{"placeId":"9","name":"高铁站","enabled":false}
```

停用后不可新选，既有行程保留发布快照。重名 STATE_CHANGED，重要变更写审计。

### `GET /admin/statistics`

补充 · 运营 · operator 角色。fromDate、toDate 为校区日期，首尾均含。

请求示例：`GET /admin/statistics?fromDate=2027-01-01&toDate=2027-01-31`，无请求体。

响应示例：`200`

```json
{"published":10,"withApplications":6,"everConfirmed":4,"cancelled":2,"expired":5,"medianFirstConfirmationSeconds":3600,"repeatUserRate":0.2,"reportedTripRate":0.1}
```

按窗口内发布的行程截至查询时聚合，各状态可重叠。首次确认耗时取有确认记录的中位数；重复使用率按本批中发布或确认参与至少两趟的去重用户/全部参与用户；行程举报率按被举报行程数/发布数。空分母或无样本返回 null。仅返回汇总。

## 9. WebSocket 事件

连接同源 `/ws/v1`，握手携带登录 Cookie，服务端检查 Origin、会话及业务资格。握手失败按 HTTP 401/403 处理。建立连接后首先初始化，收到 ready 后才能发业务帧。以下 JSON 各为一个完整文本帧。

| 方向及事件 | 示例 | 接收端行为 |
| --- | --- | --- |
| 客户端 → 服务端 `session.init` | `{"type":"session.init","csrfToken":"example-csrf"}` | token 来自 GET /auth/csrf；无效或未初始化即发消息时关闭连接（1008）。 |
| 服务端 → 客户端 `session.ready` | `{"type":"session.ready"}` | 允许发送。退出或会话失效后服务端关闭连接，客户端清除业务缓存。 |
| 客户端 → 服务端 `message.send` | `{"type":"message.send","requestId":"r1","conversationId":"402","clientMessageId":"m-12-1","text":"我在南门等"}` | requestId 为本次调用标识；clientMessageId 为该发送者在本会话中唯一的稳定标识（1–64 字节），text 为 1–2000 字纯文本。服务端逐次检查发言资格。 |
| 服务端 → 发送方 `message.ack` | `{"type":"message.ack","requestId":"r1","conversationId":"402","clientMessageId":"m-12-1","messageId":"901","seq":"4"}` | 仅在持久化提交后返回。确认丢失可用同一 clientMessageId 和原内容重试，重新验权后返回原消息 ID 与序号。 |
| 服务端 → 发送方 `error` | `{"type":"error","requestId":"r2","code":"GROUP_READ_ONLY","message":"当前群聊仅可阅读"}` | code 与 REST 错误语义一致。同 ID 异内容为 IDEMPOTENCY_CONFLICT；额度耗尽 DM_LIMIT_REACHED；发送限流 RATE_LIMITED。 |
| 服务端 → 有权接收端 `conversation.changed` | `{"type":"conversation.changed","conversationId":"402"}` | 刷新会话摘要，再按本人读到的序号补拉。资格或可见性变化时先清空失效内容，再按当前授权重新加载；若已无权获知会话 ID，可只发 type 要求刷新列表。 |
| 服务端 → 本人 `notifications.changed` | `{"type":"notifications.changed"}` | 刷新通知列表及未读总数。跨用户事件仅传变化提示；聊天正文及定向联系方式由各自受保护的 REST 接口读取。 |

重连先重新初始化，刷新会话摘要与通知，再按每个会话本地最后加载的序号用 afterSeq 补拉至末页。消息用 conversationId + seq 去重。变化提示允许重复或丢失；补拉位置独立于已读位置。失去阅读资格应移除本地历史、预览及未读。

未互关私信按用户对给**每方各五条**普通文字，互关期间不消耗，解除互关恢复各自剩余额度。共同参与行程不会提升额度。群聊达到发布者加两名成员时建立，仅可见本次入群后的历史。降到三人以下暂停发送；重新达到三人恢复原群。取消立即只读；自然过期时仍具资格且人数足三者可发至窗口终点后满 24 小时，届时只读。交换卡片在窗口终点立即失效。群内拉黑只屏蔽双方用户消息，必要系统提示照常可见；解除后仍屏蔽发送当时受限的消息。

## 10. 连贯联调示例

1. 发布者 11 使用第 4 节 POST /trips 的请求创建行程，取得 tripId=101，招募上限为 2。
2. 用户 12 与 13 分别向 /trips/101/applications 提交申请，分别取得 applicationId=201、202。发布者在申请列表读取两个 ID。
3. 发布者接受 201，取得 participationId=301、groupConversationId=null。接受 202 后取得 participationId=302、groupConversationId=402。两次审批使用不同幂等键，行程余位降为 0。用户 12 刷新行程详情取得同一群 ID。
4. 用户 12 初始化连接并向 402 发送 m-12-1，收到 messageId=901、seq=4 的确认。另一成员收到变化提示，用已有序号 3 调 GET /conversations/402/messages?afterSeq=3，读取消息 901，然后提交 readSeq=4。
5. 用户 12 退出参与 301 后再次读取群 402 得到 404。行程释放一席，余下两人保留各自可见历史，发送文字得到 GROUP_READ_ONLY。

## 11. 验收场景索引

| PRD 编号 | 对照接口与断言 |
| --- | --- |
| A01、A02、A03 | 注册/验证/登录、GET /me、资料编辑、找回与退出、公开资料：昵称准入、会话注销、邮箱与性别可见性。 |
| A04、A05、A08 | 地点查询、行程发布/大厅/详情：库地点及自由文本、窗口与到达期限、余位、无结果时保留筛选。 |
| A06、A07 | 第 10 节发布至审核流程，另测咨询与跨设备查询；草稿保存、读取、发布失败保留、重试仅生成一个 tripId。 |
| B01、B02、B03 | 提交/撤回/拒绝/接受申请：重复申请、待审不占位、并发争最后一席仅一人成功。 |
| B04、B05、B06 | 暂停/恢复、接受、退出、发布与编辑：释放余位不解除暂停、相交窗口自动撤回、非冲突申请保留。 |
| B07、B08、B09、B10 | 编辑/取消、当次退出、行程详情、本人申请：确认后限制修改、取消与接受竞态、窗口终点到期、历史申请可见范围。 |
| C01、C02、C03、C04 | 行程咨询、关注/取消、message.send、消息补拉、交换请求：离线未读、跨行程五条、互关及额度恢复、确认同行后额度不变。 |
| C05、C06、C07 | 交换同意/拒绝、发送/撤回/读取卡片、拉黑与本人行程：单向分享、各失效条件、保留必要安排。 |
| C08、C09、C10 | 行程写入、审核、举报/本人举报、管理员队列/分派/处理：拒绝越权、限制证据上下文、状态通知和公开结果。 |
| D01、D02、D03、D04 | 接受申请、详情/会话摘要、消息与群成员、当次退出：并发唯一建群、独立额度、入群起点、退出及重入资格。 |
| D05、D06、D07、D08 | 取消/过期、message.send、拉黑、举报及案件详情：取消立即只读、自然过期 24 小时边界、预览及未读屏蔽、按案件授权。 |

## 12. 实现对接差异

- 现有 notification.trip_id 必填且没有 reportId。用户、消息或反馈案件的进度通知可能没有关联行程；持久化需支持可空行程引用和案件引用。
- report_action.note 只有一个说明字段。处理接口需要分别保存内部备注和公开结果。管理操作原因也需要可追溯的存储，现有 admin_audit 仅记录操作者、动作、对象及时刻。
- 数据库已初始化 operator 角色及六项功能权限。本版汇总统计读取采用该角色；案件证据仍须同时检查处理权限与案件授权。匿名 CSRF 上下文需由认证层支持，登录会话表只承载已登录用户。


## #13 拉黑交互与读取契约补充

- 用户资料和私信更多菜单提供拉黑入口，设置提供本人黑名单与解除入口。既有 PUT/DELETE `/me/blocks/{userId}` 路径保持不变。任一方向仍存在拉黑时，双向限制继续有效。
- 新增 `GET /me/blocks`，资格为已登录且完成业务准入的本人，使用通用 limit/cursor 分页。按本人拉黑记录 ID 倒序返回 `items` 和 `nextCursor`。每项仅含 `userId`、`nickname`、`blockedAt`，昵称用于本人识别已拉黑的账号；昵称缺失可为 null，不展开其他隐藏的公开资料。游标绑定当前用户与查询范围，不返回对方是否拉黑本人。解除后对应条目从本人列表移除。
- 拉黑不撤销既有直接会话的历史读取资格。会话列表、文字历史分页及已读推进继续可用，仍按原可见性和读位规则计算预览及未读。发送和新建会话继续拒绝，联系方式卡片值不可读。前端显示「当前无法私信」，保留举报和本人解除入口。该例外不适用于共同群的被屏蔽消息。
- 已确认同行的必要摘要仅包括路线、时间、集合点、状态、必要成员标识及角色和本人有权执行的操作，不展开对方昵称、头像、联系方式或社交入口。通过本人行程读取必要安排，不恢复公开详情访问。
- 拉黑同事务终止双方关注、互为申请人与发布者的待审申请、交换请求和卡片授权。解除不恢复上述状态，不重置私信额度，也不恢复拉黑期间发送时已屏蔽的群消息。


## #14–#17 已确认接口补充

本节落实 [剩余 Ticket 已确认需求](WAYGO_Issue7_剩余Ticket需求确认.md)。既有端点路径、错误体、K 幂等键、ID 字符串与通用分页约定继续适用。下列接口设计尚待对应 Ticket 实现。

### 举报与本人案件

POST `/reports` 对原因去除首尾空白后校验 1–1000 个 Unicode 码点。举报本人账号、本人行程/消息及 SYSTEM/CARD 返回 400 VALIDATION_FAILED；不存在或提交时不可见的目标返回 404 NOT_FOUND。FEEDBACK 必须省略 targetId。只有他人 TEXT 可作消息目标；同一会话中前后各取最多两条最近的本人可见 TEXT，上下文可以包含本人文字，不能包含 SYSTEM/CARD 或越权消息。USER 快照限编号/公开昵称，TRIP 限编号/路线/出发窗口/状态，MESSAGE 限消息/会话/发送人编号、时间、普通文字和相对位置。普通文字不额外进行联系方式模式识别。

案件与证据同事务保存。相同幂等键同内容返回原案件和首次响应，不重复创建证据；同键不同内容返回 IDEMPOTENCY_CONFLICT。不同键可再次举报同一目标。证据后续独立于原消息留存，举报人不能通过案件读取失权内容。

新增 `GET /me/reports/{id}`，资格为会话本人，与 GET `/me/reports` 共用公开字段白名单。本人返回 200，例如 `{"reportId":"701","targetKind":"MESSAGE","status":"PROCESSING","createdAt":"2027-01-07T05:00:00Z","publicResult":null}`。他人案件或不存在统一 404 NOT_FOUND。通知深链按 reportId 直接读取详情，不依赖当前分页。

START 和 CLOSE 均产生 REPORT_UPDATED，分派/改派不产生公开状态通知。通知仅含必要业务关联编号，不含原因、文字、内部备注或公开结果正文。用户通过本人详情读取公开结果。

### 管理队列、分派与处理

GET `/admin/reports` 增加 assigneeId 和 unassigned 布尔筛选。unassigned=true 仅未分派，false 仅已分派，省略不限制；assigneeId 与 unassigned 同时传入返回 VALIDATION_FAILED。默认案件 ID 倒序，游标绑定当前账号与全部筛选。摘要仅 reportId、targetKind、status、assigneeId、createdAt，不返回举报人、原因或证据。

新增 `GET /admin/report-handlers`，资格为正常账号且 REPORT_ASSIGN，使用通用分页，按用户 ID 升序。返回 `{"items":[{"userId":"81","nickname":"处理员"}],"nextCursor":null}`，仅列出正常且具备 REPORT_HANDLE 的账号，不含邮箱。游标绑定当前账号及查询范围。

PUT `/admin/reports/{id}/assignee` 每案只保留一个当前处理人，允许分派符合条件的本人。无分派权限 403 FORBIDDEN，目标处理人不可用 400 VALIDATION_FAILED，已关闭案件 409 STATE_CHANGED。重复分派同人安全返回且不重复审计。改派撤旧授权与建新授权同事务完成，不回退案件状态，也不把证据授权赋予分派者。

GET `/admin/reports/{id}` 每次先记录证据访问审计，失败不返回详情。actions 按时间及记录 ID 稳定排序，字段为 action、actorId、createdAt、internalNote、publicResult，支持 ASSIGN、REASSIGN、READ_EVIDENCE、START、CLOSE。分派动作可含 assigneeId，其他不适用字段可空。仅当前获授权且具备 REPORT_HANDLE 的正常账号可读内部信息，包括结案后的案件详情。

POST `/admin/reports/{id}/actions` 的 START/CLOSE 按 K 重放同一结果、审计和通知，不生成重复副作用；新键重复非法流转返回 STATE_CHANGED。改派与操作串行校验，旧处理人在改派提交后不再具有授权。结案必须有去首尾空白后 1–1000 个码点的 publicResult，internalNote 可空，最多 1000 个码点。结案与账号停用/行程取消为独立操作，不增加隐式处罚动作。

### 账号停用、恢复与管理取消

GET `/admin/users` 沿用 userId/status，GET `/admin/trips` 沿用 tripId/ownerId/status 精确筛选及通用分页，不新增邮箱或聊天原文查询。

PUT `/admin/users/{id}/status` 要求理由去首尾空白后 1–1000 个码点。禁止停用本人或最后一个正常且具备 USER_MANAGE 的账号，返回 409 STATE_CHANGED；并发停用须在同一授权保护下检查该边界。同键请求按 K 重放，新键重复设置同状态返回当前状态，不重复状态变更审计及撤权。首次实际停用将会话、实时连接、该用户全部交换请求/卡片授权与密文一并处理，恢复不恢复旧授权。逐次读卡还须检查双方账号正常。

停用者不能发起社交操作、被新申请或被接受为新成员，公开资料/行程对普通查询隐藏；已确认同行及其他成员必要安排保留。待审记录不自动终止，恢复后仍须按当前行程和申请规则判断。停用不变更用户拉黑及历史私信额度。

POST `/admin/trips/{id}/cancel` 必须 confirmed=true 且有效理由。已取消或已自然过期，即使过期任务未执行，也返回 STATE_CHANGED；同一 K 的合法重试仍重放原成功结果。生命周期、内部审计与通知同事务，使用 TRIP_CANCELLED，不在用户通知中暴露管理理由、案件信息或举报人。

### 地点维护与统计

地点显示名称去首尾空白并合并连续空白；search_name 在此基础上按 Locale.ROOT 小写，启停项均参与唯一性校验，不自动合并近义词。PATCH 的名称与启用状态原子更新，至少一个字段，无实际变化不生成变更审计。停用地点不接受新选择；草稿发布须重新选择启用地点，编辑既有行程未变更的原地点可保留发布快照。

统计日期固定采用试点时区 Asia/Shanghai，映射为当地 fromDate 零点至 toDate 次日零点的半开 UTC 窗口，按行程发布时间选批。缺失、无效日期或起止反向返回 VALIDATION_FAILED，不另设任意跨度上限。既定八字段响应形状保持不变。

| 字段 | 已确认计算规则 |
| --- | --- |
| published | 本批已发布行程，包含暂停、取消、过期、发布者后来停用的记录，不含草稿 |
| withApplications | 本批曾有落库申请的去重行程，撤回/拒绝/终止不扣除 |
| everConfirmed | 本批曾有获批加入者的去重行程，排除仅发布者的参与，退出/取消不扣除 |
| cancelled | 查询时已取消的本批行程 |
| expired | 本批自然过期，包含时间已到但任务未处理者；取消者不因到时再计为过期 |
| medianFirstConfirmationSeconds | 首次获批加入时刻减发布时间，按行程取样，单位秒；偶数样本中间两值平均，允许小数 |
| repeatUserRate | 本批发布或曾确认加入至少两趟不同的行程的去重用户 / 本批全部发布者及曾确认加入者；同一行程重入只算一次 |
| reportedTripRate | 本批曾被直接 TRIP 举报的去重行程 / published，重复举报只算一次，不要求案件已认定违规；其他目标类别不计 |

各状态/历史事实可重叠。计数空集为 0，中位数无样本为 null，比率零分母为 null、非零分母的零分子为 0；比率数值区间 0–1，前端显示百分比。查询使用一致数据视图，不提供个人下钻。两年后清理案件不删除行程级被举报事实，历史回填只使用存量记录，页面明确历史覆盖起点，不宣称已清理数据完整。


### #17 交付补充：目录与统计元信息

`GET /places` 为已登录用户查询，仅返回启用地点 `{placeId,name}` 与 nextCursor；名称使用与管理端一致的 Unicode 空白合并及 Locale.ROOT 小写检索。目录游标绑定账号、关键词及页大小。发布表单可选择地点库或保留自定义文字，已选库地点按 placeId 保存，不转换为自由文本绕过停用校验。

`GET /admin/statistics` 响应正文保持既定八字段。`X-Statistics-As-Of` 返回本次查询时刻的 UTC ISO 时间；`X-Report-Fact-Coverage-Start` 返回直接行程举报完整事实覆盖起点，无法确定时为 `unknown`。页面按 Asia/Shanghai 显示并提示起点之前仅有可回填的留存记录，不提供个人下钻。查询日期须在存储支持范围内，不另外限制区间天数。

地点新建/编辑及审计、K 结果原子写入；POST 重放保持 201，PATCH 保持 200。停用项继续保留规范化名称；唯一性只按规范化文本比较，不因数据库默认不区分重音的排序规则额外合并名称。原地点未变更的已发布行程，修改其他字段或继续提交原 placeId 时保留其原库编号及文字快照。


### 共享文件内部 Service（ST-07）

新增后端 StoredFileService.upload(business, InputStream, contentType)、download(key)、delete(key)，支持 JPEG/PNG/PDF 及 20 MiB 限制；返回 StoredFile(key, contentType, size) 或 DownloadedFile(contentType, bytes)。这是内部 Service，不新增 HTTP 路由、公共文件 URL 或聊天传输功能。HTTP 接入业务须先鉴权，头像原接口及 2 MiB 限制不变。详见 [通用文件存储接口](WAYGO_通用文件存储接口.md)。

### Issue #18 地点选择兼容说明

现有地点、草稿和行程 API 保持兼容，运行时配置另见下方修订。原 placeId 仅表示本地目录。高德点选名称在许可开关开启后按现有 text 方式提交，外部编号、地区、地址和坐标不提交。/places 仍查询本地目录，不代理高德。详情不返回猜测坐标。

### Issue #18 配置修订

高德配置改为运行时 GET /client-config，通过服务器根 .env 的 WAYGO_AMAP_* 配置后端，替代前端构建变量。接口沿用登录要求和 Cache-Control: no-store，仅返回 amap.enabled、amap.webKey、amap.securityCode。禁用时凭据为空，不返回其他环境变量。配置变化后重建后端容器并刷新页面即可，无需重建前端。
