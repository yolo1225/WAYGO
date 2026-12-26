# WAYGO 功能地图

[Issue #5 关注、私信与行程群聊](issue5.md) 对应子 Issue #8–#10。运行 `run.ps1 issue5`，使用测试类路径隔离服务器、随机账号和可控服务端时钟。最新执行结果见测试覆盖矩阵。

所有路径共用 [SKILL.md](../SKILL.md) 中的依赖安装、隔离 API 栈、就绪检查、证据和清理流程。各地图只维护业务操作和特有条件。单元与数据库集成测试入口、覆盖缺口见 [测试策略与覆盖矩阵](../../../../docs/WAYGO_测试策略与覆盖矩阵.md)。

| 功能 | 当前可验证范围 |
| --- | --- |
| [登录](login.md) | 登录 API 和受保护路由 |
| [注册](registration.md) | 邮箱和密码注册及昵称准入 |
| [主导航与行程](navigation.md) | 三个主导航入口保留目标并跳转登录 |
| [密码重设](account-recovery.md) | 当前不接 SMTP，两个邮件重设场景显式延期 |

[Issue #1 账号认证与个人资料验收流程](issue1-auth-profile.md)覆盖当前账号、退出、资料与接口准入的真实 API 联调，A02 邮件重设范围延期。

Issue #2 的地图分为 [行程草稿](issue2-drafts.md)、[行程发布](issue2-publish.md)以及[大厅搜索与详情](issue2-hall.md)。运行 `run.ps1 issue2` 执行真实浏览器登录、草稿保存、发布及行程读回验收。

## 响应式设计回归

运行 `run.ps1 design`，本地手动检查 320、390、768、1440px 布局、页面入口与失败输入保留。测试数据仅存在于 Playwright 请求拦截层，通过测试不代表业务后端已实现或完成联调。`all` 仅运行基础 journeys，不包含各 Issue 或 design。

[Issue #3 同行申请与审核](issue3.md) 覆盖申请历史、冲突撤回与最后一席并发。

[Issue #4 行程生命周期与成员管理](issue4.md) 覆盖发布者暂停/恢复、编辑、取消和成员退出。运行 `run.ps1 issue4` 执行真实 API 与「我的行程」界面场景。自动过期的边界和事务由独立后端测试覆盖，具体文件与待补场景见测试文档。地图中的人工走查不等于自动化覆盖，执行结果须关联当次证据。

[Issue #7 拉黑与举报管理](issue7.md) 包含 #13–#15 已确认规则和对应 `run.ps1 issue13` / `issue14` / `issue15` 定向入口，业务执行状态见覆盖矩阵。

#16 独立入口：`run.ps1 issue16`，API 环境变量 `WAYGO_ISSUE16_API`，用例 issue16.spec.mjs，规则 I7-11/I7-12；依赖公共隔离测试启动器。执行状态见覆盖矩阵。

#17 独立入口：`run.ps1 issue17`，`WAYGO_ISSUE17_API`，规则 I7-13/I7-14；用例 issue17.spec.mjs，复用隔离启动器（测试 operator 与 PLACE_MANAGE）。执行状态见覆盖矩阵。
