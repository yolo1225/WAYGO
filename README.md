# WAYGO（维途）

面向学生同行出行的移动端优先响应式 Web 应用。产品行为以 [PRD](docs/WAYGO_产品需求文档_PRD_V1.0_确认版.md) 为准，工程结构遵循 [系统架构设计](docs/WAYGO_系统架构设计文档_V1.0.md)、[研发规范](docs/WAYGO_研发规范_V1.0.md) 和 [前端规范](docs/WAYGO_UI与前端规范_V1.0.md)。

## 技术基线

- 后端 Java 21、Spring Boot 4、Maven、MyBatis-Plus、MySQL 8.4、Flyway
- 前端 Vue 3、TypeScript、Vite、Vue Router、Pinia、Axios、Vant
- 本地数据库通过 Docker Compose 启动，数据库凭据可通过环境变量覆盖

依赖版本显式锁定。Spring Boot 与 MyBatis-Plus 版本按研发规范选取，前端依赖锁定在 `frontend/package-lock.json`。

## 本地启动

在 Windows 仓库根目录使用 PowerShell，准备 Docker Desktop（Linux 容器）、JDK 21、Maven 3.9.12 和 Node 22.22.0。

1. 运行 `./dev.ps1 backend`。脚本启动 Docker MySQL 8.4 与 Mailpit，等待健康检查通过，再在本机运行 Spring Boot 和 Flyway。
2. 在另一个终端运行 `cd frontend; npm ci; npm run dev`，打开 http://localhost:5173 。
3. 后端健康检查使用 http://127.0.0.1:8080/actuator/health 。前后端分别按 Ctrl+C 停止，然后运行 `.\dev.ps1 stop` 停止数据库并保留数据卷。

单独启动数据库用 `.\dev.ps1 start`。首次启动自动生成 Git 忽略的 `.env`，请保留其中的随机密码。数据库只监听本机，端口冲突时修改 `.env` 中的 WAYGO_DB_PORT 后重启。已初始化的数据卷不会随文件修改自动更新密码。
`.mvn/settings.xml` 将 Maven 仓库指向腾讯云公共镜像，`.mvn/maven.config` 将下载缓存放入仓库忽略的 `.m2/repository`。

## Issue #1 验收环境

在 PowerShell 运行 `./dev.ps1 backend-issue1`，启动独立 Docker MySQL、Mailpit 和本机 Spring Boot。验收邮件可在 http://localhost:8026 查看，开发 SMTP 使用本机 1026 端口。另开终端运行 `cd frontend; npm run dev`，再执行 `& ./.cursor/skills/verify-waygo/run.ps1 issue1`。测试邮件仅发至 Mailpit。邮件令牌使用保存在本机 `.env` 的随机 AES 密钥加密。运行 `./dev.ps1 stop` 停止验收容器。

## 目录

```text
backend/                 Spring Boot 模块化单体
  src/main/java/com/waygo/
    platform/            健康检查及共享平台能力
    identity/            账号与认证
    relation/            用户资料与关系
    trip/                行程与申请
    chat/                 私信与行程群聊
    contact/              联系方式交换
    events/               通知、邮件与待投递事件
    operations/           举报与运营管理

frontend/                Vue 用户端
db/migration/            Flyway 唯一来源，Maven 打包至 classpath:db/migration
docs/                    已确认的需求、设计与研发规范
```

新增业务代码按 `api`、`application`、`domain`、`infrastructure` 分层。跨模块通过应用服务接口协作，禁止跨模块访问 Mapper。

## 检查

- 后端 Windows 使用 `.\verify.ps1`，其他平台使用 `mvn verify`。脚本仅在运行期间过滤 PATH 的隐藏格式字符。测试使用临时 MySQL，不需要开发库密码。
- 前端 `cd frontend; npm ci; npm run lint; npm run build`
- MySQL 集成测试使用 Testcontainers，需要本机 Docker 可用

前端使用 npmmirror。注册、邮箱验证、登录、找回密码、资料设置、头像和公开资料均接入真实 API。受保护路由保留站内目标并由服务端检查邮箱与昵称准入。行程大厅读取真实列表接口并展示空状态，真实行程数据与详情随 Issue #2 实现。/api/v1/health 仅报告进程存活，数据库状态查看 /actuator/health。
