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

## 业务 Ticket 开发流程

Issue 已拆分为多个 Ticket 时，以 Ticket 为最小开发与验收单元，逐个完成本流程，再开始下一个 Ticket。不要把整个 Issue 的测试和实现集中起来，也不要在单个 Ticket 内重复拆分业务路径来推进。

1. **确认需求**。对照 Issue、PRD、接口和数据库设计，明确角色、初始状态、操作、预期响应和数据变化。直接引用已有约定，只把影响实现的冲突或缺失列为待确认项。
2. **更新测试矩阵**。在 [测试策略与覆盖矩阵](docs/WAYGO_测试策略与覆盖矩阵.md) 中映射当前 Ticket 的需求，复用或新增规则编号，标明设计依据、各层已有覆盖、待补边界和关联回归范围。涉及用户操作时，在 `.cursor/skills/verify-waygo/features/` 更新入口、步骤和预期结果。
3. **为当前 Ticket 写测试**。测试应覆盖该 Ticket 的验收条件与重要边界，复用已有断言并按风险补齐。单元测试检查业务规则和边界，集成测试检查接口、持久化、事务和并发，端到端测试检查用户操作和页面反馈。
4. **实现当前 Ticket**。按已确认的预期实现功能，执行适用的编译和工程检查。需求调整时同步更新设计文档、矩阵、测试和代码，不能仅为通过测试而放宽断言。
5. **定向复验当前 Ticket**。实现前后使用同一组用例，由用户按需执行。拿到失败结果后，先区分编译、环境、测试数据和业务断言问题，优先排查共同原因。修复后重新编译并复验受影响的用例，完成当前 Ticket 后再推进下一个。未执行时记录待验规则和定向命令，继续可独立推进的工作。
6. **关联回归与交付当前 Ticket**。覆盖矩阵列出的关联功能，给出回归范围和执行入口。按规则编号区分已通过、失败、未执行和延期项，附已有证据或报告路径。单个方法通过不能代表整个 Ticket 通过。

## 验证边界

- 本地工作以代码改动、编译、格式检查及静态检查为主。业务验收、端到端和集成测试由用户执行，除非用户明确要求，不自行运行。
- 推送时本地 hook 和 CI 只执行工程门禁，不自动执行业务单元、数据库集成或浏览器验收测试。不要在本地额外运行完整 Maven 测试套件或业务浏览器验收套件。
- 如果本次业务行为发生变化，同步更新受影响的测试代码和断言，不自行运行这些测试。
- 交付时列出实际执行的静态检查和编译命令，不把未运行的测试描述为已通过。

## 开发与检查入口

以下命令从仓库根目录的 PowerShell 执行。按改动范围选择入口，避免重复执行同一组检查。

| 用途 | 命令 | 范围 |
| --- | --- | --- |
| 启动开发环境 | `.\dev.ps1 backend`，另开终端运行 `npm run dev --prefix frontend` | 启动开发库、后端和前端。只管理开发库用 `.\dev.ps1 start` 或 `.\dev.ps1 stop` |
| 前端静态检查与构建 | `.\check.ps1 frontend` | ESLint、TypeScript 类型检查和生产构建 |
| 后端工程门禁 | `.\check.ps1 backend` | 调用 `.\verify.ps1 -Mode Engineering`，执行格式、编译、架构和编码规范检查，跳过业务及集成测试 |
| 前后端工程检查 | `.\check.ps1` | 依次执行上述工程检查，不需要 Docker |
| 本地业务单元测试 | `.\verify.ps1 -Mode Unit` | 用户按需运行非门禁 `*Test` |
| 本地数据库集成测试 | `.\verify.ps1 -Mode Integration` | 用户按需运行 `*IT` 及两个工程规则类，需要 Docker |
| 本地完整后端验证 | `.\verify.ps1 -Mode Full` | 用户按需运行完整 Maven verify，需要 Docker |

verify.ps1 默认使用 Engineering，原生 `mvn verify` 仍是完整测试。工程 profile 只运行 ArchitectureTest 和 JavaConventionTest，但仍编译所有测试源码。测试代码纳入 Git，本地按需执行。覆盖矩阵和维护规则见 `docs/WAYGO_测试策略与覆盖矩阵.md`。代理可运行工程门禁或编译，不主动运行 Unit、Integration、Full。

## Git 与自动检查

- `git add` 和 `git commit` 不触发仓库提供的自动检查。提交前核对差异，排除凭据、测试产物和无关改动。
- 本地启用 `core.hooksPath=.githooks` 后，`git push` 会先由 `.githooks/pre-push` 调用 `check.ps1`，失败时阻止推送。可用 `git config --get core.hooksPath` 核对当前克隆的设置。钩子检查当前工作树，未提交的改动也可能影响结果。
- 推送到 `main` 或触发 PR 工作流后，GitHub Actions 按 `.github/workflows/ci.yml` 检查远端提交。当前工作流包括后端 engineering-checks profile、前端 lint 与构建。业务测试和 Edge 视觉检查保留本地手动执行。推送后单独核对 CI 结果。

## 业务验收与视觉检查

业务测试由用户按需运行，保持独立于工程检查和自动推送流程。脚本入口为 `& ./.cursor/skills/verify-waygo/run.ps1`，后接下表中的参数。

| 参数 | 对应文件 | 用途 |
| --- | --- | --- |
| `doctor` | `journeys.spec.mjs` | 排查页面启动和就绪问题 |
| `all` | `journeys.spec.mjs` | 仅运行基础页面回归，不包含 Issue #1–#4 或 `design` |
| `issue1` | `issue1.spec.mjs` | 账号认证、会话、资料与权限验收。需要隔离后端和测试库，当前不接 SMTP，两个邮件重设场景显式延期 |
| `issue2` | `issue2.spec.mjs` | 草稿、发布、大厅和详情，需两个预置账号 |
| `issue3` / `issue3-entry` | `issue3.spec.mjs` | 申请审核业务 / 仅访客深链 |
| `issue4` | `issue4.spec.mjs` | 生命周期与成员管理 |
| `design` | `design.spec.mjs` | Edge 视觉检查，本地按需执行 |

公共环境和清理流程只在 verify-waygo/SKILL.md 维护，不按 ticket 重建技能。验收证据保存在 `target/waygo-verification/`，不提交到 Git。

## Node.js

- 运行项目前端 Node.js 命令时优先使用 PowerShell profile 已放到 PATH 首位的版本。若解析到失效 NVM shim，为当前命令前置 `D:\develop\nvm\v22.22.0`。
