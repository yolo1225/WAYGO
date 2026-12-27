# WAYGO 头像 OSS 存储迁移与恢复

## 实现与边界

生产通过 `WAYGO_STORAGE_PROVIDER=oss` 使用阿里云 OSS；本地默认 `local`，继续使用 `WAYGO_AVATAR_DIRECTORY`（默认 `.data/avatars`）。测试启动器显式选用 local，不读取生产 OSS。接口、前端、数据库结构不变，`user_profile.avatar_key` 仍保存随机 PNG 文件名；OSS 路径为 `${WAYGO_OSS_PREFIX}${avatar_key}`，默认 `avatars/`。

身份模块继续负责会话、双向拉黑和图片校验，存储模块只处理文件。上传保持 JPEG/PNG、2 MiB、最大边长 4096，服务端重编码为 PNG。重编码结果可能大于原始 JPEG，读取上限为 80 MiB。OSS 对象和 HTTP 头像响应均设为 no-store，不向客户端返回 OSS URL 或签名地址。

写入先保存新对象，再更新数据库。存储失败不更新数据库；数据库失败时先查询引用，确认新键未被当前资料引用才删除。查询或删除失败记录 `AVATAR_CLEANUP_PENDING key=...`，交由运维核对；写入超时可能已在远端完成，记录 `AVATAR_UPLOAD_UNCERTAIN key=...`。这些键应进入运维待处理记录，只在确认无任何数据库引用后清理。日志不携带 SDK 异常、凭据或图像。历史头像不自动删除。

## OSS 与配置

1. 创建与服务器同地域的**私有** Bucket，开启阻止公共访问，禁止公共 ACL 与公共读 Bucket Policy。Bucket 由运维创建，应用不执行创建、修改 ACL 或 Bucket 管理操作。
2. 为应用创建专用 RAM 身份，只允许该 Bucket `avatars/*` 下的 `oss:GetObject`、`oss:PutObject`、`oss:DeleteObject`。资源为 `acs:oss:*:*:<bucket>/avatars/*`；更换前缀时同步调整资源。迁移工具不需要 ListBucket、修改 ACL 或数据库写权限。
3. 凭据使用服务器环境变量 `OSS_ACCESS_KEY_ID`、`OSS_ACCESS_KEY_SECRET`，可选 `OSS_SESSION_TOKEN`。STS 环境凭据须在过期前更新并重建应用客户端；本实现不自动刷新环境变量中的 STS 令牌。不得使用主账号凭据或将实际值提交 Git。
4. Endpoint 必须为 HTTPS 的 OSS 服务地址；生产同地域可用内网 Endpoint，迁移执行机器必须能访问。Region、Bucket、前缀均由环境指定。OSS 模式缺少配置或凭据会启动失败，不回退到本地。

配置模板见 `deploy/oss.env.example`。默认连接超时 5000ms、读取超时 10000ms、最多重试 2 次（配置允许 0–3 次）；错误码通过应用转换，不把 SDK 错误体传给用户。

| 接口/情况 | HTTP / code |
| --- | --- |
| 文件缺失、无头像或因拉黑不可见 | 404 / NOT_FOUND |
| OSS 超时、拒绝访问、Bucket 错误、读取故障 | 503 / STORAGE_UNAVAILABLE |
| 数据库头像键更新失败 | 503 / AVATAR_SAVE_UNAVAILABLE |
| 暂停上传 | 503 / AVATAR_UPLOAD_PAUSED |
| 原有图片格式、大小、内容校验 | 保持 415、413、400 |

## 迁移前准备

先发布支持双存储的版本，保持 local。迁移操作需要维护窗口，所有后端实例均设置 `WAYGO_AVATAR_UPLOAD_ENABLED=false` 并重建容器；确认上传接口返回 AVATAR_UPLOAD_PAUSED，读取仍正常。等待已开始的上传请求完成，再备份数据库与头像目录。仅设置工具进程环境变量不等于已暂停线上上传。

核对线上应用的实际配置、工作目录和 Docker 挂载来源，不能凭默认相对目录推断源路径。本地历史上可能同时存在仓库根目录 `.data/avatars` 与 `backend/.data/avatars`，可使用多个 `--source` 合并检查。需要迁移的目录必须完整，所有文件为合法 PNG 文件键的普通文件；符号链接、子目录、非法文件名都阻止迁移，不静默跳过。

维护进程另外注入 `WAYGO_DB_URL`、`WAYGO_DB_USERNAME`、`WAYGO_DB_PASSWORD`，建议专用只读数据库账号。URL 必须能从维护进程访问；容器内部数据库主机名不能直接供宿主机进程使用。工具仅 SELECT 当前头像引用，不启动 Spring、HTTP、调度器或 Flyway。数据库连接与 SDK 错误不输出原始异常。

