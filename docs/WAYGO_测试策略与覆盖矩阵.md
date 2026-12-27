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

## 本轮产品体验优化（用户确认的十项方案）

详细范围和工程结果见 [实施记录](WAYGO_产品体验优化实施记录.md)。以下均沿用现有接口和后端规则；浏览器新增/更新断言已纳入 Git，但本轮未执行，不能据工程构建推断业务通过。

| 规则 | 设计依据与实现范围 | 现有覆盖与本轮断言 | 待验边界与关联回归 |
| --- | --- | --- | --- |
| UX-01 | 用户确认、地点接口 §4；发布/发现共用 250ms 联想，保留库 ID 和自定义文字 | `issue17.spec.mjs` 键盘选择/文字修改；已有地点持久化 IT 不变 | 中文输入法、分页、乱序/失败、禁用地点；Issue #2/#17 |
| UX-02 | 用户确认；上海时区三天快捷日期，日期/方式即时查询 | E5 `UX-02` 查 URL 参数与可取消选中 | 跨午夜、浏览器前进后退、时段校验；Issue #2 |
| UX-03 | PRD §6/§7 可见性；前端聚合已有资料/行程 API，受限对象回退中性文字 | E5 `#8 trip` 双方昵称，E12 改为按交换对象/状态定位 | 长姓名头像、历史群路线不可见、拉黑后不展示身份；I5/I7 |
| UX-04 | 用户确认、UI 反馈规范；成功 Toast、错误就地，结果在列表/状态可复核 | E2 草稿断言定位全局提示并检查无顶部成功段落，E12 继续确认成功结果 | 弹窗焦点、连续同文案、关闭提示、超时及结果持久化；Issue #2–#6 |
| UX-05 | 用户确认；列表复用三张真实卡片结构，详情骨架、刷新保留旧内容 | E5 `UX-05/06` 控制请求完成，检查骨架和 inert | 320/390/768/1440、慢网/错误/刷新、布局偏移需实测；Issue #2 |
| UX-06 | 用户确认；primary/danger 确认分级，不改变写接口和幂等 | E5 `UX-05/06` 检查取消危险样式和返回不写入；原申请/生命周期断言保留 | 删除草稿、退出、拉黑、卡片撤回、忙碌 Esc；Issue #2–#7 |
| UX-07 | PRD 未读独立；跨页聚合全部会话未读，铃铛只用通知总数 | E5 `UX-07/08` 检查跨页私信角标、通知不增长、读回清零 | 超过一页会话、并发已读/新消息、通知已读；I5/I6 |
| UX-08 | 现有 WS 协议；单连接、退避/联网重连、补拉与退出清理 | E5 `UX-07/08` 路由往返 init 次数，`#9` 自动重连与原 ACK 幂等断言 | 网络切换、1008 撤销、乱序、旧会话响应、卡片隐藏；I5/I7 |
| UX-09 | 用户确认、前端性能规范；所有页面懒加载，Vant 仅 Icon 与依赖样式 | 工程类型/构建；产物体积记录，所有页面编译 | 首屏网络指标与移动端图标、懒加载失败恢复，用户按需视觉验收 |
| UX-10 | 用户确认、PRD 权限可见性；CSS 按顺序拆分，内存缓存会话/黑名单/公开身份 | CSS token 与顺序对比，E5 `UX-10` 名片/会话共享缓存，403/404 清列表 | 账号切换、关系/重连失效、TTL、离线、全断点；I5/I7/UX-03 |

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
| I1-05R | **用户确认的资料导航** · 行程详情/会话/我的行程/我的资料进入公开名片后返回原入口并保留参数，刷新不丢来源；直接访问及非法来源回大厅；手机与页面返回一致 | 无新增后端规则 | 沿用公开资料 API | E5 `#8 public profile returns` 已补未执行；覆盖行程、刷新、手机/页面返回、会话、本人入口和非法来源。审核参数恢复、桌面视觉待验；关联 I5-01P、I3-10 |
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
| I5-01P | PRD §6.1、现有关注接口与用户确认：公开名片支持关注/取消，与会话状态一致；本人隐藏入口，加载禁用、失败反馈及重试，切换名片拒收旧结果 | 沿用服务规则，前端切换请求竞态待验 | 沿用 I5-01，不新增接口 | `#8 public profile` 两用例已补，未执行；覆盖持久化、名片与会话往返、本人隐藏、读写失败。切换名片竞态与拉黑刷新待验；关联回归 `#8 trip` 与 I7-02/03 |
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


## #13 需求确认与待补覆盖

依据 PRD §7.1、接口设计的 #13 补充及数据库 §4.3。以下为已确认预期，测试尚待编写，未执行验收。按整个 Ticket 补齐测试后实施。

| 规则 | 已确认行为 | 单元 / 数据库集成 / 浏览器覆盖 | 关联回归 |
| --- | --- | --- | --- |
| I7-01 | 本人黑名单分页隔离、资料/私信入口、解除入口，禁止拉黑自己，重复设置安全，双向交错拉黑全部解除才解除限制 | 待补 / 待补 / 待补 | #1 资料、#8 关系 |
| I7-02 | 拉黑原子终止关注、待审申请和联系方式授权，解除不恢复，也不重置消息额度 | 待补 / 待补事务与并发 / 待补 | #3 申请、#8 额度、#12 卡片 |
| I7-03 | 公开资料和行程隐藏，已确认同行保留必要摘要、通知与本人操作，不展开昵称头像和社交入口 | 待补 / 待补 / 待补 | #2 发现、#4 生命周期、#11 通知 |
| I7-04 | 既有私信入口和有权读取的文字历史可读，分页/预览/未读/读位继续正确，禁止发送，卡片拒读，举报与本人解除入口保留 | 待补 / 待补 / 待补 | #9 同步、#12 卡片、#14 举报 |
| I7-05 | 群中双方文字在历史/预览/未读/实时提示一致屏蔽，第三人和系统提示正常，解除后仍隐藏发送时受限消息 | 待补 / 待补并发与交错解除 / 待补 | #10 群生命周期、#14 证据可见性 |

#12 的私信 CARD 接入、写入幂等及独立状态规则仍归 #12 补齐，不因 #13 拉黑联动或此前有限用例通过而标记完成。


### #13 测试资产编写

新增 `BlockRelationServiceTest` 两个单元用例，覆盖隐藏关系及无效用户对无副作用。新增 `BlockVisibilityIT` 六个真实 API/数据库用例，覆盖 I7-01 黑名单分页与隔离、I7-02 待审终止与卡片密文删除、I7-03 当前同行保留、I7-04 旧私信与读位及额度、I7-05 三人群历史/预览/未读与解除后的永久屏蔽，另有并发拉黑/发送和失败注入回滚。

新增 `issue13.spec.mjs` 两个浏览器场景，覆盖私信更多菜单拉黑、历史可读、发送禁用、黑名单解除和刷新持久化，以及资料入口拉黑、三人群消息可见性与我的行程退出入口。运行入口为 `run.ps1 issue13`，复用公共隔离环境，独立 API 变量 `WAYGO_ISSUE13_API`。

业务用例未执行。后续仍需扩展完整逐收件人实时提示、申请审核/发卡竞争、必要摘要全部字段及系统通知精确事件断言，举报实际提交流程在 #14 接续。现有测试编译通过不能视为 #13 实现或验收通过。


#13 定向命令（业务测试本轮未执行）

```powershell
mvn -B -pl backend -Dapi.version=1.44 -Dtest=BlockRelationServiceTest,BlockVisibilityIT test
& ./.cursor/skills/verify-waygo/run.ps1 issue13
```

工程验证使用 `./check.ps1 backend`，编译全部测试并仅执行架构与编码规范检查。另执行新浏览器文件及配置的 `node --check`、runner PowerShell 语法解析及 `git diff --check`。工程日志保存于 `target/issue13-engineering-final.log`。


### #13 实现与工程交付

已实现拉黑/解除和本人黑名单 API、按建立拉黑的历史 ID 倒序游标分页、同事务结束关注/待审申请/交换授权并删除卡片密文。关系模块通过 `BlockEffect` 公共事务参与接口协调各模块，不依赖聊天或行程实现；先按用户编号锁日程，再按行程编号锁相关行程，最后锁用户对。联系方式写操作按行程、用户对、请求、卡片顺序复核，申请创建在日程锁后复核拉黑。

