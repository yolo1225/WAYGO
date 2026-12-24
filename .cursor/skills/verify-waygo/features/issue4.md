# Issue #4 行程生命周期与成员管理

## Sub-features

- 发布者暂停和恢复招募、处理暂停前收到的申请、编辑备注或费用说明、取消行程。
- 已有确认成员时禁止修改关键条件。成员本人出发前退出后释放名额、保留历史并解除时间占用。
- 自动过期在出发窗口上限处理，终止待审申请和有效成员关系，释放时间占用并发送通知。
- `My Trips` 页面显示最新状态并提供与发布者或成员身份相符的操作。

## How to get to it (user POV)

登录后从底部或主导航进入「行程」→「我发布的」管理行程，进入编辑或执行暂停、恢复、取消。同行者进入「行程」→「已加入」，在出发前确认退出，再从「历史行程」核对结束原因。

## Driving it with Playwright

从仓库根目录启动独立的 Issue #1 本地 API 栈，确认没有其他任务占用 `waygo-issue1` Compose 项目，然后执行：

```powershell
$env:WAYGO_ISSUE4_API = 'http://localhost:8080'
Invoke-RestMethod "$env:WAYGO_ISSUE4_API/actuator/health/readiness"
& ./.cursor/skills/verify-waygo/run.ps1 issue4
```

API 场景通过真实注册与登录创建随机账号和未来行程，验证暂停拒绝新申请但保留已有审核能力、满员退出后保持暂停且不自动递补、恢复后可继续审核、已有成员时只允许更新备注、旧参与 ID 被拒绝，以及取消后的申请历史、成员历史和通知。页面场景从真实「我的行程」路径暂停、恢复并取消行程，核对状态刷新。每次运行的截图、trace 和 JSON 摘要保存在 runner 打印的独立证据目录。

后端分层验收随 Issue #4 生产服务实现维护。Service 单测应覆盖上述状态矩阵、所有权、截止边界和重复操作。Testcontainers MySQL 应检查事务后的 `trip_application`、`current_application`、`trip_participation`、`current_participation`、日程冲突与通知读回。过期集成测试应构造上限时刻早于、等于、晚于固定当前时间的行程，显式调用生产过期处理服务，并单独检查调度器接线。

## Gotchas

- 生命周期 endpoint 与「我的行程」操作已实现。UI 用例必须等待对应 POST 响应，再核对列表及详情，不允许通过额外 API 请求补做 UI 操作。
- API 验收依赖真实可注册的隔离测试库。不要并行复用 `waygo-issue1` 栈。结束后只停止本轮启动的进程和 Compose 实例，保留证据目录。
- 过期时刻按 `departure_end` 判断，Arrival By 的 `arrivalDeadline` 不延长招募有效期。退出或结束后的历史参与不能继续计入有效人数或占用时间。
- 分层入口：`mvn -B -pl backend -am test`；MySQL 过期测试：`mvn -B -pl backend -am -Dit.test=TripLifecycleIT,TripExpiryIT verify`。集成数据源显式使用 UTC，避免本机时区改变截止时间。

取消与退出集成测试使用隔离 MySQL 容器，在通知 INSERT 上注入失败，检查事务回滚后申请、成员关系与卡片仍有效；移除故障后重试并检查名额、历史和授权失效。Playwright 另外验证最后一席并发仅一人成功，以及取消后原时间可重新发布。
