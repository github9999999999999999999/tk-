# 橙子（Chengzi）由muse，worddubby，豆包制作

一个个人自用的 Android 工具 App：本地阅读、写小说、AI 漫画与视频出图。

> 这是一个**个人项目**，当前版本（30067 / 4.26122704）作为开源快照公开。
> **不再维护**：不保证修 bug、不接功能需求、不保证依赖更新或安全更新。欢迎自取、自改、自用。

## 能做什么

- **本地阅读**：导入 TXT / EPUB / PDF 等本地书，书架管理、阅读进度、护眼配色。
- **AI 读书 / 知识大脑**：自己填文字模型（OpenAI 兼容接口、Gemini、豆包、通义、DeepSeek 等），做书籍问答、分类书库、流式回答。
- **写小说（v2 五按钮）**：`写本章 / 提要点 / 填分层 / 记错本 / 查`
  - 填分层 = 总原则本，每条带「针对哪类错 + 从第几章起生效」，写每章自动带上已生效的全部原则；
  - 写完自动查本章，错进记错本；每写满 5 章自动大检查最近 5 章；
  - AI 只提候选总原则（新增/改/删/并），用户勾选采纳才生效；
  - 四个提示词都能改、可恢复默认、留上一版；旧稿留底可恢复；
  - 数据只存本机私有目录，不碰阅读书架数据库。
- **AI 漫画**：拆格 → 角色卡 → 逐格出图 → 拼页；气泡画在每格顶部文字带里，不挡人物头部。
- **AI 出图（视频分镜）**：拆镜头表 → 角色卡 → 每镜首帧图 + 提示词；可复制「首帧提示词」和「图生视频动作提示词」去外部视频工具生成视频（App 本身不内置视频生成）。

## 不包含什么

- **不内置任何模型 Key / 账号 / 代理**；所有 API Key 由使用者自己填写，加密存在本机。
- 不提供模型服务，AI 能力需要自备可用的文字模型或出图模型接口。
- 不提供书源、不内置盗版书；阅读内容由使用者自行导入。

## 构建

需要 JDK 21、Android SDK（compileSdk 36 / build-tools 36.0.0）。

```bash
# 1) 配置本机 SDK 路径
echo "sdk.dir=/你的/Android/Sdk" > local.properties

# 2) 打包（不配签名也能出未签名包；配了 signing.properties 则自动签名）
./gradlew :app:assembleRelease --offline

# 3) 跑单测（纯逻辑 + 源码接线静态检查，共 129 项）
./gradlew :app:testReleaseUnitTest --offline
```

签名配置放 `signing.properties`（已加入 `.gitignore`，不要提交）：

```properties
storeFile=/绝对路径/your.jks
storePassword=***
keyAlias=***
keyPassword=***
```

产物：`app/build/outputs/apk/release/app-release.apk`

## 开源前检查结论（本快照）

- 源码共 55 个文件，全部在 `com.bob.chengzi.ui.lianshi` 包下，未发现 Legado / GPL 代码片段或 GPL 文件头，测试里也有「不含 Legado 包名/标识」的断言。
- 原先工程里遗留了一份未使用的 `gradle/libs.versions.toml`（来自 Legado 的依赖清单，含 `5.3.0-legado.4`），`app/build.gradle` 并未引用它，已从本快照移除。
- 实际依赖仅：`androidx.annotation`（Apache-2.0）、`jsoup`（MIT）、`pdfbox-android`（Apache-2.0）、`desugar_jdk_libs_nio`（GPLv2 + Classpath Exception，Android 标准用法，不传染应用代码）、`junit`（EPL-1.0，仅测试）。
- 源码中未发现硬编码 API Key / 密码；`local.properties`、`signing.properties`、签名文件均已忽略，不在仓库内。

## 素材与数据说明

- `app/src/main/assets/quotes.txt`、`app/src/main/assets/calendar/*.txt` 是作者为个人阅读/日历功能整理的文本数据，**不包含在 MIT 代码许可范围内**；其中语录与教言版权归原作者及原出处所有。若权利人认为不妥，请提出，我会从仓库移除。
- 应用图标、界面图标为程序矢量绘制或作者自制。

## 免责声明

本项目仅供个人学习与自用。AI 生成内容由使用者自行负责；请遵守所在地区法律法规及所使用模型服务商的条款。作者不提供任何内容担保，也不承担因使用本软件产生的任何责任。

## 许可

代码部分采用 [MIT License](LICENSE)。
