# WAYGO（维途）

WAYGO 是面向学生同行出行的移动端优先 Web 应用，帮助用户查找同行者、发布行程并协调出行。产品范围和行为以已确认的产品需求为准。

## 技术栈

- 后端 Java 21、Spring Boot 4、Maven、MyBatis-Plus、MySQL 8.4、Flyway
- 前端 Vue 3、TypeScript、Vite、Vue Router、Pinia、Axios、Vant
- 本地数据库和邮件收件箱由 Docker Compose 提供

## 本地启动

在 Windows PowerShell 中准备 Docker Desktop、JDK 21、Maven 和 Node.js 22.22.0。

1. 在仓库根目录运行 `./dev.ps1 backend`，启动本地 MySQL、邮件收件箱和 Spring Boot。
2. 在另一个终端运行 `cd frontend; npm ci; npm run dev`。
3. 打开 `http://localhost:5173`。后端健康状态位于 `http://127.0.0.1:8080/actuator/health`。
4. 停止后端和前端进程，再运行 `./dev.ps1 stop` 停止本地容器。
