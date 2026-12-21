---
name: verify-waygo
description: 用隔离的本地浏览器验证 WAYGO 移动优先 Web 界面的登录、注册入口及路由守卫。在修改页面、表单或导航后运行，并保留可复核的交互证据。
---

# Verify WAYGO

## Launch

从仓库根目录执行。先用 PowerShell 配置的 Node 22.22.0。若解析到了 NVM shim，再将 `D:\develop\nvm\v22.22.0` 放到当前会话 PATH 首位。浏览器使用本机 Microsoft Edge。

```powershell
npm ci --prefix frontend
npm ci --prefix .cursor/skills/verify-waygo
& ./.cursor/skills/verify-waygo/run.ps1 doctor
```

每次调用启动本 checkout 的 `npm run dev -- --host 127.0.0.1 --port 41739 --strictPort`。浏览器使用新的临时上下文，视口为 390 × 844。没有登录状态、数据库迁移或人工种子需要准备。现有访客页面来自真实 Vue 应用，使用当前工作树源码。测试结束自动关闭本轮浏览器和 Vite。

相同端口禁止并行使用，配置拒绝复用现有监听器。并行验证使用独立 PowerShell 会话，给每个会话设置不同的 `$env:WAYGO_VERIFY_PORT`。不接管已有开发实例。

Spring Boot 和 MySQL 是独立的服务验证范围。仓库根目录的 `./dev.ps1 backend` 会用开发库启动 Flyway。若另行验证后端，确认 Spring Boot 完成启动且 `http://127.0.0.1:8080/actuator/health` 报告 UP，再检查 `/api/v1/health`。遵循根 README 的停止流程，只关闭本轮创建的实例。生成技能时本机 Docker Linux 引擎不可连接，未验证后端启动、迁移或数据写入。

## Doctor

运行 `& ./.cursor/skills/verify-waygo/run.ps1 doctor`。就绪条件为当前工作树的 Vite 独占验证端口，Edge 打开根地址后到达 `/login?redirect=/trips`，能看到登录标题并能编辑邮箱。登录页对访客隐藏主导航。HTTP 端口开放只是启动过程中的第一步。当前基线没有认证会话可检查。改动若有意改变入口契约，应同步更新 readiness 断言并记录原因。

## Drive

从 [功能地图](features/README.md) 选择用户路径。用其相应的 `run.ps1` 命令，或传 `all` 运行所有现有自动化场景。现有测试的每个场景都会先执行 Doctor 断言。新增验证时优先用角色和可见名称，保持浏览器真实点击、输入和导航。

## Evidence

每次调用会打印独立的 `target/waygo-verification/<GUID>/` 路径，包含 Playwright 交互轨迹和场景截图。交付时引用实际路径，报告执行入口、动作、可见结果和已检查的副作用。失败也保留轨迹。依赖安装或浏览器启动前失败时，可能没有轨迹，保留终端错误。

从真实页面验证，避免直接修改组件状态。提交类路径应同时验证界面反馈与可观察的网络或持久化结果。只有生产架构已隔离的外部边界才使用替身。表单当前仅给出前端确认，不能凭状态文字宣称后端已写入。若使用试运行，检查请求、文件或其他承诺不会变动的状态。

查看轨迹时，从仓库根目录运行以下命令，将路径换成当次生成的实际文件。

```powershell
node .cursor/skills/verify-waygo/node_modules/@playwright/test/cli.js show-trace <trace.zip>
```

## Cleanup

Playwright 结束时关闭本轮浏览器并停止它启动的 Vite，失败路径也由测试运行器清理。用 `Get-NetTCPConnection -LocalPort 41739 -State Listen -ErrorAction SilentlyContinue` 确认默认端口已释放，改过端口时查实际端口。若异常中断后端口仍被占用，先以进程命令行和父进程确认它来自本轮，再仅停止对应 PID。保留证据目录。测试不启动数据库，也不读写开发库。

## Helpers

- `run.ps1` 启动验证并为每次运行分配独立证据目录。可选值为 `doctor`、`login feedback`、`registration navigation`、`protected navigation` 和 `all`。
- `playwright.config.mjs` 管理独占 Vite 与 Edge 上下文。验证依赖的锁文件独立于前端依赖。
- `journeys.spec.mjs` 保存 Doctor 和用户路径断言。随 UI 改动更新 [功能地图](features/README.md)，可使用 `/maintain-verification-skill`。

### Issue #1 验收开发

运行 `& ./.cursor/skills/verify-waygo/run.ps1 issue1`。详见 [账号认证与个人资料](features/issue1-auth-profile.md)，包含 A01–A03 的接口断言、浏览器完整走查与环境前置条件。该入口独立于当前基线 `all`。使用专用本地环境，不接共享服务。

### Issue #2 行程验收

运行 `& ./.cursor/skills/verify-waygo/run.ps1 issue2`。详见 [行程草稿](features/issue2-drafts.md)、[行程发布](features/issue2-publish.md)和[大厅搜索与详情](features/issue2-hall.md)。先启动 `./dev.ps1 backend-issue1`，并在当前 PowerShell 会话设置 `WAYGO_ISSUE2_EMAIL`、`WAYGO_ISSUE2_PASSWORD`、`WAYGO_ISSUE2_VIEWER_EMAIL` 和 `WAYGO_ISSUE2_VIEWER_PASSWORD` 为两个已填写昵称的隔离测试账号。另一个 issue2 API 地址可通过 `WAYGO_ISSUE2_API` 设置。验收真实草稿持久化、版本控制、发布幂等、冲突校验、第二账号大厅可见性和详情读回。
