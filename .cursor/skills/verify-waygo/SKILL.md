---
name: verify-waygo
description: 使用真实本地 API 和 Edge 浏览器验收 WAYGO 的账号、行程发布、申请审核及生命周期用户路径，保存可复核的交互证据。业务验收由用户按需执行。
---

# Verify WAYGO

本技能负责真实应用的 API 和浏览器端到端验收。单元、数据库集成测试及工程门禁的入口和覆盖缺口统一记录在 [测试策略与覆盖矩阵](../../../docs/WAYGO_测试策略与覆盖矩阵.md)。用户未要求时，代理只维护场景及执行静态检查。全局 create-verification-skill 无需随 ticket 重建。

## Launch

以下是所有功能地图共用的环境流程。各地图只记录业务操作和特有前置条件。

从仓库根目录执行。优先使用 PowerShell profile 配置的 Node.js，若命中失效 NVM shim，为当前会话将 D:\develop\nvm\v22.22.0 放到 PATH 首位。浏览器使用本机 Microsoft Edge。首次使用或锁文件变化后安装依赖。

~~~powershell
npm ci --prefix frontend
npm ci --prefix .cursor/skills/verify-waygo
~~~

每次 runner 调用启动当前 checkout 的 Vite，独占默认端口 41739，创建 390 × 844 临时浏览器上下文。WAYGO_VERIFY_PORT 可指定其他端口，配置拒绝接管已启动的 Vite。测试结束自动关闭本轮浏览器和 Vite。业务测试另外需要真实后端，runner 不负责启动数据库和 Spring Boot。

### 隔离 API 栈

issue1 至 issue4 共用已有的 waygo-issue1 本地专用栈。需要 Docker、JDK 21、Maven，以及空闲的 MySQL 3307 和后端 8080 端口。当前阶段不接 SMTP，启动脚本只启动 MySQL，不启动 Mailpit。先确认归属，已有任务使用时避免并行复用。

~~~powershell
docker compose -p waygo-issue1 ps -a
# 终端 A，保持后端前台运行
./dev.ps1 backend-issue1
~~~

等待 Flyway 完成和 Started WaygoApplication。终端 B 检查服务就绪和业务健康接口。

~~~powershell
Invoke-RestMethod 'http://localhost:8080/actuator/health/readiness'
Invoke-RestMethod 'http://localhost:8080/api/v1/health'
~~~

就绪结果必须为 UP。Issue #1 API fixture 使用 readiness，不将邮件服务作为前置条件。dev.ps1 在本地后端启动时关闭 mail 健康检查。缺数据库、迁移失败或数据准备失败仍阻断验收。

runner 的 API 默认地址为 http://localhost:8080。可分别通过 WAYGO_ISSUE1_API 至 WAYGO_ISSUE4_API 指定其他本机 HTTP(S) origin，runner 会设置 Vite 代理使用的 WAYGO_API_TARGET。只使用本地隔离测试数据。Issue #1 两个依赖邮件的重设场景保留为显式 skip，并标记 SMTP deferred；它们属于延期资产，不计入当前通过范围。接入 SMTP 后需恢复场景和环境配置，再验证邮件链路。

## Issue 5 隔离可控时钟环境

Issue #5 及子 Issue #8–#10 使用下述隔离环境验收，最新通过范围和剩余缺口以测试覆盖矩阵为准。业务测试仅由用户按需运行，测试发现或编译成功不表示验收通过。此环境独立于 issue1 至 issue4 的 Compose 库。

需要 Docker、JDK 21、Maven、Node 和本机 Edge。先安装本技能依赖与前端依赖。终端 A 在仓库根目录设置控制令牌，再启动专用服务器。

~~~powershell
# 两个终端使用同一个值。不要将该值提交到仓库。
$env:WAYGO_ISSUE5_CONTROL_TOKEN = '<本轮至少24字符的随机字符串>'
& ./.cursor/skills/verify-waygo/issue5-server.ps1
~~~

