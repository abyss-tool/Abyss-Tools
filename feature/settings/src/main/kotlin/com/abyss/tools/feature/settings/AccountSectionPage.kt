// 设置 → 账号：GitHub 绑定（按需授权的能力开关）。不登录 = 现有功能一个不少。
// 登录路径：浏览器 OAuth（PKCE）主路径；GitHub 要求凭据时自动可切设备码登录。
package com.abyss.tools.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.LabeledStatusChip
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.designsystem.theme.hud.hudRightHanded
import com.abyss.tools.core.github.DeviceCodeResponse
import com.abyss.tools.core.github.GitHubAuthManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

@Composable
internal fun AccountSectionPage(githubAuth: GitHubAuthManager?) {
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    val fallbackState = remember { MutableStateFlow(com.abyss.tools.core.github.GitHubAuthState(null, null)) }
    val state by (githubAuth?.state ?: fallbackState).collectAsState()
    var message by remember { mutableStateOf<String?>(null) }
    var device by remember { mutableStateOf<DeviceCodeResponse?>(null) }
    var deviceStatus by remember { mutableStateOf("等待授权…") }

    val fallbackRecommend = remember { MutableStateFlow(false) }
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
        SectionHeader(title = "账号")

        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = MaterialTheme.shapes.large,
            border = BorderStroke(
                1.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (state.isLoggedIn) {
                    val user = state.user
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), CircleShape)
                                .padding(2.dp),
                        ) {
                            GitHubAvatar(
                                avatarUrl = user?.avatarUrl,
                                fallbackText = user?.login ?: "",
                                size = 72.dp,
                                githubAuth = githubAuth,
                            )
                        }
                        Spacer(Modifier.size(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = user?.name?.takeIf { it.isNotBlank() } ?: user?.login.orEmpty(),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.size(2.dp))
                            Text(
                                text = "@${user?.login.orEmpty()}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.size(8.dp))
                            LabeledStatusChip("已绑定", ChipTone.OK)
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "GitHub ID",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "${user?.id ?: 0L}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    user?.htmlUrl?.takeIf { it.isNotBlank() }?.let { url ->
                        TextButton(onClick = { if (!safeOpenUri(uriHandler, url)) message = "没有可打开链接的应用" }) {
                            Text("查看 GitHub 主页", color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        if (hudRightHanded()) { Spacer(Modifier.weight(1f)) }
                        OutlinedButton(onClick = { githubAuth?.logout(); message = "已解除绑定" }) {
                            Text("解除绑定", color = MaterialTheme.colorScheme.error)
                        }
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GitHubAvatar(
                            avatarUrl = null,
                            fallbackText = "",
                            size = 72.dp,
                            githubAuth = githubAuth,
                        )
                        Spacer(Modifier.size(14.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "GitHub 账号",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Spacer(Modifier.size(8.dp))
                                LabeledStatusChip("未绑定", ChipTone.NEUTRAL)
                            }
                            Spacer(Modifier.size(4.dp))
                            Text(
                                text = "登录只用于反馈提交等需要身份的入口，不影响其它功能",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (githubAuth == null || !githubAuth.isConfigured) {
                        Text(
                            text = if (githubAuth == null) "账号服务未接线" else "未配置 GITHUB_OAUTH_CLIENT_ID",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Button(
                            enabled = githubAuth != null && device == null,
                            onClick = {
                                val request = githubAuth?.startLogin()
                                request?.onSuccess { if (!safeOpenUri(uriHandler, it.authorizeUrl)) message = "没有可打开链接的应用" }
                                    ?.onFailure { message = it.message }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("绑定 GitHub", color = MaterialTheme.colorScheme.onPrimary)
                        }
                        OutlinedButton(
                            enabled = githubAuth != null && device == null,
                            onClick = {
                                scope.launch {
                                    githubAuth?.startDeviceLogin()
                                        ?.onSuccess { deviceStatus = "打开 GitHub 输入设备码后授权"; device = it }
                                        ?.onFailure { message = it.message }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("设备码登录（备用）", color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }

        device?.let { d ->
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "在浏览器打开并输入以下设备码",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        text = d.userCode,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = deviceStatus,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    OutlinedButton(onClick = { if (!safeOpenUri(uriHandler, d.verificationUri)) message = "没有可打开链接的应用" }) {
                        Text("打开授权页面", color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        message?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
