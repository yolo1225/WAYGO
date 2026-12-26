# WAYGO 测试策略与覆盖矩阵

从下表选择本次改动涉及的规则，按编号找到断言和缺口。**覆盖状态描述测试源码，运行结果以对应版本的报告为准。** 当前不接 SMTP，邮件投递和邮件重设延期，站内通知仍需验收。

| 业务范围 | 已有测试资产 | 优先补齐 | 修改后关联回归 |
| --- | --- | --- | --- |
| #1 账号与资料 | E1 注册、登录、资料与退出 | 会话撤销、资料边界和账号唯一性 | #2 发布准入、#5 连接会话 |
| #2 草稿与发现 | E2 真实发布和读回 | 时间与容量规则、并发发布、筛选 | #3 申请准入、#5 咨询入口 |
| #3 申请与审核 | E3 审核与并发 | 角色校验、审核竞争和事务回滚 | #4 名额、#10 建群 |
| #4 行程生命周期 | U1/U2、I1/I2、E4 | 编辑与退出边界、取消和审核竞争 | #3 历史、#10 群资格 |
| #5 关注与聊天 | 撤权协作单测、3 个集成类、E5 | #8 额度、#9 重试和读位、#10 群权限的独立单测 | #1 会话、#3 接受申请、#4 退出和结束 |
| #6 联系方式与通知 | #11 通知中心、#12 联系方式交换与状态通知 | 通知收件人和关联对象、交换结束/完成状态、卡片读写与失效并发 | #3 申请、#4 行程生命周期、#5 会话与消息 |

需求依据见 [PRD 第 9 节](WAYGO_产品需求文档_PRD_V1.0_确认版.md)、[接口设计](WAYGO_接口设计文档_V1.0.md) 和 [数据库设计](WAYGO_数据库设计文档_V1.0.md)。表中 A、B、C、D 编号指 PRD 验收场景，§ 指相应文档章节。一个场景可由多行共同覆盖，单行通过只证明该行实际检查的行为。

## 开发与复验顺序

1. 选一条能独立判断对错的业务路径，确认角色、初始状态、操作、响应及持久化结果。已有文档给出明确约定时直接引用。冲突或缺失才列为待确认。
2. 先写该路径最小的一组断言。用户按需运行并核对失败位置，区分编译、环境、测试数据和业务断言。实现后先复验同一组，再推进下一条路径。
3. 单测优先检查规则组合。真实数据库验证事务和并发。已有 HTTP 或 WebSocket 集成断言可兼顾接口契约。浏览器集中检查用户操作和页面反馈。
4. 多条失败先按最早的共同失败点归类。修复后重新编译并复验，确认此前被阻断的后续断言也执行到。最后按上表选择关联回归。

## 执行入口

以下命令均从仓库根目录执行。verify.ps1 负责后端 Maven 模式选择，verify-waygo 继续独立运行端到端验收。

| 用途 | 命令 | 实际范围 |
| --- | --- | --- |
| 前后端工程门禁 | `.\check.ps1` | 前端 lint、类型检查、构建，后端 Engineering |
| 后端工程门禁 | `.\verify.ps1` 或 `.\check.ps1 backend` | engineering-checks profile，只执行 ArchitectureTest、JavaConventionTest，包含格式、编译和打包，跳过 Failsafe 集成测试 |
| 本地非门禁单元测试 | `.\verify.ps1 -Mode Unit` | `*Test`，排除 ArchitectureTest 和 JavaConventionTest，含现有健康 / Issue #4 测试及 Issue #5 聊天生命周期协作单测 |
| 本地集成测试 | `.\verify.ps1 -Mode Integration` | 两个工程规则类和全部 `*IT`，不执行业务 `*Test`，需要 Docker |
| 本地完整后端验证 | `.\verify.ps1 -Mode Full` | 全部 Maven 单元和集成测试，需要 Docker |
| 指定已有单元测试 | `mvn -B -pl backend "-Dtest=TripLifecycleServiceTest,TripExpiryServiceTest" test` | Issue #4 业务单元测试 |
| 指定已有集成测试 | `mvn -B -pl backend "-Dtest=ArchitectureTest,JavaConventionTest" "-Dit.test=TripLifecycleIT,TripExpiryIT" verify` | Issue #4 集成测试及工程规则，不执行其他业务单元测试 |
| 指定 Issue #5 集成测试 | `mvn -B -pl backend "-Dtest=ArchitectureTest,JavaConventionTest" "-Dit.test=DirectConversationIT,ConversationSyncIT,TripGroupConversationIT" verify` | Issue #5 真实 HTTP / WebSocket / MySQL 断言；需要 Docker，不执行其他业务单元测试 |
| 真实 API / 浏览器验收 | `& ./.cursor/skills/verify-waygo/run.ps1 issue1` | 将 issue1 换为 issue2、issue3、issue4，前置条件见技能 |
| Issue #5 可控时间隔离 API | `& ./.cursor/skills/verify-waygo/issue5-server.ps1` | 先设置 `WAYGO_ISSUE5_CONTROL_TOKEN`，至少 24 字符。需要 Docker，应用与时钟管理仅监听 loopback，使用本次启动的临时 MySQL |
| Issue #5 浏览器测试 | `& ./.cursor/skills/verify-waygo/run.ps1 issue5` | 在另一个终端设置相同 `WAYGO_ISSUE5_CONTROL_TOKEN`。可用 `WAYGO_ISSUE5_API`、`WAYGO_ISSUE5_CONTROL_URL` 指定本机地址 |
| 本地视觉检查 | `& ./.cursor/skills/verify-waygo/run.ps1 design` | 拦截数据，不连接真实业务后端 |