## 预检、上传与校验

构建 JAR 使用后端工程门禁生成的 `backend/target/waygo-backend-0.1.0-SNAPSHOT.jar`。PowerShell 示例从仓库根目录执行，实际环境变量在安全的服务器会话中注入，脚本不自动加载 `.env`：

```powershell
# 默认预检，只读取源文件/数据库/OSS，不写对象；本地生成独立 TSV 报告。
.\migrate-avatars.ps1 -Source @('.data/avatars', 'backend/.data/avatars')

# 线上已暂停所有头像写入后，维护进程也设置暂停标记。
$env:WAYGO_AVATAR_UPLOAD_ENABLED = 'false'
.\migrate-avatars.ps1 -Source @('.data/avatars') -Execute -UploadsPaused
```

Linux 服务器直接运行同一个独立入口，路径替换为实际值：

```bash
java -Dloader.main=com.waygo.storage.migration.AvatarMigration \
  -cp app.jar org.springframework.boot.loader.launch.PropertiesLauncher \
  --direction upload --source /actual/avatar-directory \
  --report /secure-backup/avatar-upload-preflight.tsv

# 使用新的报告路径，不覆盖旧报告。
java -Dloader.main=com.waygo.storage.migration.AvatarMigration \
  -cp app.jar org.springframework.boot.loader.launch.PropertiesLauncher \
  --direction upload --source /actual/avatar-directory \
  --report /secure-backup/avatar-upload-execute.tsv --execute --uploads-paused
```

完整预检通过后才开始上传：核对所有本地文件的大小与 SHA-256、所有数据库引用都有源文件、多个源目录同名文件内容一致、OSS 已有对象与源文件一致。存在内容冲突时不覆盖，数据库引用缺失时不开始上传。工具迁移全部本地头像，包括尚未被资料引用的历史文件。

执行中每次写入均禁止覆盖；上传后再次逐个下载校验大小及 SHA-256，并复查本地文件清单和数据库引用是否发生变化。不以 ETag 代替 SHA-256。中途失败可保留已上传对象并重复运行，内容一致的跳过；不要手动覆盖冲突对象。

报告逐项记录 key、字节数、SHA-256、是否被引用、校验状态，末尾汇总文件数及总字节数。报告文件采用 CREATE_NEW，不允许覆盖。**只有最终报告包含 `RESULT=VERIFIED` 且退出码为 0 才允许切换**；2 表示预检有待迁移对象，1 表示失败。报告缺少最终结果视为失败。预检若全部对象已存在并验证一致，也可以返回 VERIFIED；仍须保持维护窗口直至切换完成。

## 生产切换

仓库中的 `docker-compose.yml` 只有开发数据库，实际生产 `compose.yaml` 位于服务器。将 `deploy/compose.oss.yaml` 安装为生产目录下的 `compose.oss.yaml`，在服务器 `.env` 填写模板中的真实参数，并保持 `WAYGO_AVATAR_UPLOAD_ENABLED=false`。

```bash
docker compose --env-file .env -f compose.yaml -f compose.oss.yaml config >/dev/null
docker compose --env-file .env -f compose.yaml -f compose.oss.yaml up -d --force-recreate backend
```

`deploy.ps1` 会在服务器存在 `compose.oss.yaml` 时自动合并它；不会自动上传该文件或机密配置，避免普通代码发布提前切换存储。环境变量写在 `.env` 但未透传到 backend 容器不会生效，必须使用覆盖文件或等价的生产 Compose environment 配置。不要将展开后的 Compose 配置输出到日志。

切换后先验证本人及他人头像、未登录限制、拉黑双方不可读、本人仍可读、解除拉黑恢复。然后恢复 `WAYGO_AVATAR_UPLOAD_ENABLED=true`、重建 backend，验证新上传与再次读取，确保旧文件仍可读。观察头像接口 404/503、上传维护码、补偿日志及 OSS 请求错误。仅应用存活探针通过不代表 OSS 联通或权限验收通过。

迁移和验收完成后，移除生产基础 Compose 中**仅头像目录**的挂载以及旧目录配置，保留其他数据卷；覆盖文件不能自动删除基础文件已有挂载。本次 `deploy.ps1` 已取消无条件创建头像目录。备份目录保留至少 14 天，不执行自动删除。

## 回滚与备份恢复

恢复上传前发生问题，可保持停写、移除或停用 OSS 覆盖文件、恢复 local 配置和原头像挂载，重建后验证再开放上传。

