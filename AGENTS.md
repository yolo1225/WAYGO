# WAYGO 工作区指引

本文件适用于整个仓库。用户当前指令优先于本文。

## 项目基线

- 产品行为与范围遵循 `docs/WAYGO_产品需求文档_PRD_V1.0_确认版.md`。
- 系统边界遵循 `docs/WAYGO_系统架构设计文档_V1.0.md`，接口遵循 `docs/WAYGO_接口设计文档_V1.0.md`，数据库遵循 `docs/WAYGO_数据库设计文档_V1.0.md`。
- 后端包结构、编码约束与静态规范遵循 `docs/WAYGO_研发规范_V1.0.md`。
- 前端规则遵循 `frontend/AGENTS.md`、`docs/WAYGO_UI与前端规范_V1.0.md` 和 `docs/WAYGO_前端开发与质量实施指南.md`。

## 后端结构

- 业务代码先按 `com.waygo.<module>` 分模块。模块内以 `controller`、`service`、`service.impl`、`mapper` 为主干，按实际职责增设 `dto`、`entity`、`config`、`exception` 等包。
- Controller 注入 Service 接口。Service 实现负责业务流程和事务。Mapper 是 MyBatis `@Mapper` 接口，SQL 放在与接口 namespace 对应的 `backend/src/main/resources/mapper/<module>/` XML 文件。
- Service 实现不得直接执行 JDBC。Controller 不得访问 Mapper、Service 实现或 Entity。跨模块经对方公开的 Service 接口协作，不访问其他模块的 Mapper 或 Entity。
- 请求和响应使用 DTO。HTTP 响应不直接暴露持久化 Entity。

## 验证边界

- 本地工作以代码改动、编译、格式检查及静态检查为主。业务验收、端到端和集成测试由用户执行，除非用户明确要求，不自行运行。
- 推送时 CI 会执行仓库配置的架构规范检查。不要在本地额外运行 Maven 测试套件或业务浏览器验收套件。
- 如果本次业务行为发生变化，同步更新受影响的测试代码和断言，不自行运行这些测试。
- 交付时列出实际执行的静态检查和编译命令，不把未运行的测试描述为已通过。

## 开发与检查入口

以下命令从仓库根目录的 PowerShell 执行。按改动范围选择入口，避免重复执行同一组检查。

| 用途 | 命令 | 范围 |
| --- | --- | --- |
| 启动开发环境 | `.\dev.ps1 backend`，另开终端运行 `npm run dev --prefix frontend` | 启动开发库、后端和前端。只管理开发库用 `.\dev.ps1 start` 或 `.\dev.ps1 stop` |
| 前端静态检查与构建 | `.\check.ps1 frontend` | ESLint、TypeScript 类型检查和生产构建 |
| 后端完整验证 | `.\check.ps1 backend` | 调用 `.\verify.ps1` 执行 `mvn -B verify`，包含格式、编码与架构规范、健康接口和数据库迁移测试 |
| 前后端工程检查 | `.\check.ps1` | 依次执行上述前端和后端检查。数据库集成测试需要 Docker |

后端完整验证和前后端工程检查都会运行 Maven 测试套件，受上面的验证边界约束。代理日常检查后端时可用 `mvn -B -pl backend -am compile` 编译，不主动运行完整验证。

## Git 与自动检查

- `git add` 和 `git commit` 不触发仓库提供的自动检查。提交前核对差异，排除凭据、测试产物和无关改动。
- 本地启用 `core.hooksPath=.githooks` 后，`git push` 会先由 `.githooks/pre-push` 调用 `check.ps1`，失败时阻止推送。可用 `git config --get core.hooksPath` 核对当前克隆的设置。钩子检查当前工作树，未提交的改动也可能影响结果。
- 推送到 `main` 或触发 PR 工作流后，GitHub Actions 按 `.github/workflows/ci.yml` 检查远端提交。当前工作流包括后端 Maven 验证、前端 lint 与构建，以及 Edge 视觉检查。推送后单独核对 CI 结果。

## 业务验收与视觉检查

业务测试由用户按需运行，保持独立于工程检查和自动推送流程。脚本入口为 `& ./.cursor/skills/verify-waygo/run.ps1`，后接下表中的参数。

| 参数 | 对应文件 | 用途 |
| --- | --- | --- |
| `doctor` | `journeys.spec.mjs` | 排查页面启动和就绪问题 |
| `all` | `journeys.spec.mjs` | 仅运行基础页面回归，不包含 `issue1` 或 `design` |
| `issue1` | `issue1.spec.mjs` | 账号认证、会话、资料与权限验收。接口场景需要隔离的本地后端、测试库和 Mailpit |
| `design` | `design.spec.mjs` | Edge 视觉检查，当前 CI 单独执行 |

开发新功能时先在 `.cursor/skills/verify-waygo/features/` 明确入口、前置条件、操作和预期结果，再维护相应的 `.spec.mjs`。优先复用现有脚本。验收证据保存在 `target/waygo-verification/`，不提交到 Git。

## Node.js

- 运行项目前端 Node.js 命令时优先使用 PowerShell profile 已放到 PATH 首位的版本。若解析到失效 NVM shim，为当前命令前置 `D:\develop\nvm\v22.22.0`。
