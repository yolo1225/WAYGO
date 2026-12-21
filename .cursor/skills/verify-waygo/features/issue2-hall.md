# Issue #2 · 大厅搜索与行程详情

对应 [GitHub Issue #2](https://github.com/yolo1225/WAYGO/issues/2)。

## Sub-features

- 按地点、日期、出发时段、出行方式和最少余位筛选。
- 大厅仅显示可见、允许申请且仍有空位的行程。
- 详情展示状态、人数、备注、费用说明和发布者公开资料。
- 发布成功后打开详情，确认首次读取返回 200 并显示目的地标题。详情的出发时间采用 UTC ISO 8601 格式。

## How to get to it (user POV)

从「发现行程」填写地点或展开筛选条件，选择结果卡片进入详情。通过分享地址也可打开可见的行程详情。

## Driving it with Playwright

运行 `& ./.cursor/skills/verify-waygo/run.ps1 issue2`。发布者创建行程后切换到第二个已完成资料的账号，通过 GET `/api/v1/trips` 按出发地筛选并读回 GET `/api/v1/trips/{id}` 的详情字段。服务端列表还按发布者、状态、暂停、过期、余位、待审申请和拉黑关系过滤。

## Gotchas

- 过滤条件必须由服务端执行，不能只断言 URL 或客户端筛选结果。
- 大厅过滤和权限规则必须留在服务端执行。详情只返回当前会话有权看到的发布者资料和群聊入口。
