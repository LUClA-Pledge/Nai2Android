# Nai2Android

一个面向 [Nai2API](https://nai.sta1n.cn/) 的原生 Android 客户端（Jetpack Compose + Material 3，`minSdk 29 / targetSdk 35`）。

生成结果本地优先：先落在创作页预览槽位，确认归档后写入应用图库，并可按需导出到系统相册；访问密钥经 Android Keystore（AES-GCM）加密保存在本机。

---

## 核心功能

### 1. 创作工作台
- **分块提示词与完整参数**：支持按「角色 / 服饰 / 动作 / 表情 / 构图」分块填写 tag（发送时自动拼接），并可独立配置 artist、反向提示词、模型（`V4.5 完整版` / `V5 完整版`）、画幅（含 `2K / 4K` 档位）、采样器、步数、Scale 与 CFG。
- **并发队列与预览槽位**：支持 1–4 张并发提交、排队状态轮询、客户端取消与额度实时刷新；新提交任务先以占位槽位呈现，出图后原位替换，最多保留最近 12 张预览。
- **快捷预设与请求预览**：顶部可一键套用自定义预设并继续微调；支持在提交前预览实际发送的 JSON 请求体。
- **归档与复用**：预览结果支持归档到应用图库或直接导出到系统相册（`Pictures/Nai2API`）。

### 2. LLM 改图助手、Skills 与 MCP
- **内置工具调用**：支持 `get_generation_form`、`update_generation_form`、`generate_images`、`list_gallery_images`、`get_gallery_image`、`set_archive_tags`、`list_presets`、`get_generation_status`、`list_skills` 与 `read_skill`。
- **多轮对话与识图**：支持自定义供应商、思考开关与推理强度、上下文轮数、自定义 System Prompt、对话历史持久化、Token 用量统计，以及在支持视觉的模型中附加图库图片。
- **扩展能力**：支持导入/管理 Agent Skills（按需读取）与外部 MCP 服务器工具（`mcp_` 前缀自动接入）。

### 3. 图库与历史兼容
- **多维筛选与排序**：支持按提示词 / tag / ID 检索、收藏筛选、归档 tag 分类浏览、正序/倒序切换与 2–6 列网格调节。
- **独立 `GPT生成` tag 与旧数据迁移**：原内置 GPT 生图模块已移除；设备本地或旧版 ZIP 备份中的 `gpt-history/` 图片会在启动或导入时自动合并至总图库，并统一打上 `GPT生成` tag 置顶筛选。
- **详情与批量操作**：纯图圆角卡片搭配玻璃徽章；支持长按多选与底部悬浮毛玻璃操作栏（全选、批量导出、批量删除）；详情页支持左右滑动翻页、全屏双指缩放、编辑归档 tag、查看完整生成参数与一键复用至创作页。

### 4. 设置、主题与数据备份
- **顶部导航与工具抽屉**：`创作 / 图库 / 预设 / 设置` 采用 `HorizontalPager` + 滑动分段控件切换，右侧展示当前余额徽章；左侧抽屉汇总当前模型、余额与快捷入口。
- **主题与外观**：支持浅色 / 深色 / 跟随系统、OLED 纯黑深色背景，以及 6 套配色预设（画室黑白 / 静谧靛蓝 / 森野翠绿 / 珊瑚朱红 / 暖阳琥珀 / 暮光紫罗兰）。
- **全量备份与恢复**：支持导出/导入包含数据库、图库图片与预设的 `.zip` 备份包，并兼容导入旧版含 `gpt-history/` 的备份。

---

## 本地存储结构

- 图库记录与预设：SQLite 数据库 `nai2android.db`（`image_records` / `presets` 表）
- 应用图库图片：`files/gallery/`（旧版 GPT 图片迁移后统一复制至此并命名为 `gpt_<id>_<index>.<ext>`）
- 创作页临时预览：`files/generation-previews/`（退出或清理时自动回收）
- 旧版 GPT 历史迁移标记：`files/gpt-history/index.json.migrated`
- 密钥与配置：访问密钥经 Android Keystore 加密存储于 `nai2android_secure_settings`；站点地址、模型与外观设置存于 `nai2android_app_settings`；LLM / MCP 配置存于 `llm_assist` / `mcp_servers`

---

## 构建与运行

仓库自带 Gradle Wrapper，无需单独安装 Gradle（macOS / Linux 使用 `./gradlew`）：

```powershell
.\gradlew.bat :app:assembleDebug        # 构建 Debug APK
.\gradlew.bat :app:assembleRelease      # 构建 Release APK（已启用 R8 与资源压缩）
.\gradlew.bat :app:testDebugUnitTest    # 运行单元测试
```

1. **Android SDK**：在根目录创建 `local.properties` 并指向本机 SDK：
   ```properties
   sdk.dir=你的Android_SDK路径
   ```
2. **Release 签名（可选）**：如需正式签名构建，可在根目录配置 `keystore.properties`（已被 `.gitignore` 忽略），未配置时将生成未签名包；混淆规则见 `app/proguard-rules.pro`。
3. **CI**：GitHub Actions（`.github/workflows/android-build.yml`）会在推送至 `main` / `master` 或手动触发时运行单元测试并上传 Debug APK 产物。

---

## 快速上手

1. 打开 **设置**，填写站点地址与 `STA1N-...` 访问密钥，按需调整主题与配色。
2. 回到 **创作**，选择预设或分块填写 prompt / tag，点击生成。
3. 出图后在预览区确认，归档到 **图库** 或导出至系统相册；如需筛选迁移过来的旧版 GPT 图片，直接点击图库顶部的 `GPT生成` tag 即可。

---

## 说明

- 应用不提供站点的「密钥融合」操作，避免误合并额度造成不可逆影响。
- 本项目为个人项目，Nai2API 为第三方服务，与本应用无关联。