私信保留列表、历史与已读，仅发送和新建受限；群发送同事务保存逐收件人永久屏蔽，历史、预览、未读与实时提示复用可见性判断。原有公开资料/行程过滤与本人必要行程摘要继续生效。前端提供资料/私信更多菜单和 `/profile/blocks` 黑名单，消息界面关系变化后刷新，联系方式面板在关系/授权提示、失联和页面隐藏时清除已展开的明文并拒收旧读取结果。

| 规则 | 当前测试资产 | 本轮执行状态 |
| --- | --- | --- |
| I7-01 | BlockRelationServiceTest 及 BlockVisibilityIT 黑名单/重复/账号隔离/交错解除，issue13 浏览器拉黑及黑名单入口 | 业务未执行 |
| I7-02 | BlockVisibilityIT 待审与卡片撤权、跨模块失败回滚、拉黑/发送竞争；TripContactLifecycleServiceTest 新增用户对失效单元 | 业务未执行 |
| I7-03 | BlockVisibilityIT 成员关系脱敏与本人行程、系统退出提示；issue13 必要安排入口 | 业务未执行 |
| I7-04 | BlockVisibilityIT 历史、已读、额度；DirectConversationServiceTest 新增已拉黑摘要与读权限单元；issue13 双方禁发与历史读取 | 业务未执行 |
| I7-05 | BlockVisibilityIT 历史/预览/未读、实时收件资格、发送期间永久屏蔽及系统事件；issue13 三成员页面场景 | 业务未执行 |

BlockRelationServiceTest 现有 5 个单元用例，BlockVisibilityIT 现有 6 个集成用例，issue13 浏览器现有 2 个场景。完整网络投递竞争、审核/发卡竞争及更完整必要摘要字段组合仍需定向验收补充，#14 的举报提交流程另行验收。

本轮仅执行工程检查和使用拦截数据的视觉自查，未执行上述业务单元、数据库集成或真实浏览器验收。前端黑名单、解除确认和已拉黑会话在 320/390/768/1440px 生成视觉证据，已审阅 320px 会话和 390px 列表/确认弹窗。证据在 `target/issue13-visual/`，其拦截数据不证明 API 行为通过。

关联回归范围为 #1 资料与准入、#3 申请、#4 必要同行与退出、#8 额度、#9 历史与读位、#10 群生命周期、#11 必要通知及 #12 交换失效。本轮未运行这些业务回归。


#13 本轮工程结果

- `./check.ps1 backend` 通过，包含全部测试源码编译和架构/编码规范检查，日志 `target/issue13-backend-final.log`。
- `./check.ps1 frontend` 通过，包含 ESLint、TypeScript 和生产构建，日志 `target/issue13-frontend-final.log`。已有 MyTripsView 模板样式警告仍保留，不影响本轮门禁。
- 全部 Mapper XML 语法解析及 `git diff --check` 通过。
- `target/issue13-visual.log` 记录使用拦截数据的视觉自查，无真实 API 业务验收。未执行 I7-01 至 I7-05 的业务用例。


## #14–#17 已确认需求与覆盖计划

依据 [已确认需求清单](WAYGO_Issue7_剩余Ticket需求确认.md)、PRD Issue #7 补充、接口 #14–#17 补充及数据库持久化补充。用户已整体确认，以下各规则的业务测试源码和浏览器场景均待对应 Ticket 编写，本轮未实现、未运行。

| 规则 | Ticket 与验收范围 | 单元 | 数据库集成 | 浏览器 | 关联回归 |
| --- | --- | --- | --- | --- | --- |
| I7-06 | #14 目标资格、原因码点、本人拒绝、旧私信可举报及群屏蔽/加入/退出边界 | 待补 | 待补 | 待补 | #9/#10/#13 |
| I7-07 | #14 最小证据快照、TEXT 上下文、卡片排除、目标变化/清理后证据独立、失败回滚 | 待补 | 待补 | 待补 | #12/#13 |
| I7-08 | #14 幂等重放/冲突、不同键重复举报、本人分页筛选/独立详情与通知深链、公开字段白名单 | 待补 | 待补 | 待补 | #1/#11 |
| I7-09 | #15 队列权限/摘要、候选处理人、单人分派、重复/改派/关闭边界及旧授权撤销 | 待补 | 待补并发 | 待补 | #14 |
| I7-10 | #15 PENDING→PROCESSING→CLOSED、公开/内部隔离、START/CLOSE 通知、审计/通知失败回滚及幂等 | 待补 | 待补并发 | 待补 | #11/#14 |
| I7-11 | #16 用户权限、停用/恢复理由、禁本人/最后管理者、重复/并发停用、会话连接撤销与卡片永久失效 | 待补 | 待补并发 | 待补 | #1/#8/#12 |
| I7-12 | #16 停用后公开隐藏/待审禁受理/必要同行保留，管理取消权限、精确过期、全部生命周期/审计回滚 | 待补 | 待补并发 | 待补 | #2/#3/#4/#10/#11/#13 |
| I7-13 | #17 地点权限、规范化唯一、停用/恢复、草稿发布重校验、既有快照与原子改名启停审计 | PlaceRulesTest，已写未运行 | PlaceAndStatisticsIT 权限/K/回滚/竞争/游标/快照，已写未运行 | issue17 地点维护与表单选择，已写未运行 | #2 |
| I7-14 | #17 operator 权限、日期首尾/时区/非法范围、八项公式、偶数中位数/重入去重/历史状态/空样本 | PilotStatisticsRulesTest/ServiceTest、PermissionServiceTest，已写未运行 | PlaceAndStatisticsIT 历史/空集/时区/权限/白名单，已写未运行 | issue17 日期/无样本/撤权，已写未运行 | #2/#3/#4/#14 |
| I7-15 | #14/#17 首次直接行程举报事实、重复去重、案件清理独立、历史回填覆盖范围和事务回滚 | 待补 | 待补 | 待补 | #14/#17 |

实施保持 #14 → #15 → #16 → #17 逐 Ticket 推进。确认全部需求不表示业务测试获准自动运行，执行边界仍遵循根 AGENTS.md。#13 原有业务待验状态保持独立。

### #14 测试编写进度

新增 `ReportSubmissionIT` 七个真实 API/数据库契约用例，尚未执行。复用 `Issue5IntegrationSupport` 的隔离数据库、账号、行程和消息夹具，仅增加显式指定幂等键的写请求重载，原有调用仍使用随机键。

| 规则 | 已编写的数据库集成断言 | 待补覆盖 |
| --- | --- | --- |
| I7-06 | 原因空白/1001 码点拒绝、1000 个补充平面字符成功、FEEDBACK 目标形状、本人账号/行程/消息拒绝、隐藏账号/不存在行程、旧私信可举报、入群前/隐藏/退出后的群文字拒绝、SYSTEM 拒绝 | CARD 目标、用户/行程更多状态、业务单元及浏览器 |
| I7-07 | 消息前后各两条最近 TEXT、本人文字可作上下文、群上下文不带越权文字、普通文字手机号不自动删改、原消息删除后快照保留、证据写入失败回滚案件 | 真实 CARD 混排排除、用户/行程快照白名单与变更后保持、并发可见性变化 |
| I7-08 | 同键重放/冲突、不同键同目标、本人列表 ID 倒序分页/筛选、跨账号及跨筛选游标拒绝、独立详情、公开字段严格白名单、非法分页 | 并发同键、通知深链浏览器场景 |
| I7-15 | 证据失败时统计事实不落库、同键可重试、重复行程举报不重复事实、删除案件及证据后事实保留 | 存量回填与历史覆盖起点在 #17 接续 |

这些测试面向确认后的完整接口和数据库契约，包含尚待实现的 `public_result`、`updated_at` 和 `trip_report_fact`，不能把测试源码编译成功记为接口或数据库验收通过。#14 仍在编写测试阶段，未开始 #15。

用户按需定向执行（需要 Docker）：

```powershell
mvn -B -pl backend -Dapi.version=1.44 -Dtest=ReportSubmissionIT test
```

新增 `issue14.spec.mjs` 三个浏览器场景，独立入口 `run.ps1 issue14`，API 变量 `WAYGO_ISSUE14_API`，复用公共隔离环境。覆盖账号/行程上下文、无目标反馈、成功提示及刷新详情、账号隔离、键盘举报旧私信文字，以及群可见举报/隐藏和退出拒绝。场景未执行；后端与消息举报按钮尚待实现，加载/失败恢复和通知深链等边界仍待补。

已执行 `./check.ps1 backend`，全部测试源码编译及架构/编码规范检查通过，日志 `target/issue14-tests-engineering.log`。`node --check` 检查新浏览器文件及配置、PowerShell runner 语法解析和 `git diff --check` 通过。业务单元、数据库集成和浏览器验收均未运行。

