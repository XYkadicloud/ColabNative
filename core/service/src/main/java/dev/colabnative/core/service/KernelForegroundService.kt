package dev.colabnative.core.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class KernelServiceState(
    val running: Boolean = false,
    val runtimeLabel: String = "",
    val cellLabel: String = "",
)

/**
 * 前台服务保活：锁屏/切后台时尽量维持 WebSocket，并在通知栏显示当前运行时与正在执行的单元。
 */
class KernelForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                _state.value = KernelServiceState()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            else -> {
                val runtime = intent?.getStringExtra(EXTRA_RUNTIME).orEmpty()
                _state.value = _state.value.copy(running = true, runtimeLabel = runtime)
                startForeground(NOTIFICATION_ID, buildNotification())
            }
        }
        return START_STICKY
    }

    private fun buildNotification(): Notification {
        val launch = packageManager.getLaunchIntentForPackage(packageName)
        val contentIntent = launch?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, KernelForegroundService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val title = state.value.runtimeLabel.ifBlank { "Colab 内核运行中" }
        val text = state.value.cellLabel.ifBlank { "长任务在后台继续执行，点击返回 Notebook" }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setOngoing(true)
            .setContentIntent(contentIntent)
            .addAction(0, "停止", stopIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(CHANNEL_ID, "内核运行状态", NotificationManager.IMPORTANCE_LOW).apply {
            description = "显示 Colab 运行时与正在执行的单元"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val ACTION_START = "dev.colabnative.action.START_KERNEL"
        const val ACTION_STOP = "dev.colabnative.action.STOP_KERNEL"
        private const val EXTRA_RUNTIME = "runtime_label"
        private const val CHANNEL_ID = "kernel_status"
        private const val NOTIFICATION_ID = 1001

        private val _state = MutableStateFlow(KernelServiceState())
        val state: StateFlow<KernelServiceState> = _state.asStateFlow()

        fun start(context: Context, runtimeLabel: String) {
            val intent = Intent(context, KernelForegroundService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_RUNTIME, runtimeLabel)
            ContextCompat.startForegroundService(context, intent)
        }

        fun updateCell(context: Context, cellLabel: String) {
            if (!_state.value.running) return
            _state.value = _state.value.copy(cellLabel = cellLabel)
            val manager = context.getSystemService(NotificationManager::class.java)
            manager?.notify(
                NOTIFICATION_ID,
                NotificationCompat.Builder(context, CHANNEL_ID)
                    .setContentTitle(_state.value.runtimeLabel.ifBlank { "Colab 内核运行中" })
                    .setContentText(cellLabel)
                    .setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setOngoing(true)
                    .setPriority(NotificationCompat.PRIORITY_LOW)
                    .build(),
            )
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, KernelForegroundService::class.java).setAction(ACTION_STOP),
            )
        }
    }
}
