package dev.colabnative

import android.content.Context

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.colabnative.core.auth.AuthState
import dev.colabnative.core.service.KernelForegroundService
import dev.colabnative.feature.notebook.FilesScreen
import dev.colabnative.feature.notebook.FilesViewModel
import dev.colabnative.feature.notebook.NotebookScreen
import dev.colabnative.feature.notebook.NotebookViewModel
import dev.colabnative.feature.runtime.RuntimeScreen
import dev.colabnative.feature.runtime.RuntimeViewModel
import dev.colabnative.feature.terminal.TerminalScreen
import dev.colabnative.feature.terminal.TerminalViewModel
import dev.colabnative.ui.NotebookRoute
import dev.colabnative.ui.SettingsScreen
import dev.colabnative.ui.SignInScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class Destination(val label: String, val icon: ImageVector) {
    Runtime("算力", Icons.Filled.Memory),
    Notebook("Notebook", Icons.Filled.EditNote),
    Files("文件", Icons.Filled.Folder),
    Terminal("终端", Icons.Filled.Terminal),
    Settings("设置", Icons.Filled.Settings),
}

@Composable
fun ColabNativeRoot(container: AppContainer) {
    val authState by container.auth.state.collectAsStateWithLifecycle()
    val active by container.sessions.active.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(active != null) {
        val runtime = active
        if (runtime != null) {
            KernelForegroundService.start(context, runtime.runtime.acceleratorLabel)
        } else if (KernelForegroundService.state.value.running) {
            KernelForegroundService.stop(context)
        }
    }

    val prefs = context.getSharedPreferences("colab_app", Context.MODE_PRIVATE)
    // 默认直接进本地模式：装完就能选 / 建 / 传笔记本，不被登录页挡住。
    var guestMode by rememberSaveable { mutableStateOf(prefs.getBoolean("guest_mode", true)) }

    if (!authState.signedIn && !guestMode) {
        SignInScreen(
            configured = authState.configured,
            onSignIn = {
                runCatching { context.startActivity(container.auth.authorizationIntent()) }
            },
            onGuest = {
                prefs.edit().putBoolean("guest_mode", true).apply()
                guestMode = true
            },
        )
        return
    }

    MainScaffold(
        container = container,
        authState = authState,
        onSignIn = {
            if (authState.configured) {
                runCatching { context.startActivity(container.auth.authorizationIntent()) }
                    .onFailure {
                        android.widget.Toast.makeText(context, "无法打开授权页：${it.message}", android.widget.Toast.LENGTH_LONG).show()
                    }
            } else {
                android.widget.Toast.makeText(
                    context,
                    "这个安装包没有内置 OAuth Client ID，只能本地使用；用 ./build-apk.sh <client-id> 重新构建即可登录。",
                    android.widget.Toast.LENGTH_LONG,
                ).show()
            }
        },
    )
}

@Composable
private fun MainScaffold(
    container: AppContainer,
    authState: AuthState,
    onSignIn: () -> Unit,
) {
    var selectedName by rememberSaveable { mutableStateOf(Destination.Notebook.name) }
    val selected = Destination.valueOf(selectedName)
    fun navigate(destination: Destination) { selectedName = destination.name }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val expanded = maxWidth >= 600.dp
        if (expanded) {
            Row(Modifier.fillMaxSize()) {
                NavigationRail {
                    Destination.entries.forEach { destination ->
                        NavigationRailItem(
                            selected = destination == selected,
                            onClick = { navigate(destination) },
                            icon = { Icon(destination.icon, contentDescription = destination.label) },
                            label = { Text(destination.label) },
                        )
                    }
                }
                Box(Modifier.weight(1f)) {
                    DestinationContent(container, authState, selected, ::navigate, onSignIn)
                }
            }
        } else {
            Scaffold(
                bottomBar = {
                    NavigationBar {
                        Destination.entries.forEach { destination ->
                            NavigationBarItem(
                                selected = destination == selected,
                                onClick = { navigate(destination) },
                                icon = { Icon(destination.icon, contentDescription = destination.label) },
                                label = { Text(destination.label) },
                            )
                        }
                    }
                },
            ) { padding ->
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(padding),
                ) {
                    DestinationContent(container, authState, selected, ::navigate, onSignIn)
                }
            }
        }
    }
}

@Composable
private fun DestinationContent(
    container: AppContainer,
    authState: AuthState,
    destination: Destination,
    onNavigate: (Destination) -> Unit,
    onSignIn: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val notebookViewModel: NotebookViewModel = viewModel(
        factory = NotebookViewModel.factory(container.sessions, container.drive, container.secrets),
    )

    when (destination) {
        Destination.Runtime -> {
            val viewModel: RuntimeViewModel = viewModel(
                factory = RuntimeViewModel.factory(container.runtimes, container.sessions),
            )
            RuntimeScreen(
                viewModel = viewModel,
                gcpProjectConfigured = authState.gcpProjectId != null,
                onOpenSettings = { onNavigate(Destination.Settings) },
            )
        }

        Destination.Notebook -> NotebookRoute(
            container = container,
            viewModel = notebookViewModel,
            signedIn = authState.signedIn,
            accountLabel = authState.accountLabel,
            onOpenSettings = { onNavigate(Destination.Settings) },
            onSignIn = onSignIn,
            onOpenRuntime = { onNavigate(Destination.Runtime) },
        )

        Destination.Files -> {
            val viewModel: FilesViewModel = viewModel(
                factory = FilesViewModel.factory(container.sessions),
            )
            FilesScreen(
                viewModel = viewModel,
                onOpenNotebook = { path ->
                    scope.launch {
                        val rest = container.sessions.active.value?.rest ?: return@launch
                        val destination = File(context.cacheDir, path.substringAfterLast('/'))
                        runCatching {
                            withContext(Dispatchers.IO) { rest.downloadFile(path, destination) }
                        }.onSuccess {
                            notebookViewModel.loadFromJson(destination.readText(), destination.name)
                            onNavigate(Destination.Notebook)
                        }
                    }
                },
            )
        }

        Destination.Terminal -> {
            val viewModel: TerminalViewModel = viewModel(
                factory = TerminalViewModel.factory(container.sessions),
            )
            TerminalScreen(viewModel)
        }

        Destination.Settings -> SettingsScreen(container, authState)
    }
}