### #14 实现与工程交付

已接入 POST `/reports`、GET `/me/reports`、GET `/me/reports/{id}`。举报原因按 Unicode 码点校验并去除首尾空白；FEEDBACK 必须省略目标，其余为正整数字符串。账号/行程通过所属模块公开 Service 校验当前访问资格和最小投影，消息通过聊天模块 MessageReportService 提取当前可见 TEXT，SYSTEM/CARD 不作目标且不进入上下文。旧私信保留举报资格，群使用既有成员起始序号、当前拉黑和永久隐藏判定。

创建在同一事务保存案件、独立快照、直接行程举报统计事实及公开幂等响应。使用 request_idempotency 的唯一键串行同键并发，成功重放不再次读取目标。列表按 ID 倒序，游标绑定账号、状态和页长；列表与独立详情使用相同公开 DTO，查询不读取原因或证据。V7 新迁移已编写但未执行，独立 trip_report_fact 不引用案件和举报人，存量只回填仍存在的直接行程举报，可靠覆盖起点记录迁移时刻。

前端沿用已有举报表单、账号和行程入口，新增他人 TEXT 的原生按钮「举报这条消息」，支持键盘 Enter。本人行程隐藏举报入口。通知/列表选择使用独立详情接口，详情不依赖当前列表页；提供刷新进度、独立详情错误重试、列表更新反馈。原因按码点计数，失败保留输入和幂等键，相同内容可重试。

| 规则 | 当前测试资产 | 执行状态及剩余边界 |
| --- | --- | --- |
| I7-06 | ReportRulesTest 两个单元、MessageReportServiceTest 三个单元、ReportServiceTest 三个单元；ReportSubmissionIT 目标形状/本人目标/可见性；issue14 三个浏览器场景 | 业务未运行；并发可见性变化和全部账号状态组合仍待真实验收 |
| I7-07 | 最近 TEXT/本人上下文单元、旧文字留存、群越权排除、历史 CARD 混排排除、用户/行程快照白名单及变更/删消息后保留、证据故障回滚 | 业务未运行；历史 CARD 用例通过 SQL 准备当前 UI 不再新建的合法历史行，仍通过真实 API 提交举报 |
| I7-08 | 同键重放/冲突/并发、不同键同目标、原目标失权后的重放、本人倒序分页/筛选/详情/公开白名单、跨账号/跨筛选游标拒绝、浏览器独立详情与账号隔离 | 业务未运行；管理员状态通知在 #15 接续，真实网络失败恢复和更长分页深链组合待验 |
| I7-15 | 证据失败无案件/事实、重试成功、重复事实去重、清理案件后事实仍存在 | 业务未运行；V7 回填尚未在数据库执行，统计展示在 #17 接续 |

当前共八个单元用例、十个数据库集成用例、三个浏览器场景。实现前后的契约保持一致，未为当前代码降低断言。

已执行工程检查：`./check.ps1 backend`（日志 `target/issue14-backend-final.log`）、`./check.ps1 frontend`（日志 `target/issue14-frontend-final.log`）、Mapper XML 解析、浏览器脚本/runner 语法及 `git diff --check`。工程检查仅执行架构与编码规范，不执行业务单元、数据库集成或浏览器验收。迁移和业务用例均未运行，不能据此宣称 #14 业务验收通过。

界面使用拦截数据在 320/390/768/1440px 自查独立详情（列表为空）、1000 个补充平面字符、失败输入保持和键盘消息入口，无横向溢出；已审阅 320px 详情、390px 消息和1440px失败表单。基线、截图及脚本在 `target/issue14-visual/`、`target/issue14-visual.mjs`，日志 `target/issue14-visual.log`。未检查真实移动设备或屏幕阅读器。

用户按需定向命令：

```powershell
mvn -B -pl backend -Dapi.version=1.44 -Dtest=ReportRulesTest,ReportServiceTest,MessageReportServiceTest,ReportSubmissionIT test
& ./.cursor/skills/verify-waygo/run.ps1 issue14
```

关联回归为 #1 资料/会话、#9 私信历史和读位、#10 群资格及成员起始序号、#11 通知深链、#12 卡片隐私和 #13 拉黑永久屏蔽。本轮未执行这些业务回归。#15–#17 保持后续 Ticket，不把其未实现功能记为 #14 通过。

### #15 测试编写进度

已通过 GitHub CLI 核对远端 #15，继续采用已确认 I7-09/I7-10。新增 `ReportAdministrationIT` 六个真实 API/数据库契约测试，尚未执行，不表示管理接口已经实现。

| 规则 | 已编写资产 | 待补或待实现 |
| --- | --- | --- |
| I7-09 | 普通用户拒绝、队列/分派/处理权限分离、队列摘要严格白名单、候选处理人字段及升序分页、状态/未分派/指定处理人筛选、非法组合和游标、合法分派/重复无重复记录/改派撤权 | 全部管理 API 和 UI 待实现；停用候选、跨账号候选游标、完整筛选边界待补 |
| I7-10 | 当前处理人查看原因和证据访问记录、PENDING→PROCESSING→CLOSED、新键非法重复流转、同键重放/冲突、内部与公开隔离、START/CLOSE 两次安全通知、关闭拒绝改派、审计故障和通知故障回滚、改派与 START 竞争 | 管理 API/UI、状态通知公共 Service 与持久化迁移待实现；业务单元、浏览器和更多并发组合待补 |

测试采用真实 HTTP 和持久化断言，权限通过测试专用角色准备，未新增角色编辑业务接口。故障注入触发器在 finally 清理。#14 原有契约保留不放宽。真实通知入口是 `/notifications`。

已执行 `mvn -B -pl backend spotless:apply test-compile -DskipTests`，仅格式与测试源码编译，日志 `target/issue15-tests-compile.log`。未运行上述业务测试，也未运行集成、浏览器或完整 Maven 测试套件。#15 尚在测试阶段，未推进 #16。

用户后续按需定向命令：

```powershell
mvn -B -pl backend -Dapi.version=1.44 -Dtest=ReportAdministrationIT test
```

实现前核对发现当前 `/me` 固定返回空角色/权限，管理页面上线前需要通过 identity 公开权限边界接入真实投影；管理接口仍须逐请求验权，不能依赖页面显示。现有通知 Service 尚无 report 专用投递方法，#15 需要扩展公共边界，不能越模块访问事件 Mapper。

### #15 后端实现进度

已接入五类管理 API：队列、候选处理人、分派、详情和处理动作。identity 新增 PermissionService，每次从正常账号的角色授权读取权限；`/me` 使用同源角色/权限投影，未提供角色编辑功能。operations 经公开 Service 验权和投递举报通知，不跨模块访问 Mapper。

队列只投影摘要字段，绑定账号/状态/分派筛选和页长的游标；候选正常处理人按 ID 升序。分派、改派、详情证据访问与 START/CLOSE 都锁案件行后检查当前处理人。重复同人分派不新增记录；关闭拒绝改派。证据响应前先写处理记录及管理审计，失败不查询证据。START/CLOSE 在同一事务保存状态、内部/公开分离的记录、最小审计摘要、REPORT_UPDATED 通知和幂等响应；重试仍先校验当前授权，改派后原处理人不能通过旧键重放获取信息。

新增 V8 `report_case_management` 迁移，report_access 增 report_id 唯一约束，历史 note 改名 internal_note 并独立 public_result/assignee_id；admin_audit 增 reason/change_summary。若历史存在多个当前授权，唯一约束使迁移失败，须由部署人员确认后处理，不静默删除。V8 本轮未执行。

新增 PermissionServiceTest 一个单元、ReportAdminServiceTest 四个单元及 NotificationEventServiceTest 一个举报通知单元；ReportAdministrationIT 仍为六个集成用例，增加真实 `/me` 权限投影断言。业务测试未执行。当前仅后端实现，#15 管理页面、浏览器入口和更完整字段/边界用例仍待补，不能视作 #15 完成。#16/#17 尚未开始。

#15 本轮工程结果：`./check.ps1 backend` 通过（`target/issue15-backend.log`，126 个生产源码、36 个测试源码编译及 8 个架构/编码门禁用例；非业务验收）。最后补充的通知及权限投影测试已重新执行格式和 test-compile（`target/issue15-final-test-compile.log`）。Mapper XML 解析和 `git diff --check` 通过，只有已有换行转换提示。未修改管理前端，未执行任何业务单元/数据库/浏览器验收，V8 未执行。

### #15 管理页面与验收资产交付

