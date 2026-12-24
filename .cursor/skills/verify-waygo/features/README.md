# WAYGO 功能地图

| 功能 | 当前可验证范围 |
| --- | --- |
| [登录](login.md) | 登录 API 和受保护路由 |
| [注册](registration.md) | 邮箱和密码注册以及浏览器邮件验证 |
| [主导航与行程](navigation.md) | 三个主导航入口保留目标并跳转登录 |
| [密码重设](account-recovery.md) | 密码重设邮件链接和 API 由独立 Issue #1 验收覆盖 |

[Issue #1 账号认证与个人资料验收流程](issue1-auth-profile.md)覆盖 A01–A03、接口准入以及真实 API 联调。

Issue #2 的地图分为 [行程草稿](issue2-drafts.md)、[行程发布](issue2-publish.md)以及[大厅搜索与详情](issue2-hall.md)。运行 `run.ps1 issue2` 执行真实浏览器登录、草稿保存、发布及行程读回验收。

## 响应式设计回归

运行 `run.ps1 design`，使用接口测试数据检查 320、390、768、1440px 布局、页面入口与失败输入保留。测试数据仅存在于 Playwright 请求拦截层，通过测试不代表业务后端已实现或完成联调。

[Issue #3 同行申请与审核](issue3.md) 覆盖申请历史、冲突撤回与最后一席并发。

[Issue #4 行程生命周期与成员管理](issue4.md) 覆盖发布者暂停/恢复、编辑、取消、成员退出及过期验收。运行 `run.ps1 issue4` 执行真实 API 与「我的行程」界面场景。后端 Service 单测和 Testcontainers 过期/事务测试需随 Issue #4 生产服务实现补齐。
