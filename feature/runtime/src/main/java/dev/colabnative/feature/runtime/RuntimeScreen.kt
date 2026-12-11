package dev.colabnative.feature.runtime

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.colabnative.core.colabapi.Runtime
import dev.colabnative.core.colabapi.RuntimeSpec
import dev.colabnative.core.designsystem.ColabColors
import dev.colabnative.core.designsystem.EmptyState
import dev.colabnative.core.designsystem.InlineBanner
import dev.colabnative.core.designsystem.KeyValueRow
import dev.colabnative.core.designsystem.MonoStyle
import dev.colabnative.core.designsystem.SectionCard
import dev.colabnative.core.designsystem.StatusPill
import dev.colabnative.core.designsystem.Tone
import kotlinx.coroutines.delay
import java.time.Instant

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RuntimeScreen(
    viewModel: RuntimeViewModel,
    gcpProjectConfigured: Boolean,
    onOpenSettings: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var pendingSpec by remember { mutableStateOf<RuntimeSpec?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("算力控制台") },
                actions = {
                    IconButton(onClick = viewModel::refresh) {
                        Icon(Icons.Filled.Refresh, contentDescription = "刷新")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 12.dp),
        ) {
            if (!gcpProjectConfigured) {
                item {
                    InlineBanner(
                        "未配置 GCP 项目 ID：所有 Colab API 请求会返回 403。请到设置页填写已启用 Colab API 的项目 ID。",
                        Tone.Warning,
                        Modifier.clickable(onClick = onOpenSettings),
                    )
                }
            }

            state.error?.let { message ->
                item {
                    InlineBanner(message, Tone.Danger)
                }
            }

            item {
                SectionCard(
                    title = "订阅状态",
                    subtitle = "决定可申请的 GPU / TPU 规格",
                    trailing = {
                        if (state.loading) CircularProgressIndicator(Modifier.padding(4.dp), strokeWidth = 2.dp)
                    },
                ) {
                    val plan = state.subscription?.plan?.ifBlank { "FREE" } ?: "未知"
                    KeyValueRow("当前套餐", plan.uppercase())
                    KeyValueRow("加速器等级", state.subscription?.acceleratorTier?.ifBlank { "STANDARD" } ?: "—")
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    Text(
                        "会员购买需在系统浏览器完成（支付风控由 Google 托管），客户端不代理支付。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            state.active?.let { runtime ->
                item { ActiveRuntimeCard(runtime, state.connected, state.progress, viewModel::release, viewModel::resume) }
            }

            if (state.progress != null) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text(
                            state.progress.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item {
                Text(
                    "可用规格",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            if (state.specs.isEmpty() && !state.loading) {
                item {
                    EmptyState(
                        icon = Icons.Filled.Memory,
                        title = "没有拿到规格列表",
                        body = "通常是 GCP 项目未启用 Colab API，或网络不可用。",
                        action = { OutlinedButton(onClick = viewModel::refresh) { Text("重试") } },
                    )
                }
            }

            items(state.specs, key = { it.key }) { spec ->
                SpecCard(spec, enabled = state.progress == null && state.active == null) {
                    pendingSpec = spec
                }
            }

            item {
                Text(
                    "提示：Colab 免费版同一时间只允许 1 个运行时；切换规格前请先释放当前实例。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 24.dp),
                )
            }
        }
    }

    pendingSpec?.let { spec ->
        AlertDialog(
            onDismissRequest = { pendingSpec = null },
            title = { Text("申请 ${spec.key.uppercase()} 运行时？") },
            text = {
                Text("将创建一台 ${spec.displayName.ifBlank { spec.key }} 虚拟机并连接内核，通常需要 30–90 秒。")
            },
            confirmButton = {
                Button(onClick = {
                    pendingSpec = null
                    viewModel.create(spec)
                }) { Text("申请") }
            },
            dismissButton = {
                TextButton(onClick = { pendingSpec = null }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun ActiveRuntimeCard(
    runtime: Runtime,
    connected: Boolean,
    progress: String?,
    onRelease: () -> Unit,
    onResume: (Runtime) -> Unit,
) {
    SectionCard(
        title = "当前运行时",
        subtitle = runtime.id,
        trailing = {
            StatusPill(
                if (connected) "内核已连接" else runtime.stateLabel,
                if (connected) Tone.Success else Tone.Warning,
            )
        },
    ) {
        KeyValueRow("加速器", runtime.acceleratorLabel)
        KeyValueRow("规格", runtime.specKey.uppercase())
        KeyValueRow("剩余时间", countdown(runtime.expireTime), mono = true)
        runtime.connectionInfo.url.takeIf { it.isNotBlank() }?.let {
            Text(
                it.removePrefix("https://"),
                style = MonoStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!connected) {
                Button(onClick = { onResume(runtime) }, enabled = progress == null) { Text("连接内核") }
            }
            OutlinedButton(onClick = onRelease, enabled = progress == null) { Text("释放实例") }
        }
    }
}

@Composable
private fun SpecCard(spec: RuntimeSpec, enabled: Boolean, onClick: () -> Unit) {
    SectionCard(
        title = spec.key.uppercase(),
        subtitle = spec.displayName.ifBlank { spec.description },
        modifier = Modifier.clickable(enabled = enabled, onClick = onClick),
        trailing = {
            StatusPill(
                if (spec.eligible) "可用" else "需订阅",
                if (spec.eligible) Tone.Success else Tone.Neutral,
            )
        },
    ) {
        if (spec.description.isNotBlank() && spec.description != spec.displayName) {
            Text(
                spec.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "加速器：${spec.acceleratorType.ifBlank { "CPU" }}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun countdown(expireTime: String): String {
    var remaining by remember(expireTime) { mutableStateOf(remainingSeconds(expireTime)) }
    LaunchedEffect(expireTime) {
        while (remaining > 0) {
            delay(1000)
            remaining = remainingSeconds(expireTime)
        }
    }
    if (remaining <= 0) return "—"
    val h = remaining / 3600
    val m = (remaining % 3600) / 60
    val s = remaining % 60
    return "%02d:%02d:%02d".format(h, m, s)
}

private fun remainingSeconds(expireTime: String): Long {
    val expiresAt = runCatching { Instant.parse(expireTime).toEpochMilli() }.getOrDefault(0L)
    if (expiresAt == 0L) return 0
    return ((expiresAt - System.currentTimeMillis()) / 1000).coerceAtLeast(0)
}