管理页 `/admin/reports` 已接入现有 Web 路由，个人资料只对有任一案件管理权限者显示入口；Profile 类型使用后端真实 roles/permissions。队列状态/分派筛选、加载与分页、候选处理人分页、分派/改派、主动读取证据、快照与时间线、内部备注和公开结案结果均已接入。只有处理权限者也可手工输入已分派案件编号，不依赖队列权限。选择案件后焦点移至工作区标题，减少窄屏和键盘寻找成本。页面失权、切换账号/案件、隐藏或卸载时清除证据和备注，过期异步响应不重新显示敏感内容；读取和失败重试仍由后端再次鉴权。

通知页新增明确的「查看案件 #编号」链接，跳转独立本人详情；原单条已读行为仍停留通知页，符合 #11 已确认行为。

新增 `issue15.spec.mjs` 两个浏览器场景和 `run.ps1 issue15` 入口，API 变量 `WAYGO_ISSUE15_API`，覆盖普通账号拒绝、个人资料管理入口、仅队列/分派不读证据、改派撤权、功能权限撤销、主动读取审计、开始/结案与两次通知、公开结果深链和刷新、内部备注不进入举报人页面。测试复用公共临时库及账号夹具；测试类路径 Issue5TestApplication 增令牌保护的回环 POST `/report-permissions`，只准备三类案件权限并支持撤销，不在生产包内、不提供线上角色编辑。仍须启动公共隔离栈，不接外部或开发数据库。

| 规则 | 当前资产与执行状态 |
| --- | --- |
| I7-09 | 六个 ReportAdministrationIT 中的权限/分派/筛选/竞争断言、PermissionServiceTest、ReportAdminServiceTest、issue15 第一个场景。源码已接入，业务未运行 |
| I7-10 | 同组集成中的状态/幂等/审计/通知回滚、处理 Service 单元、通知单元、issue15 第二个场景。源码已接入，业务未运行 |

已执行 `./check.ps1 frontend`（ESLint、类型和构建，`target/issue15-frontend-final.log`）；测试类路径新增夹具执行 `mvn -B -pl backend spotless:apply test-compile -DskipTests`（`target/issue15-ui-fixtures-compile.log`）通过。后端生产代码工程门禁沿用本 Ticket 已通过的 `target/issue15-backend.log`，本次只新增测试启动夹具。浏览器脚本/配置的 `node --check`、runner PowerShell 语法及 `git diff --check` 通过。未运行业务单元、数据库集成、真实浏览器验收或 V8 迁移。

模拟界面在 320/390/768/1440px 检查队列、长文字证据、仅分派/无权限、失权清除和超长结果焦点，无横向溢出。证据 `target/issue15-visual/`，最终日志 `target/issue15-visual-final.log`。截图助手在加入 reduced-motion/滚动重定位后的中间重跑遇到 Playwright 稳定性超时，记录保留于 `target/issue15-visual.log`；恢复原截图流程后的最终模拟自查通过。没有修改生产动效规则，也不把模拟结果作为业务验收。

已审阅 320px 证据及1440px队列，按 oil-ui 新界面要求做独立只读复核，评分 8/10、无已确认阻断问题。已落实选案后聚焦工作区和字段关联错误描述；桌面筛选区留白仍可优化。全页截图中的固定底部导航停留在原视口位置，不能据此判定中部控件永久被遮挡；真实软键盘/屏幕阅读器和设备仍待验。

#15 目前为“实现与测试资产已接入，业务待验”；未宣称业务通过。更多并发权限变化、完整字段非法组合和真实失败恢复仍需按需扩展验收。后续按顺序进入 #16，再处理 #17。

```powershell
mvn -B -pl backend -Dapi.version=1.44 -Dtest=PermissionServiceTest,ReportAdminServiceTest,NotificationEventServiceTest,ReportAdministrationIT test
& ./.cursor/skills/verify-waygo/run.ps1 issue15
```

### #16 测试与验证规则进度

已用 GitHub CLI 读取 #16「管理员账号与行程管理」，按已确认需求进入 I7-11/I7-12。新增 AccountAndTripModerationIT 十三个 API/数据库契约用例及独立 LastActiveManagerIT 一个并发用例，均未执行。独立数据库避免其他测试准备的管理者影响最后管理者不变量。

| 规则 | 新增测试断言 | 仍待推进 |
| --- | --- | --- |
| I7-11 | 各管理端点独立权限、用户摘要字段白名单、编号/状态/分页与游标绑定、理由/本人停用拒绝、停用关闭既有 WebSocket 和会话、拒绝登录、同键重放/冲突及同态新键不重复审计、恢复须重新登录、原拉黑和私信额度保持、联系方式密文删除且不复活、关闭交换历史卡片与新待定请求清理、延迟清理时逐次读卡复核账号、审计失败回滚、两个管理者并发互停至多一个成功 | 账号管理 Service/API、锁与撤权实现、浏览器路径和更完整并发读卡/发卡组合 |
| I7-12 | TRIP_MANAGE 独立拒绝、管理行程摘要白名单及发布者筛选、暂停/取消/精确自然过期、停用发布者公开隐藏但管理可查/必要安排与成员退出保留、停用申请人待审保留且禁止受理/恢复后重校验、管理取消全生命周期/逐收件人通知无内部理由/幂等、审计失败回滚、停用/接受及取消/接受竞争 | 公共生命周期复用实现、账号状态读写边界与浏览器验收；更多会话握手和业务写入竞争待扩展 |

另新增 ModerationRulesTest 两个单元用例及 ModerationRules 校验类，覆盖 ACTIVE/DISABLED、Unicode 空白修剪、1000 个补充平面字符、1001 拒绝、理由类型及取消必须为字面布尔 true，避免字符串/数字真值被强制转换。校验类尚未接入未实现的 #16 API，不能据此宣称 #16 功能完成。

停用申请人导致的接受资格变化按通用 409 STATE_CHANGED；已取消导致的申请状态变化也严格断言 STATE_CHANGED，自然过期仍遵循 #3 的 TRIP_EXPIRED。管理取消终态和到期采用本 Ticket 的 STATE_CHANGED。数据库审计按 USER/TRIP 逻辑对象记录编号、操作者及必要理由，不放联系方式或完整请求体。

测试只复用公开 API 驱动主要业务，SQL 用于权限夹具、检查持久化、精确过期、延迟清理模拟及审计故障注入。原有 MyTrips 必要摘要使用 originText 等既定扁平字段，未修改为不兼容结构。触发器均在 finally 清理。

已执行格式和测试源码编译：`mvn -B -pl backend spotless:apply test-compile -DskipTests`，日志 `target/issue16-tests-compile.log`。适用后端工程门禁日志 `target/issue16-tests-engineering.log`。业务单元/数据库集成/浏览器场景未运行，V9（账号停用卡片原因约束）尚未编写，#16 仍在测试及校验类阶段。#17 尚未开始。

用户后续按需定向命令（数据库用例需要 Docker）：

```powershell
mvn -B -pl backend -Dapi.version=1.44 -Dtest=ModerationRulesTest,AccountAndTripModerationIT,LastActiveManagerIT test
```

关联回归 #1 认证/会话、#3 审核、#4 必要同行/退出/取消、#8 额度、#9/#10 实时连接和群生命周期、#11 通知及 #12 联系方式。尚未执行关联业务回归，#16 的独立浏览器入口待实现时补齐。

#16 本轮工程结果：`./check.ps1 backend` 已通过，日志 `target/issue16-tests-engineering.log`，包含全部生产/测试源码编译及架构/编码门禁（非业务验收）。最后补充的暂停取消、停用发布者管理可查及竞争错误码断言经 `mvn -B -pl backend spotless:apply test-compile -DskipTests` 复编译，日志 `target/issue16-tests-final-compile.log`。`git diff --check` 通过，仅已有换行转换提示。业务用例均未运行。

实现前的代码核对结果：登录和公开资料已有账号状态过滤；行程公开查询、关系对象资格、卡片读取及已建立 WebSocket 的逐次操作仍需补账号状态边界。当前正常取消流程可提取复用，管理员不能伪装成发布者调用接口；需通过 trip 公共 Service 执行同一生命周期并由管理事务写入审计与幂等。最后管理者的并发串行化和撤权提交后实时连接关闭必须由后续实现落实，不能用当前不完整代码放宽测试。

### #16 账号后端接入进度

