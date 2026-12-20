# 登录

## Sub-features

邮箱和密码登录，恢复服务端会话，按邮箱验证与资料准入要求继续流程，并在完成后恢复受保护的站内目标。

## How to get to it (user POV)

打开站点根地址或访问 /login。未登录时访问行程地址会保留目标并打开登录页。

## Driving it with Playwright

登录占位反馈验证运行 `& ./.cursor/skills/verify-waygo/run.ps1 'login feedback'`。真实登录、资料补全和返回分享目标运行 `& ./.cursor/skills/verify-waygo/run.ps1 issue1`，需要专用 MySQL 和 Mailpit 环境。

## Gotchas

`issue1` 的注册、验证、登录和分享恢复场景包含当前登录主流程的真实 API 检查。
