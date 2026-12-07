# 第三方组件与许可

项目原创代码、脚本和文档采用 Apache License 2.0。下列外部材料保留各自许可，项目 LICENSE 不改变其权利或限制。应用名称和第三方商标不因代码许可而转让。

## MobileFaceNet 模型

- 使用文件：`app/src/main/assets/mobile_face_net.tflite`。
- 下载来源：`https://github.com/Yuvraj9198/RealtimeFaceRecognition/blob/master/app/src/main/assets/mobile_face_net.tflite`。
- 上游仓库声明：MIT，Copyright (c) 2025 Yuvraj Kaushik。
- 原始许可：`mobilefacenet-MIT.txt`。本地模型与该下载来源文件的 SHA-256 均为 `b67366e085ec9f6c2afb05c10397a46edeb823367abaec77f64f5ce946ac2847`。
- 这里记录下载来源及其声明，不据此声称模型训练数据或更早的模型权重来源也已完成独立权属审核。模型不改为 Apache-2.0。

## 测距思路参考

- 来源：`https://github.com/philiiiiiipp/Android-Screen-to-Face-Distance-Measurement`。
- MIT，Copyright (c) 2018 Philipp Beau，保留 `distance-MIT.txt`。
- 仅参考按个人标定及眼间距估算距离的思路，未复制其旧 Android 应用实现。

## AndroidX、CameraX、LiteRT 与其他运行依赖

- 实际版本、依赖坐标及许可见 `DEPENDENCY_LICENSES.txt`，从当前发布构建的 `releaseRuntimeClasspath` 解析，当前共 81 项；生成用的 JSON 清单仅保留在本地。
- 大多数 AndroidX/CameraX、LiteRT、Kotlin、协程、数据传输与注解组件由各自上游按 Apache-2.0 发布。
- CameraX camera-core 的实际 POM 使用 BSD License 声明，保留其 AAR 内原始许可；LiteRT 原始 LICENSE 含多项内部第三方声明，不能全部简化为 Apache-2.0。
- `DEPENDENCY_LICENSES.txt` 保留实际 POM 许可及运行 AAR/JAR 中收集到的 LICENSE/NOTICE 原文，包含内部第三方组件声明。
- `auto-value-annotations:1.6.3`、`listenablefuture:1.0` 和 `javax.inject:1` 的当前 POM 未列许可；分别保留 Google Auto 原始 Apache-2.0 正文、Guava 原始 Apache-2.0 正文与 JSR-330 原始源码版权头。项目根目录 LICENSE 提供完整 Apache-2.0 正文。
- 原文补充文件：`auto-value-Apache-2.0.txt`、`guava-Apache-2.0.txt`、`javax-inject-source-header.txt`、`protobuf-BSD.txt`。
- 原始来源：`https://github.com/google/auto/blob/auto-value-1.6.3/LICENSE.txt`、`https://github.com/google/guava/blob/master/LICENSE`、`https://github.com/javax-inject/javax-inject/blob/master/src/javax/inject/Inject.java`、`https://github.com/protocolbuffers/protobuf/blob/v25.3/LICENSE`。

## Google ML Kit 和 Google SDK

- ML Kit face-detection 16.1.7、common、vision-common、vision-interfaces 及相关 Play services 人脸组件的 POM 指向 **ML Kit Terms of Service**。
- Google play-services-base、basement、tasks 与 ODML image 的 POM 指向 **Android Software Development Kit License**。
- 适用条款：`https://developers.google.com/ml-kit/terms`、`https://developers.google.com/terms`、`https://developer.android.com/studio/terms`。
- 它们是独立条款的 SDK/模型，不因此项目使用 Apache-2.0 而转为开放源代码，也未将其内部实现重新授权。APK 仍是包含这些组件的混合许可发行物。
- ML Kit 官方说明图像与结果在设备端处理；SDK 在有网络能力的集成中可能处理性能和使用指标。本应用移除互联网权限并随附离线人脸模型，不将输入图像上传。若未来修改联网权限或 SDK 集成，应重新评估隐私披露。

## 图标与构建工具

- 安卓桌面图标由项目所有者提供的原图缩放、留白生成，原始设计图不随公开源码附带。未宣称原图第三方来源的权属已被独立核实，也未以项目 LICENSE 覆盖他人可能保留的权利。
- 公开源码及发布 APK 不附带人脸照片和本地测试素材。
- Gradle Wrapper、构建工具与测试依赖保留各自原始许可；它们不作为本应用的运行功能组件。新增或更新外部材料时须更新本说明与原始许可。

## 分发说明

发布源码时保留 LICENSE、NOTICE 和 licenses/。发布 APK 时，构建会自动把上述许可文件加入 `assets/licenses/`，用户可在“使用说明 → 查看开源来源与许可”中阅读。不要删除上游版权或把全部 SDK、模型、照片和图标统一声明为 Apache-2.0。
