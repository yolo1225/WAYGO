# 邮箱验证与重置

## Sub-features

打开邮件中的一次性邮箱验证或密码重置链接，提交后显示结果并提供返回登录入口。

## How to get to it (user POV)

验证链接由注册邮件发送。重置流程从登录页的「忘记密码？」入口开始。

## Driving it with Playwright

运行 `& ./.cursor/skills/verify-waygo/run.ps1 issue1` 检查 Mailpit 收到的真实验证和重置邮件、令牌一次性消费、密码更改以及原会话失效。

## Gotchas

邮件地址和令牌只在测试上下文内使用。共享测试产物之前应检查截图和轨迹中是否意外包含账号信息。