原生 `mvn verify` 仍会执行完整 Maven 测试，不等同于默认 verify.ps1。不要在工程门禁中替换为无 profile 的 mvn verify。Engineering 使用显式类名白名单，增加新的业务测试不会自动进入门禁。新增规范类时需同步更新 profile 和本表。

Engineering 仍会编译所有测试源码，格式检查也会检查 Java 测试文件。因此未完成到无法编译或格式不合规的测试仍会阻断门禁。先写测试时应提供最小可编译接口，避免提交无法编译的中间状态。测试断言失败与编译失败应分别报告。

本地 pre-push 在启用 core.hooksPath=.githooks 后调用 check.ps1。CI 使用同一 engineering-checks profile，并执行前端 lint 和构建。业务测试和 Edge design 不自动执行。缺少 Docker 不会阻止工程门禁，但缺少 JDK、Maven、Node 或构建依赖仍会阻断。

## 覆盖状态约定


- **有** 表示源码中有直接相关断言，只覆盖表内明确列出的内容。
- **部分** 表示只保护某些分支、错误类型或外部结果。
- **待补** 表示当前没有对应自动化断言，不用脚本文件存在替代覆盖证据。
- **待确认** 表示需求或文档存在歧义，先对齐规则，再同步测试与代码。
- **延期** 表示用户明确暂不纳入当前目标。保留测试资产和原因，不能将 skip 报告为通过；重新纳入范围时恢复环境和断言。

U1 = TripLifecycleServiceTest，U2 = TripExpiryServiceTest。I1 = TripLifecycleIT，I2 = TripExpiryIT。均位于 backend/src/test/java/com/waygo/。

E1–E5 分别指 [验收目录](../.cursor/skills/verify-waygo/) 中的 issue1.spec.mjs 至 issue5.spec.mjs。这些文件混合真实 API 与浏览器场景，表格会区分页面覆盖和 API 覆盖，不将 HTTP 检查直接视为数据库集成测试。

## Issue #1 账号认证与个人资料

依据 PRD 第 2 节、A01–A03 和接口认证契约。用户入口与操作见 [账号认证地图](../.cursor/skills/verify-waygo/features/issue1-auth-profile.md)。

| 编号 | 规则与验收点 | 单元 | 数据库集成 | 真实 API / 浏览器 |
| --- | --- | --- | --- | --- |
| I1-01 | **A01** · 邮箱格式、注册后手动登录、昵称前后准入，访客不可读行程 | 待补 | 待补 | E1 有，浏览器注册及 API 401/403/资料补全 |
| I1-02 | **接口 §1** · 登录后 CSRF 轮换，旧匿名令牌失效，同会话可复用 | 待补 | 待补 | E1 有，API |
| I1-03 | **A02** · 重置邮件到达、令牌一次消费、旧密码和旧会话失效 | 令牌规则可独立补单元 | 邮件链路延期 | E1 两个 SMTP deferred 用例已显式 skip，不计入当前验收 |
| I1-04 | **A02** · 退出后撤销会话、原密码重新登录、资料保存读回 | 待补 | 待补 | E1 有，新增独立无 SMTP 的 API 退出和浏览器编辑 / 退出 / 重登场景 |
| I1-05 | **A03** · 本人资料和头像保存、公开字段白名单、不公开邮箱和性别、账号隔离 | 待补 | 待补 | E1 有，API 字段相等、头像可读；浏览器覆盖本人修改和重新登录 |
| I1-06 | **接口 §2–3** · 密码 / 昵称 / 上传类型和大小边界、重复邮箱并发、登录限流、会话过期 | 待补 | 待补 | 待补专门边界，不能由正常注册推断 |
| I1-07 | **接口 §3** · 重设令牌有效期前 / 等于 / 后、双请求消费只成功一次、失败回滚 | 待补，可离线验证 | 待补 | 一次性重用断言保留在延期用例中，时间与并发待补，不计当前 SMTP 验收 |
| I1-08 | **A03** · 其他用户资料卡页面呈现、真实性别不影响申请资格 | 待补 | 待补 | API 公开字段已有，资料卡页面及跨模块申请资格待补 |

优先新增 AuthServiceTest、ProfileServiceTest、IdentityIT，名称为计划，当前文件不存在。先补会话撤销、权限和并发唯一性，再补异常输入矩阵。令牌规则可离线单测，SMTP 投递和端到端重设不作为当前交付门槛。

**待确认需求** PRD 第 2.1 节明确邮箱验证不作为准入条件，但 A01 验收表仍写“验证且设置昵称后可查看”。当前 E1 按第 2.1 节允许未验证邮箱且已设置昵称的用户访问。邮箱验证和 SMTP 投递本身不属于当前验收范围。E1 现有 7 个场景，其中 5 个可执行、2 个邮件重设显式延期。

## Issue #2 草稿、发布、发现与详情

依据 PRD 第 3 节、第 4.2–4.3 节及 A04–A08。见 [草稿](../.cursor/skills/verify-waygo/features/issue2-drafts.md)、[发布](../.cursor/skills/verify-waygo/features/issue2-publish.md)、[大厅与详情](../.cursor/skills/verify-waygo/features/issue2-hall.md)。