已新增 identity AccountModerationService 事务参与边界与 AccountStatusChanged 事件。账号状态变更通过稳定 account_management_guard 锁行串行化，在锁内重新检查操作者权限和最后正常 USER_MANAGE 数量；禁止本人停用，同态安全返回，实际停用删除所有 login_session，恢复不新建会话。AccountModerationServiceTest 四个单元用例已编写，尚未执行。

operations 接入 GET `/admin/users` 和 PUT `/admin/users/{id}/status`：列表仅返回既定四字段摘要，精确编号/状态筛选、倒序分页、游标绑定账号/筛选/页长；状态写入校验理由、使用通用幂等表，调用 identity 公共 Service，实际变化才写 USER 管理审计，审计失败连同账号和清理回滚。

联系方式模块同步监听停用事件，在同一事务使待定/接受中的请求失效、使所有未失效卡片失效并删除该账号所有卡片密文；恢复事件不做复活。新增两个 TripContactLifecycleServiceTest 断言清理顺序和恢复无副作用。读卡查询逐次检查双方账号正常，避免清理延迟泄露。聊天模块通过 AFTER_COMMIT 的事务事件监听关闭该账号已登记实时连接，失败回滚不关闭；移出实时投递集合后尝试传输关闭。

新增 V9 `account_moderation_guard` 迁移，稳定锁行与卡片失效原因 7（账号停用）约束，保留 invalidated_at/invalid_reason 成对非空。迁移未执行。当前尚未完成行程管理、公开行程/社交对象/申请受理账号边界、登录和握手/已建立连接逐次操作竞争，以及联系方式发卡/停用竞争的完整锁序；管理前端和浏览器入口也未完成。因此 #16 仍在实现，现有集成用例预期仍有不满足项，不能标记通过。

已执行的检查日志分开保留：`target/issue16-identity-compile.log`（格式/源码编译通过）；新增效果的后端门禁 `target/issue16-effects-engineering.log`；包含账号管理 API 的门禁 `target/issue16-account-engineering.log`。业务测试均未执行。Mapper XML 解析及 `git diff --check` 通过。最终门禁结果以各日志末尾为准。

#16 并发静态复核修正：账号状态管理先调用 identity 的 lockChanges 获取管理互斥并重新验权，然后插入幂等记录，避免幂等表账号外键共享锁与两个相反方向停用产生锁序反转。setStatus 内继续保留自身锁和权限复核以保护独立 Service 调用。此项尚须真实并发集成复验，不把锁序分析作为并发通过证据。

#16 账号后端本轮结果：新增清理效果和账号 API 的 `./check.ps1 backend` 均通过，日志 `target/issue16-effects-engineering.log`、`target/issue16-account-engineering.log`。最后锁序修正及 AccountAdminServiceTest 两个单元断言仅执行格式和编译，日志 `target/issue16-account-final-compile.log`。业务单元未运行；14 个集成用例、管理浏览器验收及 V9 迁移仍未执行。当前代码不能证明 #16 全部业务要求完成，尤其完整并发授权清理与行程取消尚待接续。


### #16 实现与定向复验交付

I7-11/I7-12 已接入账号列表与状态变更、行程列表与管理取消及管理页面。账号停用同步撤销会话、请求、卡片及密文，提交后关闭实时连接；逐帧会话验证及逐次读卡账号判断覆盖清理延迟。公开行程隐藏停用发布者，申请和关系/联系方式新授权检查双方状态；现有同行与待审记录保留。账号变更、登录、申请受理和社交授权通过稳定管理锁行串行，锁序为管理锁 → 行程/日程 → 关系/授权，防止停用后补写授权；首版试点采用粗粒度锁，吞吐优化不能破坏此约定。

行程管理支持精确行程/发布者/状态及账号和筛选绑定的游标；管理取消复用普通取消完整生命周期，并用注入时钟检查精确自然过期边界，内部理由仅进审计。TripAdminServiceTest 两个单元检查共享生命周期、时钟及失败时不完成审计/幂等；AccountAndTripModerationIT 13 个及 LastActiveManagerIT 1 个仍未执行。新增 issue16.spec.mjs 两个浏览器场景与独立 `run.ps1 issue16`、`WAYGO_ISSUE16_API` 入口。测试启动器仅在受令牌保护的 loopback 环境允许 USER_MANAGE/TRIP_MANAGE 预置，生产无授权编辑器。

实际检查：后端工程门禁 `target/issue16-trip-engineering.log`、`target/issue16-boundaries-engineering.log` 通过；最终增量源码编译 `target/issue16-final-compile.log` 通过。前端 lint/类型/构建 `target/issue16-frontend.log` 通过，格式调整后将补最终门禁。模拟 API 的 Edge 320/390/768/1440px 截图、无横向溢出、理由码点失败焦点、失权清理检查完成，见 `target/issue16-visual.log` 与 `target/issue16-visual/`；这不是实际接口验收。

待验：所有 #16 业务单元、14 个数据库集成、2 个浏览器场景及 V9 迁移均未运行。关联回归 #1/#3/#4/#8/#9/#10/#11/#12；入口 `verify.ps1 -Mode Unit`、`verify.ps1 -Mode Integration` 及 verify-waygo 的 issue16 和各原功能入口，由用户按需运行。当前为实现接入、业务待验，不标记业务通过。

#16 最终工程门禁通过：`target/issue16-final-engineering.log`、`target/issue16-frontend-final.log`。模拟 UI 最终检查 `target/issue16-visual-final.log` 通过；独立视觉评审 8.2/10、无阻断，已修正就地理由错误、选中高亮及空右栏，长文列表密度仍可优化。业务及迁移未运行。按流程进入 #17 编写测试。


### #17 测试映射（实施前）

| 规则 | 已确认契约与待补测试 | 关联回归 |
| --- | --- | --- |
| I7-13 | PLACE_MANAGE 逐端点权限，Unicode 码点与空白/ROOT 小写唯一、停用保留名称、K 重放/冲突、PATCH 原子/无变更、审计失败回滚、并发重名、游标绑定；草稿停用发布拒绝、发布快照改名不变且原地点不变可继续编辑 | #2 地点查询/草稿/发布/编辑 |
| I7-14 | 正常 operator 角色，上海首尾含日期/UTC 半开窗口，八字段白名单，全部历史统计/自然到期/取消互斥，偶数中位数与重入去重、直接举报事实留存、零/null、时间及覆盖响应头、一致性快照 | #3 申请历史、#4 参与历史、#14 举报事实 |

将先新增 PlaceRulesTest、PilotStatisticsRulesTest 与 PlaceAndStatisticsIT、issue17 浏览器验收资产，再接入实现；以上业务用例均未执行。


### #17 实现与测试资产接入

已新增 PlaceRulesTest 1 个、PilotStatisticsRulesTest 2 个、PilotStatisticsServiceTest 1 个及 PermissionServiceTest 1 个角色单元，PlaceAndStatisticsIT 7 个真实 API/持久化用例；覆盖规范化/码点/ROOT locale、K 重放与冲突、禁用名保留、无变更不审计、审计失败原子回滚、竞争唯一性、账号与筛选游标、草稿禁用发布拒绝、已发布快照及原地点编号保留、公共目录隐藏停用项、八字段/零-null、上海半开边界、历史参与/首次确认小数及偶数中位数、取消和自然过期、角色实时撤回。统计服务单元显式重复同一用户-行程，断言不会抬高重复率；数据库聚合使用 DISTINCT/UNION。仍需真实数据库复验极端并发一致性和更多案件清理/重入组合，不能以投影单元代替数据库验收。

地点管理 GET/POST/PATCH、公共目录 GET /places、运营统计 GET /admin/statistics、地点维护及统计页面与权限导航均已接入。新增 V10 规范化名称二进制唯一性迁移；V7 事实保留表沿用。发布表单新增地点库查询/选择，保留自定义文字与原库编号。四个后台路由改为按需加载，避免增加普通用户首包负担。

浏览器资产 issue17.spec.mjs 2 个场景：普通权限拒绝、地点创建/改名/禁用及表单目录选择；operator 日期逆序、首尾同日空集、三项无样本与撤权清理。独立入口 `run.ps1 issue17`、API 环境 `WAYGO_ISSUE17_API`。共享 loopback 启动器只在令牌保护下配置 PLACE_MANAGE 与测试 operator 角色，不提供生产角色编辑器。

已执行首轮后端工程门禁 `target/issue17-backend.log`、增量 `target/issue17-final-backend.log` 及前端 `target/issue17-final-frontend.log`，均通过；之后仍有 socket 登记边界与标签/视觉调整，将补最终检查。业务单元、数据库集成、浏览器验收以及 V10 均未运行。UI 模拟检查首轮精确标签定位失败，修正 select/label 显式关联后重查；成功过程 `target/issue17-visual-debug.log`，最终截图待更新。独立视觉评审 8.2/10、无阻断，已调整窄屏长地点排版、紧凑空卡及覆盖起点北京时间显示。

