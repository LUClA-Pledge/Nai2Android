# Nai2Android

面向 [Nai2API](https://nai.sta1n.cn/) 的原生 Android 客户端（Compose，minSdk 29 / targetSdk 35）。

生成结果本地优先：先落在创作页预览，确认归档后才写入应用图库，可随时导出到系统相册。密钥经 Android Keystore 加密保存，生图记录、历史与预设全部存储在设备本地。

## 功能

**生图工作流**

- 完整的生成参数：prompt / tag 分块填写（角色、服饰、动作、构图），artist、反向提示词、采样器、画幅、步数、Scale、CFG
- 1–4 张并发生成，排队状态轮询、客户端取消、额度刷新
- 结果预览 → 归档到应用图库 → 导出系统相册（可重复导出），全流程可回溯
- 风格库：拉取社区风格预设并本地缓存，一键带入 artist、正反向提示词与生成参数

**图库**

- 按时间正序/倒序、收藏、归档 tag 筛选；图片 ID 定位
- 详情页展示完整生成参数，可修改归档 tag、查看导出次数
- 左右滑动切换图片（跟手动画），支持全屏双指缩放

**自然语言生图（GPT 页）**

- 兼容 OpenAI 图片生成格式的任意供应商（名称 / 接口地址 / 模型 / API Key）
- 上传参考图切换为图生图模式；生成历史保存在本机
- 内置 LLM 改图助手与 MCP 工具调用

**预设与数据**

- 自定义预设（名称、tag、artist、反向提示词），创作页一键套用
- 全量数据导出 / 导入（数据库、图库记录、预设、图片文件、生图历史），换机迁移后可一键修复历史中的绝对路径

## 快速开始

1. 打开「设置」，填写站点地址与 `STA1N-...` 访问密钥
2. 回到「创作」，选预设或直接编辑 prompt，点生成
3. 完成后在预览区确认，归档到应用图库或导出到系统相册

「GPT」页可切换到自然语言生图：先添加一个兼容供应商，输入画面描述即可生成。

## 构建

仓库自带 Gradle Wrapper，无需单独安装 Gradle：

```powershell
# debug / release APK
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:assembleRelease
# 单元测试
.\gradlew.bat :app:testDebugUnitTest
```

macOS / Linux 使用 `./gradlew`。CI 为 GitHub Actions（`.github/workflows/android-build.yml`）：推送至 `main` / `master` 或手动触发后，自动跑单元测试并上传 debug APK 产物。

## 说明

- 应用不提供站点的「密钥融合」操作，避免误合并额度造成不可逆影响
- 本项目为个人项目，Nai2API 为第三方服务，与本应用无关联