| 编号 | 规则与验收点 | 单元 | 数据库集成 | 真实 API / 浏览器 |
| --- | --- | --- | --- | --- |
| I2-01 | **A07** · 不完整草稿保存、本人读回、删除、他人不可读、不进大厅 | 待补 | 待补 | E2 有，页面保存，API 读回 / 删除 / 隔离 |
| I2-02 | **A07** · 版本变更与旧版本拒绝、发布失败保留草稿 | 待补 | 待补 | E2 有，API |
| I2-03 | **A07** · 草稿发布移除、幂等重放同 ID、同键异参拒绝 | 待补 | 待补 | E2 有，API |
| I2-04 | **A04/B06** · 表单直接发布、首次详情可读、本人时间冲突拒绝 | 待补 | 待补 | E2 有，页面发布 + API 冲突和详情 |
| I2-05 | **A04** · 另一账号按出发地查到行程、详情人数与公开信息一致 | 待补 | 待补 | E2 部分，单一筛选和详情读回 |
| I2-06 | **A05/B01** · EXACT / WINDOW / ARRIVAL_BY、过去时间、反向窗口、时区、相邻时间和已有车辆容量取较小值 | 待补 | 待补 | E2 使用 EXACT / TAXI，完整矩阵待补 |
| I2-07 | **A04/A08** · 地点、日期、方式、余位组合筛选、排序分页、空结果清除恢复 | 待补 | 待补 | 待补真实 API 和页面组合矩阵 |
| I2-08 | **A04/§3.3** · 暂停 / 满员 / 取消 / 过期 / 拉黑 / 待审的大厅可见性与详情授权 | 待补 | 待补 | E2 仅草稿与他人详情，状态组合待补 |
| I2-09 | **A07/§4.3** · 发布事务失败保留草稿、幂等并发不重复建行程、日程锁冲突 | 待补 | 待补 | 已有顺序幂等，事务与并发待补 |

优先新增 TripDraftServiceTest、TripPublishingServiceTest、TripQueryServiceTest、TripPublishingIT。先保护三种时间模式和容量规则，再验证发布事务、并发幂等及可见性 SQL。E2 使用两个预置账号，重复运行可能积累日程冲突，不能因随机日期一次通过推断可稳定重跑。

## Issue #3 申请与审核

依据 PRD 第 4 节及 B01–B03、B05–B06、C08 的相关越权规则。操作见 [申请地图](../.cursor/skills/verify-waygo/features/issue3.md)。

| 编号 | 规则与验收点 | 单元 | 数据库集成 | 真实 API / 浏览器 |
| --- | --- | --- | --- | --- |
| I3-01 | **A01** · 详情、我的行程、我的申请的访客深链保留 | 无需后端单元 | 无需数据库 | E3 有，issue3-entry 仅覆盖此项 |
| I3-02 | **B01/B02** · 待审不占位、重复提交不重复、撤回可重申并生成新 ID、拒绝与旧申请不能接受 | 待补 | 待补 | E3 有，页面申请 / 撤回，其他主要为 API |
| I3-03 | **C08** · 非发布者不可审核 | 待补 | 待补 | E3 有 API 403，完整角色及资源枚举待补 |
| I3-04 | **B05** · 两条交叠行程并发接受仅一条成功，冲突待审撤回，非冲突保留 | 待补 | 待补 | E3 有，真实并发 API 和历史页面 |
| I3-05 | **B03** · 最后一席竞争仅一次成功，人数不超限，其他申请保留 | 待补 | 待补 | E3 有，并发 API；E4 也覆盖此跨生命周期回归 |
| I3-06 | **B10** · 接受 / 拒绝 / 撤回 / 自动撤回历史与原因一致 | 待补 | 待补 | E3 有，API 和历史卡片 |
| I3-07 | **§4.1/§5.1** · 发布者本人、未填昵称、拉黑、满员、暂停、终态等申请准入 | 待补 | 待补 | E4 有暂停拒绝新申请，其余完整矩阵待补 |
| I3-08 | **B02/B03** · 审核重复点击、接受与撤回 / 拒绝并发、通知失败后整笔回滚 | 待补 | 待补 | 待补专门用例 |
| I3-09 | **B06** · 已发布行程与申请时间冲突、区间接触边界、ARRIVAL_BY 不延长占用 | 待补 | 待补 | E3 有交叠竞争，完整时间组合待补 |
| I3-10 | **B02/B10** · 发布者通过页面审核、结果通知和公开资料展示 | 待补规则 | 待补通知持久化 | 发布者审核页面和通知待补，不能由审核 API 推断 |

优先新增 ApplicationServiceTest、ApplicationReviewServiceTest、ApplicationReviewIT。并发 API 场景保留作为跨模块回归，底层集成测试需补唯一关系、名额和事务不变量，不以接口成功替代数据库一致性证明。

## Issue #4 生命周期与成员管理

依据 PRD 第 5 节、B04、B07–B09 及联系方式失效规则。操作见 [生命周期地图](../.cursor/skills/verify-waygo/features/issue4.md)。

