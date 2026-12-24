# 主导航与行程

## Sub-features

访客访问发现、我的行程、消息或个人资料时，路由守卫保留目标地址。

## How to get to it (user POV)

使用「主导航」中的「发现」「行程」「消息」「我的」。品牌链接 WAYGO 也前往发现行程。

## Driving it with Playwright

运行 `& ./.cursor/skills/verify-waygo/run.ps1 'protected navigation'`。当前脚本点击「行程」「我的」「发现」，检查 redirect 保留为 /my-trips、/profile、/trips。消息和品牌入口如需验收，应补充独立断言。

## Gotchas

此场景仅证明访客登录保护。完整业务需使用已登录账号执行对应 Issue 场景，不能据此判断行程搜索、申请或发布是否可用。
