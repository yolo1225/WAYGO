# WAYGO 功能地图

| 功能 | 当前可验证范围 |
| --- | --- |
| [登录](login.md) | 登录 API 和受保护路由 |
| [注册](registration.md) | 邮箱和密码注册以及浏览器邮件验证 |
| [主导航与行程](navigation.md) | 三个主导航入口保留目标并跳转登录 |
| [邮箱验证与重置](account-recovery.md) | 邮件链接和密码重置 API 由独立 Issue #1 验收覆盖 |

[Issue #1 账号认证与个人资料验收流程](issue1-auth-profile.md)覆盖 A01–A03、接口准入以及真实 API 联调。

## 响应式设计回归

运行 `run.ps1 design`，使用接口测试数据检查 320、390、768、1440px 布局、页面入口与失败输入保留。测试数据仅存在于 Playwright 请求拦截层，通过测试不代表业务后端已实现或完成联调。
