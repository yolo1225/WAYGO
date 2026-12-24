# 登录

## Sub-features

邮箱和密码登录，恢复服务端会话，按昵称填写状态继续流程，并在完成后恢复受保护的站内目标。登录响应提供用户 ID 和资料完成状态，打开资料页面时读取本人资料。

## How to get to it (user POV)

打开站点根地址或访问 /login。未登录时访问行程地址会保留目标并打开登录页。

## Driving it with Playwright

登录错误反馈验证运行 `& ./.cursor/skills/verify-waygo/run.ps1 'login feedback'`。真实登录、资料补全和返回分享目标运行 `& ./.cursor/skills/verify-waygo/run.ps1 issue1`，需要专用 MySQL。当前不接 SMTP，邮件重设用例显式延期，登录及退出验收独立执行。

## Gotchas

`issue1` 的注册、登录和分享恢复场景包含真实 API 检查，邮箱验证不是准入前提。