该脚本只编译测试源码并准备测试类路径，然后启动测试专用入口及临时 MySQL Testcontainers，不执行业务测试。缺少 `WAYGO_TOKEN_ENCRYPTION_KEY` 或 `WAYGO_CONTACT_ENCRYPTION_KEY` 时，脚本分别生成独立的随机 32 字节 Base64 密钥，仅供本次测试进程使用，不写入文件或日志；已有环境配置优先，退出后恢复原值。Issue #6 和 #12 共用此配置，无需手动补密钥。API 默认监听 `127.0.0.1:18080`，时钟管理监听 `127.0.0.1:18085`。数据库凭据来自本次容器，避免复用开发库。启动后可在终端 B 检查就绪，设置相同控制令牌，再调用 runner。

~~~powershell
$env:WAYGO_ISSUE5_CONTROL_TOKEN = '<与终端A相同的值>'
Invoke-RestMethod 'http://127.0.0.1:18080/actuator/health/readiness'
& ./.cursor/skills/verify-waygo/run.ps1 issue5
~~~

API 就绪应为 UP，随后 fixture 校验时钟端点的 `environment=issue5-test`。仅允许本机 HTTP(S) origin。自定义应用端口使用 `issue5-server.ps1 -Port 18081` 和 runner 终端的 `WAYGO_ISSUE5_API=http://127.0.0.1:18081`。自定义时钟端口使用 `-ControlPort 18086` 和 `WAYGO_ISSUE5_CONTROL_URL=http://127.0.0.1:18086`。自定义 Vite 端口时在两个终端都设置相同 `WAYGO_VERIFY_PORT`。

测试类路径显式导入 `Issue5TestConfiguration`，禁用定时调度并提供单调可控 Clock。控制入口不在生产包内，仅带控制令牌的 loopback 请求可以读取或推进时间。推进时间会同步调用公开的行程过期服务。生产过期服务、申请时间校验和聊天权限使用注入 Clock；测试配置不会自行模拟群聊资格。

运行结束自动关闭本轮浏览器、Vite 并保留 trace、截图、协议帧附件。Playwright Test 的统一 trace 包含各账号上下文，fixture 另存每个账号的截图和协议附件。终端 A 按 Ctrl+C 结束专用应用，由关闭钩子释放控制端口、Spring 上下文和本轮 MySQL。异常退出按公共 Cleanup 核对 PID 和 Testcontainers 标签，仅清理本轮容器。此环境不使用 `docker compose down`。时钟不支持回退，需重新开始时重启专用服务器，数据库也重新隔离。

## Doctor

~~~powershell
& ./.cursor/skills/verify-waygo/run.ps1 doctor
~~~

真实页面打开 / 后应到达 /login?redirect=/trips，登录标题可见，邮箱可编辑。它检查访客入口，不证明后端、认证会话或数据库可用。业务运行前还需执行 Launch 中的后端检查。页面入口变更时同步维护 journeys.spec.mjs 和功能地图。

## Drive

统一调用 run.ps1，参数见下表。从 [功能地图](features/README.md) 选择路径，新增场景复用现有 runner 和环境流程。优先使用 ARIA 角色、可见名称和真实导航。

~~~powershell
& ./.cursor/skills/verify-waygo/run.ps1 issue4
~~~

