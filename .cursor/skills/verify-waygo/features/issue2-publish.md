# Issue #2 · 行程发布

对应 [GitHub Issue #2](https://github.com/yolo1225/WAYGO/issues/2)。

## Sub-features

- 从完整表单发布新行程，或发布已保存草稿。
- 校验必填项、时间有效性、资料准入、过期时间和行程冲突。
- 成功创建 ACTIVE 行程并移除草稿。发布失败后仍可修改并重试。

## How to get to it (user POV)

从大厅「发布行程」填写路线、出发时间、方式和人数，可直接发布或先保存草稿。也可以从草稿箱恢复后发布。

## Driving it with Playwright

运行 `& ./.cursor/skills/verify-waygo/run.ps1 issue2`。验收从发布表单保存草稿，再通过两个真实登录会话调用草稿发布与直接发布接口，检查响应、幂等重放、冲突拒绝、详情读回和草稿移除。发布响应应包含 `tripId`、`status`、`capacity` 和 `remainingSeats`。

## Gotchas

- 发布请求必须通过 CSRF 和幂等键要求，并由后端校验完整字段。
- 完成登录后，在同一浏览器页面通过发布表单提交首个直接发布请求，确认返回 201 并打开行程详情。
- 请求字段和状态码遵循接口设计文档；幂等键重放须返回同一 `tripId`，重复时间冲突须由服务端拒绝。
