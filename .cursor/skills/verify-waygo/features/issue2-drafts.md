# Issue #2 · 行程草稿

对应 [GitHub Issue #2](https://github.com/yolo1225/WAYGO/issues/2)。

## Sub-features

- 保存不完整的行程内容，返回草稿 ID 和版本。
- 从个人页草稿箱恢复、继续编辑和删除本人草稿。
- 草稿只对作者可读，不出现在大厅，也不能接受申请。

## How to get to it (user POV)

登录并填写昵称后，从大厅点击「发布行程」。保存草稿后，从个人页打开「我的草稿」继续编辑。

## Driving it with Playwright

运行 `& ./.cursor/skills/verify-waygo/run.ps1 issue2`。设置 `WAYGO_ISSUE2_EMAIL`、`WAYGO_ISSUE2_PASSWORD` 和 `WAYGO_ISSUE2_VIEWER_EMAIL`、`WAYGO_ISSUE2_VIEWER_PASSWORD` 为两个已填写昵称的隔离测试账号。测试从真实登录页进入发布表单并保存草稿，再验证草稿读回、发布失败保留、版本更新、发布成功移除及另一账号不可读。脚本会在 `target/waygo-verification/<GUID>/` 保留截图和交互轨迹。

## Gotchas

- API 和账号准入使用真实本地 Spring Boot 与隔离 MySQL。不能用前端请求拦截代替持久化断言。
- 草稿只按会话用户读写，不进入公开大厅或本人日程冲突检查。
- 使用 `./dev.ps1 backend-issue1` 可启动隔离后端和测试库。