#16 关联修正：新增 AccountSocketTest 2 个单元覆盖未初始化连接停用关闭及每帧原会话验证；BlockRelationServiceTest 补停用对象仍可黑名单维护但不得新社交授权的断言。均未运行，继续纳入 #1/#9/#13/#16 定向回归。


#17 迁移静态复核：V10 改为 `PlaceNormalizationMigration` JavaMigration Bean，冻结 Locale.ROOT 映射，避免 SQL LOWER 与 Java 对 İ 等字符不同造成旧数据重名漏洞；不保留同版本 SQL 文件。新增 PlaceNormalizationMigrationTest 2 个单元及 MigrationIT 空库/升级版本、列长度和 Unicode 回填断言，均未运行。MySQL 非事务 DDL 中断需按迁移失败状态修复，流程见数据库设计。最终追加迁移工程门禁结果待下条记录。


### #14–#17 本轮交付状态汇总

#14 举报、#15 案件管理、#16 用户/行程管理、#17 地点/统计均按 Ticket 顺序完成实现和测试资产接入。#16 最终后端工程门禁 `target/issue16-final-engineering.log`；#17 及 #16 关联修正门禁 `target/issue17-delivery-backend.log` 通过，V10 Java 迁移追加门禁结果另记。前端最终 `target/issue17-navigation-frontend.log` 通过，后台按需分包，普通主包未触发 500 kB 提示。脚本 `node --check`、run.ps1 PowerShell AST 解析及 git diff --check 通过（已有换行提示不属于失败）。

#17 最终模拟 Edge 检查 `target/issue17-visual-final.log` 通过：320/390/768/1440 无横向溢出、码点校验焦点、空统计、撤权清理及公开地点选择；`target/issue17-navigation-visual.log` 证实四个授权入口出现、撤权后隐藏。已审阅桌面统计、窄屏地点和发布选择器截图；独立评审 8.2/10、无阻断，建议已落实主要项。全页焦点滚动截图中 sticky 导航捕获伪影不作为业务界面遮挡证据；没有覆盖 Safari、真实手机及系统原生下拉展开的外观。

#16 追加维护只读历史：停用对象的旧私信摘要沿用保留关系入口，并显式显示只读、不扣减或重置额度。DirectConversationServiceTest 补账号停用摘要断言，真实业务仍未验。

所有新增业务单元、数据库集成、真实浏览器场景和迁移仍未运行，不标记业务通过。用户可定向运行 `mvn -B -pl backend -Dtest=AccountAdminServiceTest,AccountModerationServiceTest,ModerationRulesTest,TripAdminServiceTest,TripContactLifecycleServiceTest,DirectConversationServiceTest,BlockRelationServiceTest,AccountSocketTest,PlaceRulesTest,PilotStatisticsRulesTest,PilotStatisticsServiceTest,PlaceNormalizationMigrationTest,PermissionServiceTest test`；数据库 `mvn -B -pl backend -Dtest=ArchitectureTest,JavaConventionTest -Dit.test=AccountAndTripModerationIT,LastActiveManagerIT,PlaceAndStatisticsIT,MigrationIT verify`（需 Docker）；浏览器复用隔离启动器后分别 `run.ps1 issue16` / `run.ps1 issue17`。#14/#15 对应原定向入口，关联 #1/#2/#3/#4/#8/#9/#10/#11/#12/#13 按 I7 规则回归。未执行全量业务测试、未提交/推送，也未修改远端 Ticket 状态。


最终结果：V10 Java 迁移追加 `./check.ps1 backend` 通过，日志 `target/issue17-migration-backend.log`（8 项工程规则，非业务）。最后 #16 锁等待后过期检查改为注入时钟再次判断，新增 TripLifecycleServiceTest 对请求时有效、取锁后恰好到期的拒绝断言；执行 `mvn -B -pl backend spotless:apply test-compile -DskipTests` 通过，日志 `target/issue16-lock-expiry-compile.log`，该增量只复编译未再次执行工程规则，业务用例未运行。已停止本轮模拟 UI 的 Vite 进程。#14–#17 当前均为代码与测试资产交付、业务验收及迁移待执行。

### #14–#17 真实业务验证（2026-12-26）

用户明确授权后执行定向业务测试、MySQL Testcontainers 迁移与真实 Edge 验收。
- 单元：17 个定向测试类共 49 条通过，日志 `target/issue14-17-business.log`。修复后 TripAdminServiceTest / TripLifecycleServiceTest 9 条再次通过。
- 集成：首轮 39 条中 36 条通过、3 条失败；修复后 AccountAndTripModerationIT 全部 13 条通过，其他 26 条首轮通过。日志 `target/issue16-business-rerun.log`。覆盖 ReportSubmissionIT、ReportAdministrationIT、LastActiveManagerIT、PlaceAndStatisticsIT 及 MigrationIT。
- 迁移：MigrationIT 两条通过，验证空库 V1–V10 安装与 V1 带账号及 Unicode 地点数据升级至 V10、Flyway validate；仅操作本轮临时 MySQL，没有迁移开发/生产库。
- 实现修复：接受停用账号的保留申请返回 409 STATE_CHANGED；管理员取消行程时，同事务向发布者补发 TRIP_CANCELLED，普通发布者自行取消仍沿用原收件人规则。未放宽业务断言。
- 浏览器脚本修复：举报上下文入口限定实际菜单/弹窗，成功状态按文本限定，分派选择框按可访问角色定位，避免同名入口/加载状态造成 strict mode 失败。
- #15 两条通过：`target/issue15-business-e2e-rerun.log`，证据 `target/waygo-verification/4ae48554-ef3b-4f4d-b76e-b155fb905e70/`。
- #16 两条通过：`target/issue16-business-e2e-rerun.log`，证据 `target/waygo-verification/0a36e520-21e8-4028-9b03-9f5890018885/`。
- #17 两条通过：`target/issue17-business-e2e.log`，证据 `target/waygo-verification/43ba8cc1-e76d-4e33-8267-bfe58664f482/`。
- #14 最终复验以 `target/issue14-business-e2e-delivery.log` 为准；此前旧定位器失败及一次附件数据流异常的 trace 均保留，不能当作业务通过证据。
- 本轮未提交、推送或变更远端 Ticket；以上为定向范围，不代表全仓库业务回归。
- #14 最终三条全部通过（43.9 秒）：`target/issue14-business-e2e-delivery.log`，证据 `target/waygo-verification/59158a7e-da6f-478d-8daa-7cdca7becf91/`。I7-07 至 I7-14 本轮定向数据库与浏览器路径均通过；端到端共 9 条。Java 编译、Spotless 检查及 git diff --check 通过。

### 跨模块整体回归（2026-12-26，本轮）

依据 #14–#17 关联回归范围，用户明确授权后执行完整现有后端套件（`./verify.ps1 -Mode Full`）与全部已有真实业务浏览器入口。浏览器最终 37 条通过，SMTP 重设 2 条按既定范围延期；详细日志、每组计数和 trace 目录汇总于 `target/cross-module-regression.md`。首轮失败和中间复验日志均保留，不覆盖为通过证据。

| 关联范围 | 本轮浏览器通过数 | 最终日志（均在 target/） |
| --- | ---: | --- |
| 基础访客入口、登录反馈与受保护深链 | 4 | cross-module-all-rerun.log |
| I1-01/02/04/05：注册、资料准入、会话、退出、公开字段隔离 | 5 | cross-module-issue1.log |
| I2-01–05 已有断言：草稿、版本、发布幂等、时间冲突及查询隔离 | 1 | cross-module-issue2-rerun.log |
| I3 已有断言：深链、申请、审核、最后一席与时间竞争及历史 | 2 | cross-module-issue3.log |
| I4 已有断言：暂停、恢复、编辑、取消、退出及通知历史 | 3 | cross-module-issue4.log |
| I5-01–11 已有断言：关注额度、同步未读、断线恢复、群权限及到期 | 8 | cross-module-issue5.log |
| I6-01/02：通知筛选、已读、批量边界及刷新 | 1 | cross-module-issue6.log |
| I6-03–05：联系方式同意/拒绝、单向分享、撤回及过期 | 2 | cross-module-issue12.log |
| I7-01–06 已有断言：私信只读历史、拉黑解除、群消息屏蔽及必要同行 | 2 | cross-module-issue13-final.log |
| I7-07/08：举报与证据读取边界 | 3 | cross-module-issue14.log |
| I7-09/10：分派、撤权、处理与公开通知 | 2 | cross-module-issue15.log |
| I7-11/12：账号管理、会话撤销与管理取消 | 2 | cross-module-issue16.log |
| I7-13/14：地点维护、统计与实时权限 | 2 | cross-module-issue17-rerun.log |

