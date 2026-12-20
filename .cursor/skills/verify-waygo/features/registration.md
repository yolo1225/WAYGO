# 注册

## Sub-features

注册只填写邮箱和密码。验证链接发送到 Mailpit，账号验证通过后用户设置昵称。

## How to get to it (user POV)

在登录页点击「还没有账号？注册」，或从分享地址保留的登录页进入。

## Driving it with Playwright

完整浏览器验证运行 `& ./.cursor/skills/verify-waygo/run.ps1 issue1`。场景检查实际注册 API、测试邮件、邮箱验证、登录、昵称补全和分享目标恢复。需要先执行 `./dev.ps1 backend-issue1`。

## Gotchas

学校和学院可在昵称设置时填写或留空，注册接口不接收昵称。
