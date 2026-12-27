# WAYGO（维途）

WAYGO 是面向学生同行出行的移动端优先 Web 应用，帮助用户查找同行者、发布行程并协调出行。产品范围和行为以已确认的产品需求为准。

## 技术栈

- 后端 Java 21、Spring Boot 4、Maven、MyBatis-Plus、MySQL 8.4、Flyway
- 前端 Vue 3、TypeScript、Vite、Vue Router、Pinia、Axios、Vant
- 本地数据库由 Docker Compose 提供，当前阶段不接 SMTP

## 本地启动

在 Windows PowerShell 中准备 Docker Desktop、JDK 21、Maven 和 Node.js 22.22.0。

1. 在仓库根目录运行 `./dev.ps1 backend`，启动本地 MySQL 和 Spring Boot，不启动 Mailpit。
2. 在另一个终端运行 `cd frontend; npm ci; npm run dev`。
3. 打开 `http://localhost:5173`。后端健康状态位于 `http://127.0.0.1:8080/actuator/health`。
4. 停止后端和前端进程，再运行 `./dev.ps1 stop` 停止本地容器。

## 工程检查与本地业务验收

`./check.ps1` 执行前端 lint、类型检查、构建及后端格式、编译、架构和编码规范检查。启用 `.githooks` 后的 push 和 CI 执行这些工程门禁，不自动运行业务测试，也不需要 Docker。

业务测试源码随项目提交，本地手动执行。`./verify.ps1` 默认是后端工程门禁，`-Mode Unit` 运行非门禁单元测试，`-Mode Integration` 运行数据库集成测试及工程规则，`-Mode Full` 运行完整后端测试。后两者需要 Docker。原生 `mvn verify` 仍执行完整测试。

前四个 Issue 的测试索引、覆盖缺口和维护流程见 [测试策略与覆盖矩阵](docs/WAYGO_测试策略与覆盖矩阵.md)。真实 API、浏览器和视觉验收按 [verify-waygo](.cursor/skills/verify-waygo/SKILL.md) 本地运行。


生产头像 OSS 的配置、预检迁移与回滚：[OSS 存储迁移与恢复](docs/WAYGO_OSS存储迁移与恢复.md)。本地默认继续使用磁盘，不需要 OSS 凭据。