本轮只修改测试及说明文档，没有改生产代码：基础回归显式使用隔离 API，访客隐藏登录后导航时通过真实深链验权；#2 使用移动端表单实际可见标题及合理的完整流程超时；#13 消息可见断言限定消息气泡，屏蔽内容不存在仍检查整个页面，解除操作等待真实 204 和对话框关闭后再刷新，同行路线按完整卡片检查；#17 成功提示与加载提示分别定位，统计提交等待真实接口响应后检查相同空样本断言。没有加入固定延迟来绕过业务结果，也没有把 API 请求用于补做失败的 UI 操作。

已执行脚本语法检查和 git diff --check（已有换行转换提示）。本轮没有重新执行视觉设计场景；其使用模拟 API，不属于真实业务回归。I1-03 邮件链路延期，矩阵中原有“待补”边界仍保留，本次执行已有用例不意味着那些边界已获覆盖。未提交、推送或迁移开发/生产数据库。

后端最终结果：`./verify.ps1 -Mode Full` 返回 0、BUILD SUCCESS，用时 31 分 55 秒。Surefire 31 类 91 条（包含架构与编码工程规则），Failsafe 14 类 76 条，均为失败 0、错误 0、跳过 0。报告：`backend/target/surefire-reports/`、`backend/target/failsafe-reports/`；完整日志 `target/cross-module-backend-full.log`。

数据库集成包含 AccountAndTripModerationIT 13、BlockVisibilityIT 6、ContactExchangeIT 5、ConversationSyncIT 8、DirectConversationIT 3、LastActiveManagerIT 1、MigrationIT 2、NotificationCenterIT 7、PlaceAndStatisticsIT 7、ReportAdministrationIT 6、ReportSubmissionIT 10、TripExpiryIT 1、TripGroupConversationIT 6、TripLifecycleIT 1，合计 76。以上覆盖相应规则中已有的持久化、并发、回滚和生命周期断言；原矩阵尚未建立的边界测试不因此变为已覆盖。

本轮最终：现有完整后端套件通过 + 37 条真实浏览器路径通过；SMTP 的 2 条既定延期继续保留。首轮失败均属测试环境、定位或时序问题，修正后定向复跑通过，没有改动生产代码或降低业务预期。所有本轮 API/浏览器进程与 Testcontainers 测试库已关闭清理，保留其他项目的原有容器。证据目录不提交。未提交、推送或更改远端 Ticket。


## UX-11–UX-13 列表缓存与通知优化

| 规则 | 设计依据与验收边界 | 已有/新增覆盖 | 关联回归 | 状态 |
| --- | --- | --- | --- | --- |
| UX-11 | 本轮确认方案：URL 隔离、30 秒 SWR、一级 KeepAlive、操作/WS 失效、账号清理、晚到响应隔离 | issue5 新增 Tab 阻塞和缓存回访；账号切换/TTL/分页边界见实施记录 | issue2、issue4、issue5、issue12 | 工程检查；业务未执行 |
| UX-12 | 通知卡片乐观已读并跳转、失败回滚、类型/时间分组、零未读禁用、throughId 并发边界 | issue6 更新持久化/直接跳转/回滚；issue15 更新案件入口；并发边界待验 | issue6、issue15 | 工程检查；业务未执行 |
| UX-13 | 首次骨架、后台保留列表、错误重试、无障碍占位 | issue5 阻塞骨架断言；design 关联布局；320/390/768/1440 待验 | design | 工程检查；视觉未执行 |

详情和定向命令：[列表缓存与通知优化实施记录](WAYGO_列表缓存与通知优化实施记录.md)。


### UX-14 拉黑后的公开资料状态

依据：PRD 7.1 双方公开资料隐藏、本人可解除拉黑；本轮截图反馈。

- 主动拉黑：隐藏资料与关注，显示“你已拉黑该用户”，保留原路返回、更多菜单解除拉黑和管理黑名单；刷新或直接访问仍一致。已确认本人拉黑时不请求不可见资料。
- 解除：重新核对黑名单并加载资料；对方仍限制访问时仅显示中性“这份资料当前不可见”，不得推断对方拉黑关系。
- 404/403 不再显示暂时加载失败或无效重试；网络/服务错误继续允许重试。黑名单写入成功使旧查询响应失效，防止晚到响应覆盖操作结果。
- 覆盖：issue13.spec.mjs 新增公开资料拉黑/刷新/解除/对方限制回归；关联 issue5 资料返回与关注、issue13 私信/群聊。
- 实际检查：`./check.ps1 -Scope frontend`；`node --check .cursor/skills/verify-waygo/issue13.spec.mjs`。业务及浏览器未执行。用户定向入口：`& ./.cursor/skills/verify-waygo/run.ps1 issue13`。


### UX-15 行程不可见与服务故障分离

PRD 7.1：拉黑后普通行程详情隐藏，已确认同行的必要安排由“我的行程”保留。详情 403/404 清除旧数据并显示中性不可见状态，不提供无效重试，不推断他方拉黑；保留大厅、同行安排、黑名单入口。网络/5xx 保留真实错误和重试。详情卸载后晚到响应不得回写。

覆盖：issue13.spec.mjs 新增“详情→发布者资料→拉黑→返回详情→解除恢复→503可重试”回归，关联既有共同同行安排用例与 issue2 详情加载。业务/浏览器未执行；静态入口 `./check.ps1 -Scope frontend`，测试源码语法 `node --check .cursor/skills/verify-waygo/issue13.spec.mjs`；用户验收 `& ./.cursor/skills/verify-waygo/run.ps1 issue13`。


### UX-16 全页面信息结构与导航层级

依据：本轮确认方案（移动端顶栏负责返回/页面名，正文负责内容/状态，异常卡片保留必要下一步）。覆盖全 17 个视图组件及多路由模式，见 [全页面信息结构检查](WAYGO_全页面信息结构检查.md)。移除详情/发布第二套导航、重复行程状态及不可见卡片黑名单入口；二级页统一顶栏返回；发布/聊天/资料保留实质上下文；主栏目 page 与所属栏目 location 语义分开。源码结构检查完成，浏览器视觉与业务未执行。

测试源码：design.spec.mjs 新增 UX-16；issue5 和 issue13 更新顶栏返回名称与异常页面退出链路；关联 issue14 提交反馈、发布未保存离开、320–1440 响应式和移动键盘输入区。实际工程检查 `./check.ps1 -Scope frontend`，浏览器入口及待验范围见检查记录。UX-15 的“黑名单入口”由本条取代，仅在明确本人主动拉黑的资料页保留。


### UX-17 私信提示与黑名单昵称

本轮确认：额度提示按最新用户文案显示“关注前你还可以发送 X 条私信”；本人黑名单以昵称识别，不显示账号编号。GET /me/blocks 在原 userId/blockedAt 基础上增加 nickname（缺失允许 null），只展示本人主动拉黑账号的昵称，不展开资料、不透露对方拉黑状态；排序、分页、权限不变。前端昵称为空时显示“昵称暂不可用”。

覆盖：BlockVisibilityIT 增加昵称、改名后刷新、公开资料仍不可见及字段白名单断言；issue13 增加黑名单昵称展示。关联：issue5 私信额度、issue13 拉黑/解除。测试源码已更新，业务/集成/浏览器未执行。工程检查：`./check.ps1`（前后端 engineering）；测试源码语法 `node --check .cursor/skills/verify-waygo/issue13.spec.mjs`。


### UX-18 资料编辑与头像上传

依据：用户本轮截图与明确要求“点击头像上传、显示头像、重新设计资料页”，沿用 UI 城市导视与既有 PUT /me/avatar（JPEG/PNG、2 MiB、服务端重编码）协议。

