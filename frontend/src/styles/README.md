# 样式入口与职责

`tokens.css` 是唯一全局样式入口，按现有级联顺序引入各模块。重构只增加换行并移动连续片段，已核对 CSS token 和顺序一致。

| 模块 | 职责 |
| --- | --- |
| foundation.css | 设计变量、重置、基础元素 |
| shell.css | 容器、导航与页面标题 |
| controls.css | 按钮、链接与基础操作 |
| discovery.css | 发现搜索、筛选与行程卡片 |
| surfaces.css | 详情/表单表面、加载反馈与工作区 |
| messages.css | 会话、聊天、通知 |
| profiles.css | 资料、账号与认证 |
| dialogs.css | 确认框与面板 |
| motion.css | 已有转场与交互反馈 |
| responsive.css | 既有断点覆盖与减少动态效果 |
| components.css | 既有后置组件覆盖、连接状态、Toast 与危险按钮 |

组件专属样式仍靠近 `.vue` 组件维护。跨模块调整时保持入口顺序；不要通过随意重排导入修复优先级。