| 编号 | 规则与验收点 | 单元 | 数据库集成 | 真实 API / 浏览器 |
| --- | --- | --- | --- | --- |
| I4-01 | **B04/C08** · 暂停保留成员和待审、仅本人操作、版本冲突、终态不可恢复 | U1 有，部分只断言 ApiError 类型 | 待补暂停事务 | E4 有暂停 / 恢复页面及 API |
| I4-02 | **B04** · 暂停拒绝新申请、允许存量审核，满员退出仍暂停且不自动递补 | U1 仅保留关系，状态矩阵待补 | I1 有退出人数 / 保留待审，暂停组合待补 | E4 有 API 全链路 |
| I4-03 | **B07** · 有成员时禁止改关键字段，允许备注 / 费用并通知，无成员时允许合法编辑 | 待补 | 待补 | E4 部分，备注更新及 origin 被拒；页面编辑备注；费用通知与无成员关键编辑待补 |
| I4-04 | **B08** · 取消二次确认、终止申请和成员、释放时间、历史通知 | U1 有确认和 mapper 副作用 | I1 有持久化、通知失败回滚后重试 | E4 有 API、页面取消与原时间重新发布 |
| I4-05 | **B04/B10** · 本人退出释放一个名额，已接受历史保留且标记 LEFT，旧参与 ID 不可重复退出 | 待补退出单元矩阵 | I1 有退出、人数、历史原因和通知回滚 | E4 有 API 重复退出及页面退出 / 历史 |
| I4-06 | **C06** · 取消和退出使联系方式卡片立即失效 | U1 部分，取消调用失效 mapper | I1 有卡片失效与失败回滚 | 待补真实授权读取拒绝，数据库时间戳不等于全部访问路径验证 |
| I4-07 | **§5.2** · 固定时间上限前不处理、等于时处理、之后重跑不重复 | U2 有前 / 等于和 LocalDateTime，单元重复执行待补 | I2 有前 / 等于 / 后重跑、申请终止、当前关系清除、结束原因和单一 outbox | 无专门 E2E，由后端边界测试承担 |
| I4-08 | **§5.2** · 调度使用注入时钟和批次，调用生产过期服务 | U2 有直接调用 scheduledExpire 检查参数 | I2 直接调用服务，实际定时触发及代理事务待补 | 无需长时间浏览器等待 |
| I4-09 | **B08** · 取消与接受并发、过期与接受并发、多实例调度争用、失败后重试 | 待补 | 待补 | E4 最后一席竞争不等于取消 / 过期竞争 |
| I4-10 | **§5.1–5.2** · 退出截止边界、恢复但仍满员、重复暂停 / 恢复 / 取消、非法角色、错误码准确 | U1 部分权限和终态，其他待补 | 待补 | E4 部分重复退出，完整矩阵待补 |
| I4-11 | **B09/C06** · ARRIVAL_BY 取 departure_end，过期卡片失效、通知去重与完整事务回滚 | U2 部分副作用调用顺序 | I2 尚未完整覆盖卡片、通知接收者与失败注入 | 待补，不能由固定时刻测试推断所有模式 |

U1 当前有 6 个测试方法，U2 有 4 个；I1 有 1 个测试方法，内部覆盖取消和退出两种操作；I2 有 1 个测试方法，包含截止边界和重跑断言。E4 有 API 生命周期、发布者页面管理、成员页面退出 3 个场景。数量只作盘点，覆盖以规则和断言为准。

优先补齐退出单元矩阵、编辑权限与时间边界、取消 / 过期与接受竞争、过期失败回滚、通知与授权去重。现有 U1 部分用例只断言异常类型，后续需明确错误码并断言数据无变化。群聊联动见 I5-07 至 I5-11。

## Issue #5 关注、私信与行程群聊

