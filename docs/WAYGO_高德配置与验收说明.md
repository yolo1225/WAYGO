# 高德地点联想配置

## 配置入口

服务器统一在 /opt/waygo/.env 中填写高德配置。无需服务器前端源码或前端 .env 文件。浏览器启动地点组件时通过已登录接口 GET /api/v1/client-config 获取运行时配置。该接口继承 API 的 no-store 策略，只返回明确允许公开的高德 Web 端参数，不返回数据库、OSS 等服务端凭据。

```dotenv
WAYGO_AMAP_ENABLED=false
WAYGO_AMAP_FORM_USE_ALLOWED=false
WAYGO_AMAP_WEB_KEY=
WAYGO_AMAP_SECURITY_CODE=
```

前两项设为 true 才启用，默认不加载高德脚本。FORM_USE_ALLOWED 表示已确认候选展示、回填、检索及搜索网址、草稿和公开行程名称使用许可。填写同一高德 Web 端（JS API）Key 与对应安全密钥，并在高德控制台限制域名。这两项会返回给已登录浏览器，不应填写 Web 服务 Key 或其他服务端秘密。

模板为 deploy/amap.env.example。开发机同样使用仓库根 .env，dev.ps1 backend 会导入高德参数。旧的 VITE_AMAP_* 配置已不读取。

## Docker Compose 与生效方式

.env 用于 Compose 变量替换，只有明确映射到 backend.environment 的变量才会进入容器。部署脚本上传 deploy/compose.amap.yaml 为服务器 compose.amap.generated.yaml，与现有 compose.yaml、可选 compose.oss.yaml 一起使用。该生成文件由发布脚本维护，实际配置值仍只写服务器根 .env。部署不覆盖根 .env。

首次需发布包含运行时配置接口的新 JAR 与前端产物。后续修改 .env 的值无需重建前端，使用完整 Compose 文件集合重建 backend 容器，再刷新浏览器。

```bash
cd /opt/waygo
# 已使用 OSS 时保留 compose.oss.yaml，未使用时移除此项。
docker compose --env-file .env -f compose.yaml -f compose.amap.generated.yaml -f compose.oss.yaml up -d --no-deps --force-recreate backend
```

仅 restart 不会重新注入变更的环境变量。开发机修改根 .env 后重新运行 dev.ps1 backend 并刷新页面。不要把整份根 .env 放入静态文件目录。

## 功能范围与验收

大厅、发布与编辑共用地点联想，地图仅在发布/编辑点击后创建。应用不保存高德 POI 编号、坐标或地址，位置仅用于当前页面确认，点选名称仍按现有文字字段提交。刷新、恢复草稿及详情页没有可靠位置时不提供地图入口。

工程检查为 ./check.ps1。浏览器入口为 `& ./.cursor/skills/verify-waygo/run.ps1 issue18`，复用公共隔离环境。测试在供应商边界模拟运行时配置与 SDK，另有真实 API 契约用例检查登录、no-store 和明确字段投影。业务验收及真实高德服务尚未执行，不能将工程检查视为 Issue #18 完整验收。