**恢复上传后**不能直接切回旧目录：先在所有实例停写并等待在途上传结束，再从当前数据库引用反向恢复到本地目录：

```powershell
.\migrate-avatars.ps1 -Direction restore -Destination '.data/avatars-restored'
.\migrate-avatars.ps1 -Direction restore -Destination '.data/avatars-restored' -Execute -UploadsPaused
```

Linux 使用上述 Java 入口加 `--direction restore --destination /actual/restored-avatars`。恢复使用当前数据库引用，覆盖 OSS 切换后的新头像；先完整检查 OSS 文件和本地冲突，再写入目标目录。已有相同文件跳过，不同内容阻止覆盖。完成后逐个验证本地内容并复查数据库引用。使用 VERIFIED 报告确认恢复成功，将该目录挂载到 local 实例，再切换配置。失败时继续停写，不删除 OSS 数据。

日常备份继续保存数据库；OSS 开启版本控制，并配置隔离备份或复制及对应恢复演练，留存至少 14 天，不能只依赖本地旧目录或把版本控制当作独立备份。按数据库备份中的文件键核对可恢复的 OSS 对象；本实现不删除历史头像，常规替换不会破坏较早数据库快照的引用。备份生命周期不得提前清理仍可能被数据库备份引用的对象。恢复环境继续遵循架构文档的会话、通知与邮件隔离要求。

## 测试与交付状态

ST-01–ST-06 见测试覆盖矩阵。新增本地适配、OSS 替身、头像故障与补偿、双向迁移测试；Issue1 API 回归增加 no-store 与双向拉黑权限检查。所有业务测试源码已补充，本次不自动执行业务/集成/浏览器测试。

用户可定向运行单元测试：

```powershell
mvn -B -pl backend -am '-Dtest=LocalFileStorageTest,OssFileStorageTest,AvatarStorageTest,AvatarMigrationTest' '-Dsurefire.failIfNoSpecifiedTests=false' test
```

真实 OSS 验收仅显式设置 `WAYGO_OSS_ACCEPTANCE=true` 时启用 OssStorageIT；必须提供与生产 Bucket 不同的 `WAYGO_OSS_TEST_BUCKET`，以及以 `acceptance/` 开头、以 `/` 结尾的 `WAYGO_OSS_TEST_PREFIX`。凭据需授权此测试资源，测试会再追加随机子目录，验证读写、禁止覆盖、匿名访问被拒绝、删除和缺失对象，并在 finally 清理测试对象。仅部署环境由用户执行：

```powershell
mvn -B -pl backend -am '-Dtest=ArchitectureTest,JavaConventionTest' '-Dit.test=OssStorageIT' '-Dfailsafe.failIfNoSpecifiedTests=false' verify
```

浏览器权限与上传回归沿用 `& ./.cursor/skills/verify-waygo/run.ps1 issue1` 和 issue5 的既有隔离环境。本次未连接 OSS、未迁移生产文件、未发布部署。实际工程检查结果与报告路径在交付说明中单独列出。


### 本次实际工程检查

- `mvn -B -pl backend -am com.diffplug.spotless:spotless-maven-plugin:3.2.1:apply`：格式化完成。
- `./check.ps1 backend`：最终通过，含生产与测试源码编译、Spotless、ArchitectureTest、JavaConventionTest 和生产 JAR 打包；仅运行 8 条工程规则检查，未运行业务测试。
- PowerShell Parser 静态检查 `migrate-avatars.ps1`、`deploy.ps1`、`dev.ps1`；`node --check .cursor/skills/verify-waygo/issue1.spec.mjs`；`git diff --check`：通过。
- Compose 使用合成 backend 基础配置与占位凭据执行 `config --format json`：合并通过，未连接 Docker 守护进程或生产环境。
- `jar tf`：确认 PropertiesLauncher 与 AvatarMigration 独立入口均已打包。
- 工程日志：`target/waygo-verification/oss-storage/engineering.log`；静态检查记录：同目录 `static-checks.txt`。未进行真实 OSS 联通、迁移、恢复演练、浏览器验收或发布。


### 通用文件扩展

后续业务统一使用 StoredFileService 上传、下载、删除，支持 JPEG/PNG/PDF，20 MiB；新增 WAYGO_FILES_PREFIX（默认 files/）和本地 WAYGO_STORAGE_DIRECTORY（默认 .data/files）。旧 WAYGO_OSS_PREFIX 继续表示头像前缀，不能通过改这个配置移动旧头像。RAM 授权应覆盖通用文件前缀。头像迁移命令仍只处理头像，通用文件需纳入日常备份。参见 [通用文件存储接口](WAYGO_通用文件存储接口.md)。
