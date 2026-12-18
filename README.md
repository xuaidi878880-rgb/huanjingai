# 幻境AI

Android 原生首版 0.1.0。

## 当前功能
- OpenAI 兼容接口 AI 对话
- 自定义角色创建与切换
- 本地保存角色和聊天记录
- Base URL、API Key、模型名称配置
- GitHub Actions 自动构建 APK

## 使用方法
安装 APK 后，在「设置」填写 AI 服务商提供的接口地址、API Key 和模型名称。没有有效的 API Key 与可用模型，无法使用云端 AI。

当前版本把 API Key、角色和聊天记录保存在本机应用偏好设置中。暂不支持账号同步、跨设备同步、角色导入导出和独立长期记忆。

推送到 main 分支后，GitHub Actions 自动构建；成功后在 Actions 运行记录的 Artifacts 下载 APK。