[父任务 #5](https://github.com/yolo1225/WAYGO/issues/5) 分为 #8、#9 和 #10。先验证会话入口及列表结构，再验证发送和读位，最后验证群资格变化。浏览器步骤见 [功能地图](../.cursor/skills/verify-waygo/features/issue5.md) 和 [E5](../.cursor/skills/verify-waygo/issue5.spec.mjs)。下表集成列列出已有测试方法，单元列列出需独立保护的判断。

### #8 关注关系与私信额度

本轮先收敛 #8：增加生产服务对 peerUserId、耗尽禁发、互关余额及拉黑拒绝的断言，复用三个 DirectConversationIT 方法和一个 #8 浏览器场景。#9、#10 在 #8 交付验收前不推进实现。

2026-12-25 #8 本轮结果：DirectConversationServiceTest 2 方法、RelationAllowanceServiceTest 3 方法通过；DirectConversationIT 3 方法通过，发送锁顺序修复后再定向复验受影响的额度和并发 2 方法通过。浏览器 `--grep '#8 trip'` 通过，证据 `target/waygo-verification/ticket8-lock-order/`。前端 lint/类型/构建通过，后端工程门禁通过；后续 #9 修改发送事务后将关联回归 #8。历史失败证据不删除。

[DirectConversationIT](../backend/src/test/java/com/waygo/DirectConversationIT.java) 对应 PRD §6.1、C01–C04，接口 §3、§6、§9 和数据库 §4.3。

| 编号 | 前提、动作与预期 | 单元 | 集成方法 | E5 浏览器 |
| --- | --- | --- | --- | --- |
| I5-01 | 单向关注不能从用户入口发起私聊。重复关注和取消返回 204，禁止关注自己 | 待补关系组合 | followIsIdempotentAndStrangerEntryRequiresAVisibleTrip | #8 行程咨询、关注与取消 |
| I5-02 | 同一用户对跨行程或并发咨询复用同一 DIRECT 会话。确认同行不提升额度 | 待补入口和复用规则 | concurrentConsultationReusesOneConversationAndLastAllowanceIsAtomic、下行额度方法 | #8 跨行程复用、确认同行 |
| I5-03 | 双方各五条。互关期间余额为 null，解除后恢复原余额。末条竞争仅一次成功，耗尽后 canSend=false | DirectConversationServiceTest、RelationAllowanceServiceTest 覆盖余额、双方计数、互关免扣与耗尽禁发 | pairAllowanceSurvivesTripChangesMutualPeriodAndConfirmation、上行并发方法 | #8 额度反馈及互关期间发送 |

### #9 消息提交、同步与未读

本轮补统一授权、不可见序号拒绝、超过单页读位、额度耗尽后幂等重试与游标绑定；保持原有协议断言，不以页面超时或客户端防重复代替服务端事务验证。

2026-12-25 #9 本轮结果：原有 ConversationSyncIT 5 方法和新增 2 方法分批通过。浏览器 `--grep '#9 '` 现有 4 场景全部通过（此前计划写“五个”有误），证据 `target/waygo-verification/ticket9-delivery/`。前端 lint/类型/构建、后端工程门禁通过。后续群资格改动将关联回归统一授权与发送；不将已有测试数误记为覆盖全部权限组合。

[ConversationSyncIT](../backend/src/test/java/com/waygo/ConversationSyncIT.java) 对应接口 §1、§6、§9 和数据库 §4.3。先检查连接初始化，再检查 ACK 和历史。会话列表与消息历史都应返回 `{ items, nextCursor }`，序号为十进制字符串。

| 编号 | 前提、动作与预期 | 单元 | 集成方法 | E5 浏览器 |
| --- | --- | --- | --- | --- |
| I5-06 | 校验握手及初始化。未初始化发送或令牌无效关闭 1008。正文 1–2000 字，客户端 ID 为 1–64 字节，越界不落库 | 待补字符与字节边界 | websocketRequiresAuthenticatedOriginAndCsrfInitialization、textAndClientIdentifierBoundariesRejectWithoutPersisting | #9 连接和无权反馈，协议边界见集成 |
| I5-04 | 提交后才 ACK。重试先验权，同 ID 同内容返回原消息及序号，只扣一次额度。异内容返回 IDEMPOTENCY_CONFLICT，落库失败不扣额度 | ConversationSendServiceTest 覆盖先锁用户对、重试免扣、异内容冲突与非参与者拒绝 | messageRetriesAreUniqueConcurrentSafeAndReauthorized、acknowledgementRequiresCommitAndFailureDoesNotConsumeAllowance | #9 丢 ACK 后重试、显示去重 |
| I5-05 | 默认最近一页，页内升序。beforeSeq 与 afterSeq 互斥且不含边界。断线补拉无重复，读位只增，未读排除本人及不可见消息 | ConversationServiceMessagesTest 覆盖参数互斥与 limit 边界 | pagesReconnectAndReadPositionsUsePersistedVisibleSequence | #9 离线历史、未读归零、翻页、丢提示重连、空态和加载 |

### #10 建群与成员资格

本轮通过聊天公开生命周期接口迁移建群、加入、系统消息，退出撤权与取消只读分开；群权限在请求时使用注入 Clock 计算，不依赖过期任务及时执行。新增入群批次、取消/过期调用及精确边界的生产调用测试；手机测试先打开更多操作再选群入口。

[TripGroupConversationIT](../backend/src/test/java/com/waygo/TripGroupConversationIT.java) 对应 PRD §6.4、D01–D06，接口 §4–6、§9 和数据库 §4.3。[TripChatLifecycleServiceTest](../backend/src/test/java/com/waygo/TripChatLifecycleServiceTest.java) 验证指定参与批次撤销、重复撤销、异常传播，以及取消/过期分别记录系统事件而不撤销资格。退出、取消与自然过期必须分别判断。

| 编号 | 前提、动作与预期 | 单元 | 集成方法 | E5 浏览器 |
| --- | --- | --- | --- | --- |
| I5-07 | D01、D03 · 两人不建群，发布者加两名成员时只建一个群。接受响应包含 groupConversationId，建群失败回滚审核，可重试 | 待补建群门槛；独立规则测试不能替代建群事务验证 | concurrentAcceptancesCreateOneGroupAndNewMembersSeeOnlyTheirPeriod、failedGroupCreationRollsBackAcceptanceAndCanBeRetried | #10 自动建群、行程和消息入口 |
| I5-08 | D03、D04 · 仅可见本次入群后历史。本人退出后历史返回 404，原连接不可再发。重入使用新资格和读位 | 部分，撤权协作已有，历史边界待补 | leaveRevokesExistingSocketAndRejoinDoesNotRecoverOldHistoryOrReadPosition | #10 新成员边界、退出后清空旧页面 |
| I5-09 | D04 · 不足三人暂停发言，恢复人数后沿用原群。暂停招募和满员不影响发言 | 待补人数与招募状态组合 | I5-08 的退出方法及 I5-10 的取消方法 | #10 只读及原群恢复 |
| I5-10 | D05、D06 · 取消时在群成员保留历史，发送返回 GROUP_READ_ONLY。自然过期仍足三人可发至出发窗口终点加 24 小时，达到截止即只读，不足三人始终禁发 | GroupChatPermissionServiceTest 覆盖生产摘要在截止前、等于、之后及人数不足/取消时的权限；TripChatLifecycleServiceTest 覆盖结束事件且不撤权 | pausedAndFullTripsRemainWritableButCancellationImmediatelyMakesGroupReadOnly、naturalExpiryPreservesQualifiedGroupUntilExactTwentyFourHourDeadline、expiryDoesNotRestoreSendingToAGroupAlreadyBelowThreePeople | #10 取消历史、可控时钟推进至截止前后 |
| I5-11 | D02–D04 · 群聊不占私信额度，额度耗尽仍可群发，成员变化产生系统提示 | 待补群/私信额度隔离与系统事件；余额计算测试不覆盖此项 | I5-07、I5-08 中的群消息与提示断言 | #10 系统提示、私信耗尽后群聊发送 |

### 2026-12-25 按 Ticket 修复后的验收结果

版本为 `58222a4` 加本轮未提交工作树。执行顺序为 #8 → #9 → #10，每个 Ticket 的主要验收通过后才推进下一个。Java / SQL 改动先运行 `test-compile`，再执行定向 Failsafe；没有运行完整 Maven Full 或所有 Issue 的浏览器套件。

| Ticket / 规则 | 集成最终结果（分批累计，不是仅看最后一份 XML） | 浏览器结果与证据 |
| --- | --- | --- |
| #8 / I5-01–I5-03 | DirectConversationIT 全部 3 方法通过；共享发送逻辑变化后，额度与并发 2 方法再次定向通过 | 1 场景通过：`target/waygo-verification/ticket8-lock-order/` |
| #9 / I5-04–I5-06 | ConversationSyncIT 原 5 方法和新增 3 方法均通过：耗尽重试免扣、超过 100 条消息读位、读者/方向游标绑定与列表排序；幂等与提交回滚关联方法再次通过 | 现有 4 场景通过：`target/waygo-verification/ticket9-delivery/` |
| #10 / I5-07–I5-11 | TripGroupConversationIT 共 6 方法均通过：首轮 5 通过，唯一过期错误码问题修复后该方法单独通过，已到达 +24 小时前/等于/之后断言 | 3 场景通过：`target/waygo-verification/ticket10-delivery/` |
| 关联 I4-04、I4-05、I4-07 | TripLifecycleIT、TripExpiryIT 各 1 方法通过，含原有事务失败回滚和重跑断言 | 本轮没有重复执行整个 Issue #4 浏览器套件 |

业务单元测试实际执行的类为 DirectConversationServiceTest、RelationAllowanceServiceTest、ConversationServiceMessagesTest、ConversationSendServiceTest、GroupChatPermissionServiceTest、TripChatLifecycleServiceTest、TripLifecycleServiceTest、TripExpiryServiceTest、ChatRulesTest。修复/新增后定向通过，不把规则函数测试代替生产服务、数据库或页面验收。额度规则最终统一归属 relation，通过不可变 PairState 提供剩余额度，扣减与摘要不再各自维护额度常量；该归属调整后定向复验 DirectConversationServiceTest、RelationAllowanceServiceTest、ChatRulesTest，共 8 方法通过。工程门禁还新增 `chatAndRelationCannotCreateBusinessDependencyCycles`，限制 chat → trip 和 relation → chat/trip 的 Java 依赖。

实际工程命令为 `mvn -B -o -pl backend spotless:apply`、`mvn -B -o -pl backend test-compile`、`./check.ps1 backend`、`./check.ps1 frontend`。新增测试用 `mvn -B -o -pl backend "-Dtest=<上述受影响类或方法>" test`；集成用 `mvn -B -o -pl backend "-Dit.test=<当前 Ticket 类或受影响方法>" "-Dfailsafe.failIfNoSpecifiedTests=false" failsafe:integration-test failsafe:verify`。每次调用只运行指定方法。Failsafe 会覆盖同类 XML，因此最后一份部分方法报告不能冒充整类报告，本表明确记录了批次。

浏览器通过 CLI 使用相同 playwright.config.mjs 与 issue5.spec.mjs，分别以 `--grep '#8 trip'`、`--grep '#9 '`、`--grep '#10 '` 选择当前 Ticket。环境为隔离 MySQL、JDK 21、Node 22、Edge 和 390×844；每次 runner 自有 Vite，测试后关闭。已审阅 #8 及群聊归档页面截图；桌面断点没有在本轮另行验收。既有 MyTripsView 的 4 条 ESLint warning 未因本轮扩大修改。

两项判定补充：列表排序测试发送前显式推进可控时钟 1 毫秒，避免同时间戳的合法 ID 次序被误判为活动排序错误；接受已过期且已被调度终止的申请，在鉴权后返回 TRIP_EXPIRED，接口文档已明确该组合优先级。没有放宽业务断言，也没有修改已应用迁移。

本轮计划内规则与现有 8 个浏览器场景均有通过记录。#6 联系方式与 #7 拉黑管理/举报全流程未包含在本轮验收；完整限流、发送与退出/取消竞争及更完整的系统提示组合仍按下方扩展覆盖跟进。

### 2026-12-25 首次验收记录（历史失败，后续定向复验替代）

基于 `58222a4` 加当前未提交工作树，Docker 恢复后使用已有编译产物运行指定的三个集成类。本轮未修改 Java / SQL；此前已执行 `clean test-compile`。命令为 `mvn -B -o -pl backend "-Dit.test=DirectConversationIT,ConversationSyncIT,TripGroupConversationIT" "-Dfailsafe.failIfNoSpecifiedTests=false" failsafe:integration-test failsafe:verify`。当前命令环境显式指定 JDK 21、有效 PATH 和本地 Docker named pipe，不修改用户永久环境。

| Ticket / 规则 | 本轮结果 | 证据与未到达断言 |
| --- | --- | --- |
| #8 / I5-01 | 入口与关注幂等方法通过 | 不能推断整个 #8 通过 |
| #8 / I5-02、I5-03 | 并发咨询返回 500；额度耗尽摘要 canSend 仍为 true | 并发方法尚未到达最后额度竞争断言 |
| #9 / I5-06 | 握手初始化、消息字段边界两个方法通过 | 不代表其他权限场景通过 |
| #9 / I5-04 | 提交失败回滚方法通过；同 ID 异内容未返回 IDEMPOTENCY_CONFLICT | 幂等方法后续重验权断言未到达 |
| #9 / I5-05 | 默认最近页失败：返回 seq 1–3，预期 5–7 | 后续续页、补拉与读位断言未到达 |
| #10 / I5-07 | 两个方法在 members 读取时报 ArrayNode 错误 | 接口 §6 要求分页对象，当前 Controller 返回裸数组；不是放宽测试解析的理由 |
| #10 / I5-08 | 退出后历史仍返回 200，应为 404 | 重入历史边界和读位断言未到达 |
| #10 / I5-09、I5-10 | 取消发送返回 NOT_FOUND；自然过期点不能发；不足三人摘要仍可发 | 自然过期 +24 小时归档断言未到达 |
| #10 / I5-11 | 部分方法到达群内发送，但全链路未通过 | 不计作额度隔离及系统事件全部通过 |

集成合计 14 方法：4 通过、7 失败、3 错误、0 跳过。报告位于 `backend/target/failsafe-reports/TEST-com.waygo.{DirectConversationIT,ConversationSyncIT,TripGroupConversationIT}.xml`。数据库失败注入日志属于预期步骤，按方法最终断言判定结果。

首次验收时规则组件 `DirectAllowanceRules`、`GroupChatRules`、`IdempotencyRules` 尚无生产调用（后续已全部接入生产），独立测试通过不代表额度、群权限或幂等功能已交付。后续按 #8 → #9 → #10 逐 Ticket 修复和定向复验；已通过方法不因同类其他方法失败而重复执行，除非改动影响其行为。

浏览器命令 `& ./.cursor/skills/verify-waygo/run.ps1 issue5`：最终 8 场景中 1 通过、7 失败。证据目录为 `target/waygo-verification/275e8da6-f285-4824-8a8e-b370bcd9bdda/`，包含各场景 trace、账号截图与协议附件。

| Ticket | 浏览器最终结果及未验部分 |
| --- | --- |
| #8 | 关注按钮等待超时；页面互关、取消关注及最终额度禁发未验到 |
| #9 | 丢提示后断线重连场景通过；在线接收未显示消息；ACK 重试后余额为 3 而非 4；无权访问被显示为接口未就绪 |
| #10 | 详情页进入群聊入口等待超时，后续退出/重入页面未验到；取消后未显示只读提示；自然过期点消息未成功发送，+24 小时归档页面未验到 |

本轮修复两处测试基础设施错误后才获得上述页面结果：移除 APIResponse 上不存在的 request() 诊断调用；移除与 Playwright Test 自动 trace 重复的手动 tracing.start/stop。未放宽业务断言。首次启动器的绝对类路径参数文件问题通过本轮 target 下相对类路径参数文件绕过，仓库启动脚本仍待单独修正。初始受阻证据保留在 `8692e885-788e-44ce-9afa-b108015ae351`、`c30fa258-d7fe-46fc-86c1-f9c9802f8530` 两个同级目录，不计为业务通过。

结论：#8、#9、#10 均未满足完整交付条件，父 Issue #5 不可关闭。下一轮只复验修复影响的失败/受阻方法和场景；跨模块变更再增加相关通过项的回归。

### 定向复验与证据

由用户在根目录按需选择一条命令。替换集成类和方法名即可定位上表任一用例。修改 Java、Mapper 或资源后使用包含编译和资源复制的生命周期，避免直接调用 Failsafe 目标复用旧产物。

~~~powershell
mvn -B -pl backend "-Dtest=TripChatLifecycleServiceTest" test
mvn -B -pl backend "-Dtest=ArchitectureTest,JavaConventionTest" "-Dit.test=ConversationSyncIT#messageRetriesAreUniqueConcurrentSafeAndReauthorized" verify
~~~

| 观察到的失败 | 先检查 | 复验范围 |
| --- | --- | --- |
| 多个方法在 items 或 summary 读取数组时报错 | 对照接口 §6 检查实际响应、编译产物和测试读取路径 | 先确认列表，再重跑受阻的额度、未读和群聊用例 |
| 同 ID 改内容没有冲突码 | 对照接口 §9 检查请求关联、错误帧、消息条数和余额 | I5-04、I5-03 |
| 退出后仍可读，或取消后历史消失 | 分别核对当次参与资格和群只读状态 | I5-08 至 I5-10，关联 I4-04、I4-05 |
| 截止前后发言结果不符 | 确认测试与业务判断使用同一时钟，按 departure_end 加 24 小时核对前一毫秒、等于和后一毫秒 | I5-10，关联 I4-07 |

以上是历史失败的排查入口。定向运行只证明报告列出的方法，不能代表整个类。记录结果时附上版本、规则编号、命令、通过或失败的方法、未到达的断言和报告路径。E5 的 8 个场景单独留证。

**后续扩展覆盖** 包括发送限流、完整的逐收件人实时可见性矩阵、发送与退出或取消并发，以及全部系统提示的 systemCode。跨账号/方向游标绑定与列表多页排序已新增专门集成测试；当前关系屏蔽同时用于历史、预览、未读与消息提示过滤，完整 D07 仍在 #7 联调验收。已有系统提示断言主要检查存在和数量。#6 接续联系方式卡片，#7 接续 D07 拉黑屏蔽和 D08 举报，联调时回归历史、预览、未读与实时提示的一致性。

## Issue #6 联系方式交换与站内通知

依据 PRD 第 6.2–6.3、8.1–8.2 节，接口设计 §6–7、数据库设计 §4.4。用户路径见 [Issue #6 验收路径](../.cursor/skills/verify-waygo/features/issue6.md)。#11 覆盖通知中心；#12 覆盖联系方式请求、双方独立决定与卡片授权。

| 编号 | Ticket / 规则与验收点 | 单元 | 数据库集成 | 真实 API / 浏览器 |
| --- | --- | --- | --- | --- |
| I6-01 | #11 · 本人通知列表、未读筛选/总数、单条幂等已读、边界批量已读和离线持久化 | `NotificationCenterServiceTest` 覆盖未读筛选绑定、全局未读数和游标账号/筛选绑定；待执行 | `NotificationCenterIT` 覆盖本人隔离、倒序分页、未读总数、单条与边界批量已读、插入失败回滚；待执行 | `issue6.spec.mjs` 覆盖筛选、单条与批量已读、留在通知页及刷新持久化；待执行 |
| I6-02 | #11 · 申请、审核、撤回、成员及行程生命周期事件的收件人和关联业务对象正确 | `NotificationEventServiceTest` 覆盖事件写入顺序与通知刷新提示收件人；待执行 | `NotificationCenterIT` 覆盖申请新建/接受/拒绝/撤回、成员加入/退出、行程更新/取消/过期的收件人及申请关联；待执行 | `issue6.spec.mjs` 覆盖申请创建与行程更新通知展示；成员及终态事件由 API 集成覆盖 |
| I6-03 | #12 · 同行资格、同意/拒绝、双方各自分享一张或明确不分享、完成和提前结束后重开 | 待补独立状态规则；主要业务路径由集成层锁定 | `ContactExchangeIT` 覆盖成员资格、接受/拒绝、独立决定、完成、提前结束、重开及结束与发卡并发；待执行 | `issue12.spec.mjs` 覆盖拒绝、接受及单向分享；待执行 |
| I6-04 | #12 · 卡片定向读取、no-store、撤回/退出/取消/过期/拉黑失效，结束与发卡并发安全 | `TripContactLifecycleServiceTest` 覆盖行程和参与周期失效调用；待执行 | `ContactExchangeIT` 覆盖定向读取、no-store、密文存储、撤回、退出重入、取消、过期、拉黑及并发；待执行 | `issue12.spec.mjs` 覆盖无权读取、撤回和过期后拒读；待执行 |
| I6-05 | #12 · 请求/卡片通知收件人正确（含不分享与完成），通知和实时提示不包含联系方式值或受保护正文 | 待补独立状态规则；事件通过服务与集成层断言 | `ContactExchangeIT` 覆盖创建/接受/拒绝/跳过/分享/撤回/关闭/完成通知与敏感内容隔离；待执行 | `issue12.spec.mjs` 验证请求和卡片页面反馈；通知内容及收件人由集成测试覆盖 |

**#11 定向回归关系** I6-02 与 I3-02、I3-05 的申请审核/撤回，I4-04、I4-05、I4-07 的取消/退出/过期，以及 I4-03 的行程更新相关。上述旧规则已有覆盖不代表 I6-02 通知收件人断言通过。当前执行证据见下方定向复验记录；通过范围限于现有用例断言，不代表未覆盖规则已验收。

**#12 定向回归关系** I6-04 与 I4-04、I4-05、I4-07 及 I5-08、I5-10 的退出、取消、过期和参与周期边界相关；I6-03 与 I5-03、I5-04 的私信额度隔离和幂等边界相关。当前执行证据见下方定向复验记录；通过范围限于现有用例断言，不代表未覆盖规则已验收。

开始每个 Ticket 时补充该 Ticket 的单测、集成和浏览器覆盖、精确运行入口及回归关系。业务验收按仓库验证边界由用户执行，未运行时保留待验状态。

## 共享基础测试与证据

- ArchitectureTest、JavaConventionTest 属于自动工程门禁，不计入业务规则覆盖。
- HealthControllerTest 直接调用 Controller 检查 UP，不是 HTTP 或完整应用就绪测试。
- MigrationIT 有空库安装和 V1 升级测试，验证若干 schema / 初始记录，不等于各 Issue 的数据库业务集成测试。
- Maven 报告位于 backend/target/surefire-reports/ 和 backend/target/failsafe-reports/。端到端证据位于 target/waygo-verification/，均不提交。
- 旧版本的通过记录仅供追溯。每次验收报告记录提交或工作树版本、命令、环境、结果和证据路径。

## 维护规则

新增规则沿用 `I<父 Issue>-<序号>`，保留原编号。每行写清需求出处、触发条件、可观察结果、已有测试与待补边界。需求变化时同步修改文档、测试和实现。保留有效回归，合并重复断言，删除已废弃规则的测试。延期项记录原因和恢复条件。公共环境与清理步骤统一维护在 [verify-waygo](../.cursor/skills/verify-waygo/SKILL.md)。


### #12 实现缺陷定向复验（2026-12-26）

修复读卡状态 Integer/Long 比较错误，补齐 `GET /trips/{id}/members` 的发布者/当前成员权限、分页、账号绑定游标和拉黑昵称隐藏。新增成员权限与分页断言，浏览器成功提示定位限定文案以避免与加载状态冲突。

- I6-03、I6-04、I6-05：`ContactExchangeIT` 全组 5/5 通过。命令：`mvn -B -pl backend -Dapi.version=1.44 -Dtest=ContactExchangeIT test`（先清除当前进程 PATH 中的 Unicode 格式控制字符）。日志：`target/issue12-fixed-it.log`。
- I6-03、I6-04：`run.ps1 issue12` 两条浏览器路径 2/2 通过。证据：`target/waygo-verification/1cb39888-683e-4c36-a2ad-dcd7e47bd1f7/`；日志：`target/issue12-fixed-browser-rerun.log`。
- 后端工程门禁：`./check.ps1 backend` 通过，日志：`target/issue12-fixed-engineering.log`。`git diff --check` 通过。
- 此轮未重新执行生命周期单元和 MigrationIT；未覆盖的独立状态规则、私信 CARD 接入及幂等边界不因本轮通过而视为已验证。


### #11 定向复验（2026-12-26）

按用户要求执行 I6-01、I6-02 现有测试，本轮未改实现或测试断言。

- `NotificationCenterServiceTest` 2/2、`NotificationEventServiceTest` 2/2、`NotificationCenterIT` 7/7 全部通过，无失败、错误或跳过。命令：`mvn -B -pl backend -Dapi.version=1.44 -Dtest=NotificationCenterServiceTest,NotificationEventServiceTest,NotificationCenterIT test`，执行前清除当前进程 PATH 的 Unicode 格式控制字符。日志：`target/issue11-tests.log`。
- `run.ps1 issue6` 浏览器用例 1/1 通过，覆盖通知列表、未读筛选、单条和边界批量已读、刷新持久化。日志：`target/issue11-browser-tests.log`；截图与 Trace：`target/waygo-verification/9fd17cb6-e063-43c7-b508-b38d07b489a2/`。
- 本轮未运行 #3、#4 全量关联回归；通过范围仅限以上现有用例。
