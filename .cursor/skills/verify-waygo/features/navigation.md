# 主导航与行程

## Sub-features

访客访问发现、我的行程、消息或个人资料时，路由守卫保留目标地址。

## How to get to it (user POV)

已登录用户使用导航中的「发现」「行程」「消息」「我的」。访客登录页隐藏这些导航，可从分享链接或受保护地址进入登录流程。

## Driving it with Playwright

运行 `& ./.cursor/skills/verify-waygo/run.ps1 'protected navigation'`。脚本访问 /my-trips、/profile、/trips 深链，检查登录 redirect 保留原目标。消息和品牌入口如需验收，应补充独立断言。

## Gotchas

此场景仅证明访客登录保护。完整业务需使用已登录账号执行对应 Issue 场景，不能据此判断行程搜索、申请或发布是否可用。