| 参数 | 范围 | 特有前置条件 |
| --- | --- | --- |
| doctor | 访客入口就绪 | 不需要后端 |
| all | 仅 journeys.spec.mjs 基础页面回归 | 包含无效登录反馈，不能证明业务完整通过 |
| login feedback / registration navigation / protected navigation | 基础回归中的单条路径 | 含空格的参数加引号 |
| issue1 | 注册、昵称准入、退出、会话和资料公开范围 | 隔离 API，随机账号，无 SMTP；邮件重设延期 |
| issue2 | 草稿、发布、大厅与详情 | 隔离 API，两个已填昵称的专用账号，设置 WAYGO_ISSUE2_EMAIL、WAYGO_ISSUE2_PASSWORD、WAYGO_ISSUE2_VIEWER_EMAIL、WAYGO_ISSUE2_VIEWER_PASSWORD |
| issue3-entry | 三条访客深链登录保护 | 不需要后端，不能代替 issue3 |
| issue3 | 申请、审核、历史和并发名额 / 时间冲突 | 隔离 API，随机账号 |
| issue4 | 暂停、恢复、编辑、取消、退出和历史通知 | 隔离 API，随机账号；自动过期边界由独立后端测试覆盖 |
| issue5 | #8 关注额度、#9 同步未读、#10 群聊资格与生命周期，共 8 个浏览器场景 | 专用测试类路径 API、临时 MySQL、控制令牌和服务端可控 Clock，准备步骤见上 |
| issue6 | #11 通知筛选、单条已读、批量已读和持久化 | 专用 `WAYGO_ISSUE6_API`，使用隔离 API；共享账号夹具控制环境按 Issue 5 准备步骤启动 |
| issue12 | #12 请求同意/拒绝、单向分享、撤回、过期与无权读取 | 专用 `WAYGO_ISSUE12_API`，使用隔离 API；共享账号夹具控制环境按 Issue 5 准备步骤启动 |
| issue13 | #13 旧私信可读、拉黑/解除与群消息屏蔽 | `WAYGO_ISSUE13_API`，复用上方隔离 API 和时钟环境 |
| issue14 | #14 账号/行程/文字消息上下文举报、无目标反馈、本人详情与隔离 | `WAYGO_ISSUE14_API`，复用上方隔离 API 和时钟环境；测试及实现已接入，执行状态见覆盖矩阵 |
| issue15 | #15 管理权限、分派改派、证据审计、处理状态及举报人通知 | `WAYGO_ISSUE15_API`，复用上方隔离 API 与控制令牌；测试类路径支持回环 `/report-permissions` 准备随机账号的案件权限，生产包不含此入口；执行状态见覆盖矩阵 |
| design | 320 / 390 / 768 / 1440px 响应式视觉检查 | 使用请求拦截数据，本地手动执行，不证明真实后端行为 |

all 不包含 Issue #1–#5 或 design。各 Issue 场景有自己的数据和断言，不保证每条都执行 Doctor。需要入口排查时单独运行 Doctor。

## Evidence

runner 打印独立的 target/waygo-verification/<GUID>/ 目录。保留 Playwright trace、失败截图及场景主动生成的截图和 JSON 附件。交付时记录实际执行入口、动作、结果和副作用，未运行只标记未运行。启动前失败可能没有 trace，应保留终端错误。

提交类路径同时检查界面反馈与接口读回或持久化副作用。真实用户路径通过点击、输入和导航驱动，不直接设置组件状态，也不用额外 API 请求补做失败的 UI 操作。只有生产架构已隔离的外部边界才使用替身。design 的拦截数据只证明布局和交互呈现。

~~~powershell
node .cursor/skills/verify-waygo/node_modules/@playwright/test/cli.js show-trace <trace.zip>
~~~

trace 可能包含本地会话、邮箱和令牌，分享前检查内容。保留失败证据，不能为通过测试削弱需求断言。

## Cleanup

成功和失败后均关闭本轮浏览器、请求上下文和 Vite。异常中断时先确认进程命令行、父进程及端口归属，再只停止本轮启动的 PID，禁止按进程名批量结束。

~~~powershell
Get-NetTCPConnection -LocalPort 41739 -State Listen -ErrorAction SilentlyContinue
~~~

只在本轮创建专用 API 栈时，于终端 A 按 Ctrl+C 结束后端，再关闭对应 Compose 实例。

~~~powershell
docker compose -p waygo-issue1 down
~~~

默认保留测试库，随机账号隔离重跑。只有确认数据卷属于本轮且可丢弃时才删除卷。dev.ps1 stop 会停止两套 WAYGO 栈的容器，不适合作为本技能的定向清理入口。证据目录始终保留。

## Helpers

- run.ps1 选择上表场景、校验本地 API origin，并分配证据目录。
- playwright.config.mjs 管理独占 Vite、Edge 和 trace，依赖锁文件与前端分开维护。
- features/ 保存用户入口、业务操作、可观察结果及场景特有陷阱。公共环境说明只维护在本文件。
- 分层测试覆盖与生命周期维护见项目测试文档，需求变化时同步更新文档和测试。工程门禁与业务测试的执行边界以根 AGENTS.md 为准。

#16 独立入口：`run.ps1 issue16`，API 环境变量 `WAYGO_ISSUE16_API`，用例 issue16.spec.mjs，规则 I7-11/I7-12；依赖公共隔离测试启动器。执行状态见覆盖矩阵。

#17 独立入口：`run.ps1 issue17`，`WAYGO_ISSUE17_API`，规则 I7-13/I7-14；用例 issue17.spec.mjs，复用隔离启动器（测试 operator 与 PLACE_MANAGE）。执行状态见覆盖矩阵。
