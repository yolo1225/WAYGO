# 通用文件存储接口

本轮按用户确认，将文件操作抽象为后端共用的 `StoredFileService`，不新增面向用户的通用上传下载 HTTP 入口，不新增聊天文件传输页面。所有业务复用同一组 local/OSS 适配器和同一个 OSS 客户端，不自行调用 SDK。

## 使用方式

业务 Service 注入 `com.waygo.storage.service.StoredFileService`：

```java
// input 为业务持有的 InputStream，调用方负责关闭。
StoredFile file = files.upload("reports", input, "application/pdf");
// 业务记录保存 file.key()、file.contentType()、file.size()。
// 下载、删除前，先通过业务记录核对调用人的权限，不能直接信任客户端传入的文件键。
DownloadedFile downloaded = files.download(file.key());
files.delete(file.key());
```

- `upload(business, input, contentType)`：服务端指定业务命名空间，仅允许小写字母开头及字母数字、下划线、连字符，最多 64 字符。生成 `<business>/<UUID>.<扩展名>`，不采用用户文件名。
- 支持 `image/png`、`image/jpeg`、`application/pdf`，通过声明类型与文件头匹配做基础校验；空文件、类型不符返回 400，不支持类型 415，超过 20 MiB 返回 413。文件头校验不等于完整格式解析、恶意内容扫描或 PDF 净化，业务场景如需额外校验仍需接入相应规则。
- `download(key)`：返回实际文件字节和与生成扩展名对应的内容类型；最大读取 20 MiB。接口当前面向小文件，有界缓冲到内存，不支持大视频、分片或 HTTP Range。
- `delete(key)`：幂等删除；对象缺失下载为 404，存储故障为 503。上传遇到不确定结果记录 `FILE_UPLOAD_UNCERTAIN key=...`，不盲目删除；业务在文件上传成功而业务记录保存失败时，应核对引用后调用 delete 补偿。
- 不返回公网 URL。业务 Controller 如需返回文件，应设置 `Cache-Control: no-store`、`X-Content-Type-Options: nosniff`；附件优先以 attachment 下载，不把用户文件作为本站可执行内容直接呈现。

## 配置与兼容

| 配置 | 默认值 | 用途 |
| --- | --- | --- |
| WAYGO_STORAGE_PROVIDER | local | 统一选择本地或 OSS |
| WAYGO_STORAGE_DIRECTORY | .data/files | 共用文件本地目录 |
| WAYGO_FILES_PREFIX | files/ | 共用文件 OSS 根前缀 |
| WAYGO_AVATAR_DIRECTORY | .data/avatars | 旧头像本地目录，保持兼容 |
| WAYGO_OSS_PREFIX | avatars/ | 旧头像 OSS 前缀，保持兼容 |

例如报告 PDF 对象为 `files/reports/<UUID>.pdf`。头像继续使用 `/me/avatar`，保持 JPEG/PNG、2 MiB、服务端重编码、权限和 URL 不变；它复用相同底层适配代码，兼容层只保留头像 PNG 键及 80 MiB 重编码结果读取上限。头像迁移工具只迁移头像，不会扫描或修改通用文件。

RAM 用户可授权同一 Bucket 的 `avatars/*` 和 `files/*`，也可授权专用于 WAYGO 的整个 Bucket 对象范围；与文件格式无关。生产 Compose 已增加 WAYGO_FILES_PREFIX 透传。不同环境使用独立 Bucket 或互不重叠的前缀；不要将通用文件前缀改为头像前缀。

业务文件的所有者、关联业务、留存时间和共享权限由接入业务的数据模型定义。当前不增加公共文件表，不允许仅凭持有文件键绕过业务鉴权，不改变 PRD 中首版暂不提供聊天文件传输的约定。

## 验证

`StoredFileServiceTest` 覆盖 PDF 完整往返、命名空间、删除幂等、旧头像隔离、类型伪装/空文件/超限、OSS Content-Type 与禁止覆盖、故障映射和读取边界。旧头像与迁移测试继续编译，并复用改造后的适配器。业务测试按工作区约定由用户执行，工程入口为 `./check.ps1 backend`。


本次实际验证：`./check.ps1 backend` 最终通过（生产与测试源码编译、Spotless、8 条架构/编码工程规则和打包）；`git diff --check` 与占位环境下 Compose 配置合并检查通过。最终日志 `target/waygo-verification/oss-storage/shared-final-engineering.log`。新增及既有业务测试、真实 OSS、数据库集成与浏览器验收未执行，未发布。
