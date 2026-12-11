package dev.colabnative

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import dev.colabnative.core.designsystem.ColabNativeTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val container by lazy { (application as ColabNativeApp).container }

    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* 通知权限仅影响前台服务提示，拒绝也不阻塞使用 */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        handleAuthIntent(intent)

        setContent {
            ColabNativeTheme(darkTheme = true, dynamicColor = false) {
                ColabNativeRoot(container)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAuthIntent(intent)
    }

    /** Custom Tabs 授权回跳：dev.colabnative:/oauth2redirect?code=... */
    private fun handleAuthIntent(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme != dev.colabnative.core.auth.AuthConfig.REDIRECT_SCHEME) return
        lifecycleScope.launch {
            container.auth.handleAuthorizationResponse(intent)
                .onFailure { error ->
                    Toast.makeText(this@MainActivity, "登录失败：${error.message}", Toast.LENGTH_LONG).show()
                }
        }
    }
}
