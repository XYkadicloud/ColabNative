package dev.colabnative.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.colabnative.AppContainer
import dev.colabnative.core.auth.AuthConfig
import dev.colabnative.core.auth.AuthState
import dev.colabnative.core.designsystem.InlineBanner
import dev.colabnative.core.designsystem.KeyValueRow
import dev.colabnative.core.designsystem.MonoStyle
import dev.colabnative.core.designsystem.SectionCard
import dev.colabnative.core.designsystem.StatusPill
import dev.colabnative.core.designsystem.Tone

@Composable
fun SettingsScreen(container: AppContainer, authState: AuthState) {
    val context = LocalContext.current
    var projectId by remember { mutableStateOf(authState.gcpProjectId.orEmpty()) }
    var geminiKey by remember { mutableStateOf(container.secrets.geminiApiKey.orEmpty()) }
    var secrets by remember { mutableStateOf(container.secrets.all()) }
    var showAddSecret by remember { mutableStateOf(false) }
    var newKey by remember { mutableStateOf("") }
    var newValue by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SectionCard(
                title = "Google 账号",
                subtitle = if (authState.signedIn) (authState.accountLabel ?: "已登录")
                else "未登录 · 本地模式（登录后才能用运行时和 Drive）",
                trailing = {
                    if (authState.signedIn) StatusPill("已登录", Tone.Success)
                    else StatusPill("未登录", Tone.Warning)
                },
            ) {
                if (!authState.configured) {
                    InlineBanner(
                        "这个安装包没有内置 OAuth Client ID，点「重新授权」只会看到 Google 的 400 页面。" +
                            "要用 Google 登录，必须用 ./build-apk.sh <你的 Client ID> 重新构建，见下方说明。",
                        Tone.Warning,
                    )
                }
                if (authState.degradedStorage) {
                    InlineBanner("本机 Keystore 不可用，凭据保护已降级为普通存储。", Tone.Danger)
                }
                KeyValueRow("Token 到期", if (authState.expiresAtMillis > 0) "自动刷新" else "—")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        enabled = authState.signedIn,
                        onClick = {
                            container.sessions.detach()
                            container.auth.signOut()
                            context.getSharedPreferences("colab_app", android.content.Context.MODE_PRIVATE)
                                .edit().putBoolean("guest_mode", false).apply()
                        },
                    ) { Text("退出登录") }
                    OutlinedButton(onClick = {
                        if (!authState.configured) {
                            message = "安装包里没有 OAuth Client ID，无法发起授权。请用 build-apk.sh 带上 Client ID 重新构建。"
                        } else {
                            runCatching { context.startActivity(container.auth.authorizationIntent()) }
                                .onFailure { message = "打不开授权页：${it.message}" }
                        }
                    }) { Text("重新授权") }
                }
            }
        }

        item {
            SectionCard(
                title = "GCP 项目 ID",
                subtitle = "所有 Colab API 请求的 x-goog-user-project",
            ) {
                Text(
                    "Colab 接口要求每个请求带 x-goog-user-project 头，值就是这里的项目 ID；没启用 Colab API 或填错会直接 403。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "① 点「新建项目」→ 填名字 → 创建（不需要绑卡，30 秒）\n" +
                        "② 在项目首页「项目信息」卡片里复制 项目 ID（形如 my-project-123456，不是项目名称，也不是 12 位数字的项目编号）\n" +
                        "③ 点「启用 Colab API」→ 选中刚建的项目 → 启用\n" +
                        "④ 把项目 ID 粘到下面 → 保存",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = projectId,
                    onValueChange = { projectId = it },
                    label = { Text("project-id") },
                    placeholder = { Text("my-project-123456") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        container.auth.setGcpProjectId(projectId.trim())
                        message = if (projectId.isBlank()) "已清空项目 ID" else "已保存，后续请求会自动携带该 Header"
                    }) { Text("保存") }
                    TextButton(onClick = {
                        val pid = projectId.trim()
                        val url = if (pid.isBlank()) {
                            "https://console.cloud.google.com/apis/library/colaboratory.googleapis.com"
                        } else {
                            "https://console.cloud.google.com/apis/library/colaboratory.googleapis.com?project=$pid"
                        }
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    }) { Text("启用 Colab API") }
                    TextButton(onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse("https://console.cloud.google.com/projectcreate")),
                            )
                        }
                    }) { Text("新建项目") }
                }
            }
        }

        item {
            SectionCard(
                title = "环境变量 / Secrets",
                subtitle = "替代网页版 userdata.get()，新内核启动时自动注入 os.environ",
                trailing = { TextButton(onClick = { showAddSecret = true }) { Text("添加") } },
            ) {
                if (secrets.isEmpty()) {
                    Text(
                        "还没有密钥。添加 HF_TOKEN、WANDB_API_KEY 等后，客户端会在内核就绪时静默执行 os.environ.update(...)。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                secrets.forEach { (key, value) ->
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(key, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                value.take(4) + "••••" + value.takeLast(2),
                                style = MonoStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = {
                            container.secrets.remove(key)
                            secrets = container.secrets.all()
                        }) { Icon(Icons.Filled.Delete, contentDescription = "删除") }
                    }
                }
            }
        }

        item {
            SectionCard(
                title = "AI 助手",
                subtitle = "自带 Gemini API Key，仅保存在本机 Keystore",
            ) {
                OutlinedTextField(
                    value = geminiKey,
                    onValueChange = { geminiKey = it },
                    label = { Text("Gemini API Key") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(onClick = {
                    container.secrets.geminiApiKey = geminiKey
                    message = "已保存 AI Key"
                }) { Text("保存") }
            }
        }

        item {
            SectionCard(title = "Colab 订阅", subtitle = "Pro / Pro+ 与算力包") {
                Text(
                    "支付涉及 Google 账户风控，客户端不代理支付，点击后跳转系统浏览器。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(AuthConfig.SUBSCRIPTION_URL)))
                    }
                }) {
                    Icon(Icons.Filled.OpenInNew, contentDescription = null)
                    Text("  管理订阅")
                }
            }
        }

        item {
            SectionCard(title = "关于与边界") {
                KeyValueRow("版本", "0.2.1 (3)")
                KeyValueRow("渲染方式", "Jetpack Compose · 零 WebView")
                Text(
                    "· 需要自备 OAuth Android 客户端与启用 Colab API 的 GCP 项目\n" +
                        "· 免费版运行时会在空闲后自动回收，长任务请配合日志文件\n" +
                        "· drive.mount() 的交互授权仍需系统浏览器完成\n" +
                        "· 本项目为个人使用的第三方客户端，与 Google 无隶属关系",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            if (message != null) {
                InlineBanner(message.orEmpty(), Tone.Success)
            }
        }
    }

    if (showAddSecret) {
        AlertDialog(
            onDismissRequest = { showAddSecret = false },
            title = { Text("添加环境变量") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newKey,
                        onValueChange = { newKey = it },
                        label = { Text("变量名，如 HF_TOKEN") },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = newValue,
                        onValueChange = { newValue = it },
                        label = { Text("值") },
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (newKey.isNotBlank()) container.secrets.put(newKey.trim(), newValue)
                    secrets = container.secrets.all()
                    newKey = ""
                    newValue = ""
                    showAddSecret = false
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showAddSecret = false }) { Text("取消") } },
        )
    }
}
