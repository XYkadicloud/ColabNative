# Colab 原生 · 第三方 Google Colab Android 客户端

100% 纯原生（Kotlin + Jetpack Compose + Material 3），**零 WebView 套壳**。
目标是把网页版 Colab 的高频能力全部搬到手机上：算力申请、Notebook 编辑与运行、文件管理、终端、密钥与 AI 辅助。

> 本项目是个人使用的第三方客户端，与 Google 无隶属关系。使用前需要自备 OAuth 客户端与启用 Colab API 的 GCP 项目。

---

## 零、直接安装（已构建好的 APK）

`dist/ColabNative-0.2.1-debug.apk` 就是可安装的 debug 包（minSdk 26 / Android 8.0+，约 20 MB）：

```bash
adb install -r dist/ColabNative-0.2.1-debug.apk
```

**不需要先配 OAuth 也能用**：首次启动默认就是本地模式，即可新建 / 上传 / 编辑 / 导出 `.ipynb`，
首页的文件列表、示例笔记本、编辑器、`#@param` 表单、Markdown 渲染全部可用。
登录（连接 Colab 运行时、读写 Google Drive）需要自备 OAuth 客户端，见第三节。

---

## 一、能力对照表

| 网页版 Colab 功能 | 本客户端 | 实现方式 |
| --- | --- | --- |
| 首页文件列表（新建 / 上传 / 示例 / 搜索） | ✅ | 原生文件列表，选中后才进入编辑器 |
| 从 Google Drive 选择笔记本 | ✅ | `drive.readonly` 列目录 + `drive.file` 回写 |
| 登录 / 切换账号 | ✅ | AppAuth（OAuth 2.0 + PKCE）+ Custom Tabs，Keystore 加密存储 |
| 查看订阅 / 可用加速器 | ✅ | `GET /v1beta/subscription`、`GET /v1beta/runtimespecs` |
| 申请 / 复用 / 释放运行时 | ✅ | `runtimes` CRUD + `operations` 轮询，`requestId` 幂等重试 |
| 编辑 .ipynb（增删改、上下移动、转类型） | ✅ | 原生 Compose 单元格列表 + nbformat v4 解析/序列化 |
| 运行单元格 / 运行全部 / 中断 / 重启内核 | ✅ | Jupyter `execute_request`、`interrupt`、`restart` |
| 流式输出、报错堆栈、图片、ANSI 日志 | ✅ | WebSocket `iopub` 消费，原生渲染（Coil/BitmapFactory/AnsiText） |
| `#@param` 表单 | ✅ | 正则解析后映射为 Slider / Switch / FilterChip / TextField |
| Markdown + LaTeX | ✅ | 原生 Markdown 渲染 + LaTeX→Unicode 近似渲染 |
| `input()` 交互输入 | ✅ | `stdin` 通道 `input_request` → 原生对话框回填 |
| /content 文件浏览 | ✅ | `GET /api/contents` |
| 上传（>50MB 自动分片） | ✅ | `PUT /api/contents`，40MB/片，`chunk: 1..n, -1` |
| 下载（断点续传） | ✅ | `GET /files/{path}` + `Range` |
| 交互式终端 | ✅ | `/api/terminals` + PTY WebSocket + 快捷键条 |
| Secrets / 环境变量 | ✅ | 本地 Keystore 保存，内核就绪后注入 `os.environ` |
| Colab AI 辅助 | ✅（自带 Key） | Gemini `generateContent`，读取当前单元与报错 |
| Google Drive 打开 / 保存 | ✅ | Drive v3 + `drive.file` 非敏感 Scope |
| 后台保活 | ✅ | `ForegroundService` + 常驻通知（当前运行时 / 执行单元） |
| 会员购买 | ↗ 系统浏览器 | 支付风控由 Google 托管，客户端不代理 |
| `drive.mount()` 授权 | ↗ 系统浏览器 | 拦截 stdin 授权链接，回填授权码 |

---

## 二、工程结构

```text
:app                      应用入口、响应式导航（NavigationBar / NavigationRail）、依赖容器
:core:designsystem        M3 主题、动态取色、通用组件、ANSI 解析
:core:auth                OAuth 2.0 PKCE、Token 自动刷新、Keystore 存储、鉴权拦截器
:core:colab-api           colaboratory.googleapis.com v1beta、运行时仓库、错误语义化
:core:jupyter             Jupyter REST、WebSocket 内核协议、分片上传、终端、会话管理
:core:storage             Google Drive（drive.file）读写 .ipynb
:core:service             前台服务保活与通知
:feature:notebook         Notebook 编辑器、#@param、Markdown/公式、输出渲染、文件浏览器
:feature:terminal         原生终端、VT100 简化解析、快捷键条
:feature:runtime          算力控制台（订阅、规格、创建/释放、倒计时）
:feature:ai-secrets       Secrets 加密存储、Gemini 助手、AI BottomSheet
```

