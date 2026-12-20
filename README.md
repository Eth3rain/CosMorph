<div align="center">

<img src="app/src/main/res/drawable-nodpi/ic_brand_tag.png" alt="智形幻裁应用图标" width="96">

# 智形幻裁（CosMorph）

**Android · v0.3.0**

**Cosplay, Tailored to You // 让喜欢的角色，穿在自己身上也合身。**

面向大学生 Cosplayer 的 Android 端 AI 服装定制助手

[GitHub](https://github.com/Eth3rain/CosMorph) · [快速体验](#快速体验) · [效果展示](#效果展示) · [核心能力](#核心能力) · [本地构建](#本地构建) · [开发文档](DEVELOPMENT.md)

</div>

## 项目简介

准备出 Cos 时，你可能已经找到了理想的角色立绘，却很难判断那件长外套穿在自己身上会到哪里。按尺码表买，肩宽合适了，衣长未必合适。找人定制，又得把画里的比例说清楚。

**智形幻裁（CosMorph）** 是为 Cosplayer 设计的量体、试穿和制版工具。你可以在首页搜索框下方直接进入这三个模块，也可以点底栏「制衣」。首页快捷入口默认展开，可以随时收起。

接入 Humanet 后，上传正面和侧面全身照即可获取身体尺寸，查看 SOMA 三维人体并复用云端量体记录。制版和试穿支持上传 1～4 张服装参考照，联网时会自动审核，并逐张标出未通过的原因。

本项目为**全国大学生软件创新大赛**参赛作品，围绕「AI 融入日常——面向移动终端的系统级智能体验创新」主题，将手机拍摄、相册选图、触屏勾勒和三维预览串联起来。对话中的体型和款式可以直接带入下一步，减少在相册、尺寸记录和制版工具之间来回切换的操作。

> [!NOTE]
> 固定演示可以离线体验。真实量体和服装审核需要配套后端。当前 Humanet 模式使用固定西装展示制版和试穿效果，上传参考图不会改变样衣款式。

## 快速体验

前往 [GitHub Releases](https://github.com/Eth3rain/CosMorph/releases) 查看发布记录。如果对应版本附有 APK，可直接下载安装。没有安装包时，请按[本地构建](#本地构建)生成调试版。

安装后，点击底栏 **制衣**，打开 **固定演示**，选择 **量体**。每次进入新板块前都要选图，无需配置服务器。

1. **量体**　选择全身照，确认示例数据，查看身体尺寸和三维人体，点击「去试穿」。
2. **试穿**　选择衣服照片，查看同一体型穿上示例服装的效果，点击「去制版」。
3. **制版**　重新选择衣服照片，对照服装效果图查看裁片，了解成衣由哪些部分组成。

> [!TIP]
> 也可以从「试穿」或「制版」直接开始。固定演示使用内置数据，所选照片不会发送到服务器，也不会写入个人记录。关闭开关即可恢复常规流程。

## 效果展示

<table>
  <tr>
    <td align="center" width="50%"><img src="app/src/main/assets/backend/try_on_front.png" alt="示例服装正面效果" width="320"></td>
    <td align="center" width="50%"><img src="app/src/main/assets/backend/try_on_back.png" alt="示例服装背面效果" width="320"></td>
  </tr>
  <tr>
    <td align="center">正面效果</td>
    <td align="center">背面效果</td>
  </tr>
</table>

上图为仓库内置的服装效果图。固定演示中的三维试穿使用预设套装，更换参考图不会改变这套服装。

## 核心能力

| 模块 | 可以做什么 |
| --- | --- |
| 量体与体型管理 | 按拍摄引导准备全身照，查看尺寸和三维人体。保存体型后，可用于不同角色的服装方案。 |
| 款式输入 | 从相册选择角色参考图，或在屏幕上勾勒服装轮廓，再用文字补充领口、袖长等要求。 |
| 三维试穿 | 在手机上转动穿着服装的三维人体，从不同角度查看衣长、轮廓和整体比例。 |
| 服装制版 | 对照效果图查看裁片，和制作者讨论具体款式与修改位置。 |
| 对话与记录 | 在同一段对话中衔接量体、试穿和制版，也可以从已有记录继续。 |
| Cosplay 社区 | 浏览作品展示、教程攻略、求助问答、闲聊同好和漫展活动。当前使用本机演示数据。 |

## 本地构建

从 GitHub 克隆 Android 客户端：

```powershell
git clone https://github.com/Eth3rain/CosMorph.git
cd CosMorph
```

使用 Android Studio 打开仓库根目录，等待 Gradle 同步完成后运行 `app`。构建需要 JDK 17 或更高版本及 Android SDK 37.1，设备需运行 Android 8.0（API 26）或更高版本。

在 Windows PowerShell 中也可以直接构建：

```powershell
# ARM64 真机
.\gradlew.bat assembleDebug

# 同时支持 x86_64 模拟器
.\gradlew.bat assembleDebug -PextraAbi=x86_64
```

生成的安装包位于 `app/build/outputs/apk/debug/app-debug.apk`。

## 文档与开发

客户端使用 Kotlin、Jetpack Compose 和 Material 3 构建界面，使用 SceneView 展示三维模型，通过 OkHttp 与 SSE 接收流式对话结果。

- [开发指南](DEVELOPMENT.md) · 项目结构、功能细节、签名发布与版本变更
- [接入真实后端](DEVELOPMENT.md#接入真实后端) · 对话协议、照片检查、三维模型与账户接口
- [测试](DEVELOPMENT.md#测试) · 单元测试与模拟器验证
- [已知限制](DEVELOPMENT.md#已知限制) · 演示边界、设备兼容性与待验证事项

## 问题反馈

请在 [GitHub Issues](https://github.com/Eth3rain/CosMorph/issues) 中说明应用版本、手机型号、Android 版本、复现步骤和实际结果。请注明是否开启「固定演示」，并从截图和日志中移除个人照片、身体尺寸及访问密钥。
