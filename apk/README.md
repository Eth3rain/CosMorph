# 3D建模部分联调包

Android 8.0+，arm64-v8a，调试签名。安装后打开 AI 助手，输入「A款」体验本地试穿。云端模型需单独配置。

在仓库根目录用 PowerShell 构建和测试

    .\gradlew.bat -PsomaLocal :app:assembleDebug :app:testDebugUnitTest

安卓源码位于 app，电脑预览源码位于 desktop/tryon09，桌面打包脚本需要调整开发机路径。[使用说明及报告](../docs/3D建模部分/)

APK SHA-256  901c61839acb528e7c76668c8b919e02ac0a60db91fca0e6591f03cd0202c039