依赖方向：`feature → core`，`app → feature/core`。所有网络共享 OkHttp 连接池。

---

## 三、跑起来（约 15 分钟）

### 1. 创建 OAuth 客户端

1. Google Cloud Console → 「API 和服务」→「凭据」→ 创建 **Android** 类型 OAuth 客户端。
2. 包名填 `dev.colabnative`，SHA-1 用本机签名证书：
   ```bash
   keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android -keypass android
   ```
3. 构建时把 Client ID 传进去即可，**不需要改源码**：
   ```bash
   ./build-apk.sh 1234567890-abcdefg.apps.googleusercontent.com
   ```
   Gradle 会把它写进 `BuildConfig.CLIENT_ID`，并按「反转 client id」自动生成 manifest 的回调 scheme，
   两处天然一致。

   > 仓库自带 `keystore/debug.keystore`（调试签名，密码 `android`），构建时会自动使用它，
   > 所以**任何机器和 CI 构建出来的包 SHA-1 都是** `4D:42:83:D2:67:28:42:A2:37:D1:9F:1E:21:1A:F8:06:AE:1C:FB:5E`，
   > OAuth 客户端里登记这一次就够了，不用每次换机器重填。
   >
   > `appAuthRedirectScheme` 故意填了占位值，防止 AppAuth 自带的 `RedirectUriReceiverActivity`
   > 抢走真实回调；真实回调由 `MainActivity`（singleTask + intent-filter）处理。

### 2. 创建 GCP 项目并拿到项目 ID

App 设置页那个输入框要的是 **项目 ID（Project ID）**，不是项目名称，也不是 12 位数字的项目编号。

1. <https://console.cloud.google.com/projectcreate> → 填一个名字 → 创建（不用绑卡）。
2. 进入项目后，首页「项目信息」卡片里的 **项目 ID** 就是它，形如 `my-project-123456`。
   也可以直接看控制台顶部的项目选择器，或地址栏 `?project=` 后面那段。
3. <https://console.cloud.google.com/apis/library/colaboratory.googleapis.com?project=你的项目ID> → 启用。
4. 回到 App 设置页粘贴 → 保存。**不填或没启用 API 会 403**，这是最常见的失败原因。

> App 里「启用 Colab API」「新建项目」两个按钮会直接打开对应页面，并自动带上你填的项目 ID。

**关于登录时 Google 返回的 `400. 出现了错误`**：那个页面是 `accounts.google.com` 拒掉了授权请求，
99% 是因为安装包里没有内置真实的 OAuth Client ID（占位值 `REPLACE_WITH_...` 不是合法客户端）。
必须按上一节用 `./build-apk.sh <client-id>` 重新构建；只填项目 ID 不会让登录变可用。

### 3. 构建

```bash
# 不带 Client ID：构建出「本地模式」包
./build-apk.sh

# 带 Client ID：登录 / Drive 可用
./build-apk.sh 1234567890-abcdefg.apps.googleusercontent.com

# 等价于
./gradlew assembleDebug -PcolabClientId=1234567890-abcdefg.apps.googleusercontent.com
```

> 需要 JDK 17+ 与 Android SDK 35（compileSdk 35，minSdk 26）。`local.properties` 写 `sdk.dir=...`。
> Client ID 在构建时注入 `BuildConfig`，manifest 的 OAuth 回调 scheme 也由同一个属性生成，不用再手改两处常量。

首次打开：`先以本地模式使用` → 首页选 / 建 / 传笔记本 → 进编辑器。
要连运行时：登录 → 设置页填 GCP 项目 ID → 算力页申请规格 → 回 Notebook 运行。

---

## 四、仓库内容

| 路径 | 说明 |
|---|---|
| `app/` `core/` `feature/` | Android 工程（Kotlin + Compose，多模块） |
| `dist/` | 预构建的 debug APK，可直接安装 |
| `docs/IMPLEMENTATION_STATUS.md` | 逐模块实现状态与联调清单 |
| `docs/prototype/colab-native-ui.html` | 最初的 UI 原型（单文件 HTML，浏览器打开可看） |
| `keystore/` | 调试签名文件（密码 `android`），保证各机器 / CI 产物 SHA-1 一致 |
| `local.properties.example` | SDK 路径模板，复制成 `local.properties` 使用（后者不进仓库） |
| `.github/workflows/build.yml` | GitHub Actions：push 即构建 debug APK，产物在 Actions 里下载 |

> APK 用的是仓库里带的调试签名，SHA-1 `4D:42:83:D2:67:28:42:A2:37:D1:9F:1E:21:1A:F8:06:AE:1C:FB:5E`。
> 自己构建、CI 构建都是同一个签名，可以直接覆盖安装。

## 五、免责声明

非官方客户端，与 Google 无隶属关系；仅用于个人学习与自用，请遵守 Google 服务条款。
