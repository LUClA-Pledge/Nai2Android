# Nai2Android

[Nai2API](https://nai.sta1n.cn/) 的原生 Android 客户端，基于 Jetpack Compose + Material 3（minSdk 29 / targetSdk 35）。

---

## 功能

- **创作**：按角色、服饰、动作、表情、构图分块填写 tag，支持 artist、反向提示词、`V4.5 / V5` 模型、画幅（含 2K / 4K）、采样器等完整参数；支持 1–4 张并发生成和请求体预览。
- **图库**：图片先留在创作页预览，确认后再归档进应用图库，按需导出到系统相册。支持按提示词 / tag / ID 搜索、收藏、归档 tag 分类、2–6 列切换和批量操作，点开可左右滑动看图和双指缩放。
- **预设**：保存常用的 tag、artist 和反向提示词，创作页一键套用。
- **LLM 助手**：内置对话助手，可直接读写生成表单、触发出图、查看和整理图库，支持视觉模型附带图片，也支持 Agent Skills 和外部 MCP 工具。
- **设置与备份**：支持深浅色 / 跟随系统、OLED 纯黑和多套配色；密钥经 Android Keystore 加密存储，数据支持 `.zip` 全量导出与导入。

---

## 构建

```powershell
.\gradlew.bat :app:assembleDebug      # Debug APK
.\gradlew.bat :app:assembleRelease    # Release APK
.\gradlew.bat :app:testDebugUnitTest  # 单元测试
```

macOS / Linux 使用 `./gradlew`。

- 在根目录创建 `local.properties`，写入 `sdk.dir=你的Android_SDK路径`。
- 需要正式签名的话在根目录放 `keystore.properties`（已被 `.gitignore` 忽略），不配会生成未签名包。

---

## 快速开始

1. 打开「设置」，填好站点地址和 `STA1N-...` 密钥。
2. 在「创作」页选预设或填提示词，点生成。
3. 出图后归档到「图库」，需要的话导出到系统相册。

---

个人项目，不提供站点的「密钥融合」功能，与 Nai2API 官方无关。
