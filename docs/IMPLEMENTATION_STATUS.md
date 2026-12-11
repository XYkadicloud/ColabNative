# 实现状态与联调清单

> v0.2.0 已在沙箱内用 Android SDK 35 + Gradle 8.11.1 + AGP 8.7.3 实际执行 `assembleDebug`，
> 产物 `app/build/outputs/apk/debug/app-debug.apk`（约 21 MB，minSdk 26）。
> 本轮新增：首页文件列表（新建 / 上传 / Google Drive / 示例）、本机 Notebook 库、本地模式、构建时注入 Client ID。

## 一、模块清单

| 模块 | 关键文件 | 状态 |
| --- | --- | --- |
| `:core:auth` | `AuthConfig.kt` / `TokenStore.kt` / `AuthRepository.kt` / `AuthInterceptor.kt` | 完整：PKCE、令牌刷新、Keystore、`x-goog-user-project` 注入 |
| `:core:colab-api` | `ColabApi.kt` / `ColabModels.kt` / `ColabClient.kt` / `RuntimeRepository.kt` | 完整：订阅、规格、运行时 CRUD、Operation 轮询、错误语义化 |
| `:core:jupyter` | `NbFormat.kt` / `JupyterProtocol.kt` / `JupyterRestClient.kt` / `KernelSession.kt` / `TerminalSession.kt` / `RuntimeSessionManager.kt` | 完整：WS 内核、iopub 解析、分片上传、Range 下载、终端、Token 续期 |
| `:core:storage` | `DriveRepository.kt` | 完整：`drive.file` 列表/下载/上传（multipart/related） |
| `:core:service` | `KernelForegroundService.kt` | 完整：前台服务 + 通知栏状态 |
| `:feature:runtime` | `RuntimeViewModel.kt` / `RuntimeScreen.kt` | 完整：订阅、规格、申请/释放、倒计时、进度 |
| `:feature:notebook` | `NotebookHomeScreen.kt` / `SampleNotebooks.kt` / `NotebookViewModel.kt` / `NotebookScreen.kt` / `CodeEditor.kt` / `ParamForm.kt` / `MarkdownView.kt` / `OutputView.kt` / `FilesScreen.kt` | 完整：首页文件列表（新建/上传/Drive/示例/搜索/重命名/删除）、编辑器、`#@param`、Markdown+公式、图片/ANSI/报错 |
| `:core:storage` | `LocalNotebookStore.kt` / `DriveRepository.kt` | 完整：本机 Notebook 库（自动保存、重命名、删除）、Drive 列表/下载/上传 |
| `:feature:terminal` | `TerminalViewModel.kt` / `TerminalScreen.kt` / `TerminalBuffer.kt` | 完整：PTY WS、ANSI、快捷键条、输入回显 |
| `:feature:ai-secrets` | `SecretsRepository.kt` / `AiAssistant.kt` / `AiAssistantSheet.kt` | 完整：Secrets 注入、Gemini 调用、结果插入单元格 |
| `:app` | `MainActivity.kt` / `ColabNativeRoot.kt` / `ui/*` | 完整：OAuth 回调、响应式导航、SAF 读写、设置页 |

## 二、首次联调顺序

1. **登录**：确认 Custom Tabs 能打开、回调能回到 `MainActivity`。
   - 失败表现：授权页报 `redirect_uri_mismatch` → 回调 scheme 与 client id 不匹配。
   - 失败表现：授权后停在浏览器 → intent-filter 的 scheme 与 `AuthConfig.REDIRECT_SCHEME` 不一致。
2. **算力页**：`GET /v1beta/subscription` 返回 200。
   - 403 → 没填 GCP 项目 ID，或项目未启用 Colab API。
   - `FAILED_PRECONDITION` → 无容量/配额，属正常业务错误，UI 会提示。
3. **连接内核**：`POST /api/kernels` 返回 kernel id，WS 收到 `status: idle`。
   - 404 → Proxy Token 过期，回算力页刷新或重连。
4. **运行单元格**：`In [1]` 出现、流式日志滚动、图片能渲染。
5. **终端**：`ls /content` 有输出，`Ctrl+C` 能中断。
6. **文件**：上传 60MB 文件观察分片进度；下载大文件后中断再重试，确认续传。
7. **Secrets**：新内核启动后执行 `import os; os.environ["HF_TOKEN"]` 应能取到值。

## 三、已知待补

- 代码补全 UI（协议层 `complete_request` 已实现，键盘候选栏未接）
- Notebook 大纲 / 全文搜索
- 平板三栏布局（当前 ≥600dp 为 NavigationRail + 单栏内容）
- 上传流式化（当前整文件读入内存再切片）
- LaTeX 复杂公式（当前 Unicode 近似）
