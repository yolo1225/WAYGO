# 主导航与行程

## Sub-features

访客访问发现、我的行程、消息或个人资料时，路由守卫保留目标地址。

## How to get to it (user POV)

使用「主导航」中的「发现」「行程」「消息」「我的」。品牌链接 WAYGO 也前往发现行程。

## Driving it with Playwright

运行 `& ./.cursor/skills/verify-waygo/run.ps1 'protected navigation'`。逐一点击四个链接，检查登录标题始终可见，redirect 分别匹配 /trips、/my-trips、/messages、/profile。轨迹保留每次点击和断言。验证品牌入口时，先用其他导航链接产生不同的 redirect，再点 WAYGO，检查 redirect 变为 /trips。

## Gotchas

当前工作树中即使页面已有展示代码，路由仍只开放访客页。行程搜索、详情、申请、发布以及消息发送无法从当前用户路径验证。验证这些业务时应报告前置条件失败，保留登录重定向的证据，不禁用守卫。
