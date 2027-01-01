// 设置 → 账号：GitHub 绑定（按需授权的能力开关）。不登录 = 现有功能一个不少。
// 登录路径：浏览器 OAuth（PKCE）主路径；GitHub 要求凭据时自动可切设备码登录。
package com.abyss.tools.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.github.DeviceCodeResponse
import com.abyss.tools.core.github.GitHubAuthManager
import kotlinx.coroutines.launch

@Composable
internal fun AccountSectionPage(githubAuth: GitHubAuthManager?) {
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    val fallbackState = remember { kotlinx.coroutines.flow.MutableStateFlow(com.abyss.tools.core.github.GitHubAuthState(null, null)) }
    val state by (githubAuth?.state ?: fallbackState).collectAsState()
    var message by remember { mutableStateOf<String?>(null) }
    var device by remember { mutableStateOf<DeviceCodeResponse?>(null) }
    var deviceStatus by remember { mutableStateOf("等待授权…") }

    val fallbackRecommend = remember { kotlinx.coroutines.flow.MutableStateFlow(false) }
    // #502/#506：code 交换提示需要 client_secret 时自动切到设备码登录（UI 换设备码态）
    val recommendDevice by (githubAuth?.recommendDeviceFlow ?: fallbackRecommend).collectAsState()
    LaunchedEffect(recommendDevice) {
        if (recommendDevice && device == null && !state.isLoggedIn) {
            githubAuth?.startDeviceLogin()?.onSuccess { deviceStatus = "此 OAuth App 要求密钥，已切换设备码登录"; device = it }
        }
    }
    LaunchedEffect(device) {
        val d = device ?: return@LaunchedEffect
        githubAuth?.completeDeviceLogin(d) { deviceStatus = "已轮询 $it 次，等待你在 GitHub 确认…" }
            ?.onSuccess { message = "已绑定 GitHub：@${it.login}"; device = null }
            ?.onFailure { message = it.message; device = null }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionHeader(title = "GitHub 绑定")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "登录只用于需要身份的入口（反馈提交等），不影响其它功能",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            StatusChip(
                text = when {
                    githubAuth == null -> "未接线"
                    !githubAuth.isConfigured -> "未配置 Client ID"
                    state.isLoggedIn -> "@${state.user?.login}"
                    else -> "未登录"
                },
                tone = if (state.isLoggedIn) ChipTone.OK else ChipTone.NEUTRAL,
            )
        }
        if (state.isLoggedIn) {
            state.user?.let { user ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.large)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(text = user.name ?: user.login, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(text = "@${user.login} · id ${user.id}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            OutlinedButton(onClick = { githubAuth?.logout(); message = "已解除绑定" }) {
                Text("解除绑定", color = MaterialTheme.colorScheme.primary)
            }
        } else {
            Button(onClick = {
                val request = githubAuth?.startLogin()
                request?.onSuccess { if (!safeOpenUri(uriHandler, it.authorizeUrl)) message = "没有可打开链接的应用" }
                    ?.onFailure { message = it.message }
            }) {
                Text("绑定 GitHub", color = MaterialTheme.colorScheme.onPrimary)
            }
            Spacer(Modifier.size(4.dp))
            OutlinedButton(onClick = {
                scope.launch {
                    githubAuth?.startDeviceLogin()
                        ?.onSuccess { deviceStatus = "打开 GitHub 输入设备码后授权"; device = it }
                        ?.onFailure { message = it.message }
                }
            }) {
                Text("设备码登录（备用）", color = MaterialTheme.colorScheme.primary)
            }
            device?.let { d ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Text(text = "设备码", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(text = d.userCode, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
                    Text(text = deviceStatus, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(onClick = { if (!safeOpenUri(uriHandler, d.verificationUri)) message = "没有可打开链接的应用" }) {
                        Text("打开 ${d.verificationUri.removePrefix("https://")}", color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
        message?.let {
            Text(text = it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
