# 幻境AI

幻境AI 是一款独立开发的 Android AI 角色互动应用，采用 Kotlin + Jetpack Compose。

## 当前版本：0.2.0

- 多角色卡：创建、编辑、删除角色，支持简介、性格、背景场景、开场白、示例对话和额外指令。
- 独立会话：每个角色分别保存聊天记录。
- 世界书：维护关键词和背景内容，命中关键词时自动注入当前对话上下文。
- 角色卡 JSON：支持 Character Card V2（chara_card_v2 / 2.0）基础字段导入和导出，导入时读取内嵌 character_book 条目。
- AI 接口：支持 OpenAI 兼容的 Base URL、API Key 和模型名称。

## 构建 APK

仓库配置了 GitHub Actions。向 main 分支推送代码后，工作流会尝试构建 Debug APK，并上传名为 `huanjingai-debug-apk` 的构建产物。

也可以在 GitHub 仓库的 Actions 页面手动运行 **Build Android APK**。构建成功后，进入对应运行记录的 Artifacts 下载 APK 压缩包，解压后安装 `app-debug.apk`。

## 注意

- 使用 AI 对话需要自行配置可用的模型服务商、API Key 和模型名称；应用本身不附带免费模型额度。
- API Key 当前保存在本机应用配置中，不应分享应用数据备份。
- 当前版本是功能基础版，尚未实现云端账号同步、跨设备同步、流式输出、图片生成和高级记忆。
- 本项目独立实现公开可观察的通用功能与公开角色卡格式，不复制第三方平台私有代码、品牌素材或用户数据。