- 资料编辑：头像置顶且直接可点，公开资料分组；邮箱与验证状态作为仅本人可见的只读账号信息；桌面学校/学院两列，窄屏单列；保存资料不提交头像。头像选择即上传，其余资料明确需保存。
- 共用 AvatarUpload：已有图像/昵称回退、原生文件选择器、客户端类型/非空/大小校验、即时本地预览、上传反馈、失败恢复、重复文件可重选；对象 URL 在替换/卸载释放。成功由会话 Store 更新头像地址并递增版本，刷新同地址图像；账号不一致忽略结果。个人资料首页复用可点击头像。
- 回归源码：issue5.spec.mjs UX-18 覆盖点击唤起选择器、成功持久化、原头像回滚、格式和大小边界、保留未保存昵称、保存后与刷新后显示；issue1 已有头像 API 类型/权限/持久化回归。design 原有多断点资料页关联视觉检查。
- 实际执行：`./check.ps1`（前端 lint/类型/构建及后端 Engineering）；`node --check .cursor/skills/verify-waygo/issue5.spec.mjs`。业务/集成/浏览器未执行，上传视觉、真实设备文件选择器和屏幕阅读器仍待用户验收。
- 用户入口：`& ./.cursor/skills/verify-waygo/run.ps1 issue5`、`issue1`、`design`（依各入口既有环境运行）。


### ST-01–ST-06 头像 OSS 存储迁移

依据：本轮已确认的 OSS 改造方案，接口头像协议、PRD 7.1 双向拉黑，详见 [OSS 存储迁移与恢复](WAYGO_OSS存储迁移与恢复.md)。

| 规则 | 验收行为与源码覆盖 | 关联回归 / 执行状态 |
| --- | --- | --- |
| ST-01 | 默认 local、OSS 缺配置拒绝启动、安全文件键、不覆盖及幂等删除；LocalFileStorageTest、OssFileStorageTest | 配置、原头像接口；业务未执行 |
| ST-02 | JPEG 重编码后先写文件再更新资料；存储失败不更新数据库；数据库失败补偿，提交确认丢失不删除仍被引用对象；AvatarStorageTest | 资料保存、失败后旧头像保持；业务未执行 |
| ST-03 | 404 只表示缺失/不可见，OSS 权限/服务故障 503；维护禁上传但保留读取，no-store 与拉黑检查先于存储；AvatarStorageTest、issue1 A03 | issue1、issue5 头像上传、issue13 双向拉黑；浏览器未执行 |
| ST-04 | 迁移默认只预检；数据库缺源、远端冲突、多目录同名异内容不写；全部文件含历史文件按大小/SHA-256 校验，可重入；AvatarMigrationTest | 生产迁移和文件/引用中途变化保护待部署环境验收 |
| ST-05 | 恢复当前引用含 OSS 新头像，先预检、禁止覆盖冲突、可重复；AvatarMigrationTest | 恢复本地与 14 天备份流程待部署环境演练 |
| ST-06 | 私有测试 Bucket + acceptance 随机前缀真实上传/读取、匿名拒绝、同键冲突、删除与缺失；OssStorageIT 显式开关 | 默认不执行，真实 OSS 联通与生产切换未执行 |

本次实际只执行工程门禁与脚本静态检查；业务单元、数据库集成、真实 OSS、浏览器验收及生产迁移不得以工程门禁通过代替。定向命令及上线步骤见上述迁移文档，工程日志位于 `target/waygo-verification/oss-storage/`（不提交）。

ST-01–ST-06 工程结果：最终 `./check.ps1 backend` 通过，测试源码编译通过；PowerShell/JavaScript 语法、合成 Compose 合并及差异检查通过。上述业务断言与真实 OSS 验收仍未执行。


### ST-07 业务共用文件存储接口

依据：用户确认“抽象成一个 OSS 上传下载删除接口，而不是每个业务都维护一套”；图片（JPEG/PNG）与 PDF，单文件最多 20 MiB。

- StoredFileService 统一 upload/download/delete，local/OSS 共用适配器，生成命名空间+UUID 键；实际 MIME、20 MiB 有界读取、不可覆盖、幂等删除、错误映射和安全路径统一处理。
- 新通用文件 files/ 与旧头像 avatars/ 隔离。原头像业务仍保留 2 MiB、PNG 重编码、原 URL 和可见性；迁移只处理旧头像键。没有新增公开文件 API 或聊天文件传输。
- 覆盖：StoredFileServiceTest；关联 LocalFileStorageTest、OssFileStorageTest、AvatarStorageTest、AvatarMigrationTest、issue1 与 issue5 头像回归。业务测试未执行；工程日志 `target/waygo-verification/oss-storage/shared-engineering.log`。详见 [通用文件存储接口](WAYGO_通用文件存储接口.md)。

ST-07 最终工程门禁 `./check.ps1 backend` 通过，最终日志为 `target/waygo-verification/oss-storage/shared-final-engineering.log`；新增业务测试已编译未执行，差异与合成 Compose 配置静态检查通过。

### 2026-12-27 消息实时刷新修复（I5-05、I5-06）

会话滚动修复关联 I5-05、I5-06：外层主区域允许纵向滚动，桌面聊天网格行允许收缩，手机聊天框使用明确视口高度，消息列表不压缩内容。待验桌面/平板/手机长历史、加载更早、只读长提示、输入区、键盘及群联系方式展开；步骤见 `features/issue5.md` 的“会话滚动回归”。本轮仅执行前端工程检查，不运行业务和浏览器验收；关联入口 `run.ps1 issue5`、`run.ps1 design`。

依据接口 §9 的 ACK、conversation.changed 和 afterSeq 补拉约定，消息历史、实时增量和加载更早消息统一串行执行，避免初始请求被并发补拉作废后遗留加载状态；发送 ACK 改为增量补拉，保留已有消息。切换会话、停用页面和关系失效继续拒收旧响应并清空不可见内容。

新增 `#9 realtime hints during initial history loading settle without reloading`：延迟已取得的真实初始历史响应，在此期间经另一账号页面发送，释放响应后断言无需刷新即可出现消息、结束加载，连续发送去重并清零未读。沿用原 #9 在线、丢 ACK 重试、断线补拉、分页和 #10 群聊回归。新增及关联业务测试本轮未执行，由用户运行 `& ./.cursor/skills/verify-waygo/run.ps1 issue5`。

### Issue #18 地点联想与按需地图确认（实施中）

依据 Issue #18 spec。I18-01 为空框、中文组词、迟到结果与手输兜底，I18-02 为高德同名候选、来源及地址、点选与手改，I18-03 为按需单点地图、重试、关闭、焦点恢复与重新选择，I18-04 为默认关闭、未授权不请求、外部标识和坐标不持久化。主要边界为既有浏览器验收与单一高德适配层，虚构 SDK 响应，真实业务 API 不模拟。关联 #2 草稿/发布/大厅/编辑及旧详情。业务和浏览器验收未执行，命令 `& ./.cursor/skills/verify-waygo/run.ps1 issue18`；真实 Key 与许可由用户配置后另行联调。

Issue #18 工程记录：`./check.ps1 frontend` 已通过 ESLint、TypeScript 与 Vite 构建，日志 `target/issue18-engineering.log`。`node --check .../issue18.spec.mjs`、PowerShell runner 语法解析通过，Playwright `--list` 发现 6 个用例。I18-01–04 业务断言、关联 issue2、真实高德及设备/截图验收均未执行，没有相应通过证据。待用户按功能说明执行，不能关闭 Issue #18。

### I18-05 运行时配置（服务器仅部署产物）

依据服务器实际部署形态，配置统一取根 .env，经 Docker Compose 映射到后端。GET /client-config 要求登录、no-store，仅投影高德浏览器参数，关闭、未授权或缺少凭据时返回禁用及空凭据。前端不再依赖 VITE_AMAP_*。新增 RuntimeConfigServiceTest 覆盖开关、许可、缺失字段与输出，issue18 增加真实配置接口登录和白名单契约。业务测试未运行。关联为部署脚本、dev.ps1 导入、浏览器联想开关。服务器尚未发布本轮更改。

I18-05 工程复验：`./check.ps1` 已通过前端 lint/类型/构建、后端格式/主测试源码编译/ArchitectureTest/JavaConventionTest。日志 `target/issue18-runtime-engineering.log`。Compose 叠加文件经 `docker compose ... config --quiet` 静态校验，PowerShell 语法通过，Playwright --list 发现 7 个用例。新增 RuntimeConfigServiceTest、浏览器契约与真实高德仍未执行。本轮未连接或变更服务器。

I18-02/03 点选回填修复：父组件 v-model 回传的选中名称不再被当作手动修改而清除位置；真实 input 事件仍立即清除关联和地图。既有键盘与鼠标点选用例增加回填后切换焦点仍保留地图按钮的断言。业务用例未执行，关联回归为手填、清空、同名候选切换及地图关闭/重选。
