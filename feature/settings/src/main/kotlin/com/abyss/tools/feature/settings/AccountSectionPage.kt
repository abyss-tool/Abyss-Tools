package com.abyss.tools.feature.settings

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.LabeledStatusChip
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.designsystem.theme.hud.hudRightHand
import com.abyss.tools.core.designsystem.theme.hud.hudRightHanded
import com.abyss.tools.core.github.GitHubAuthController
import kotlinx.coroutines.launch

/**
 * 设置「账号」分区（GitHub 授权登录，不登录不影响任何既有功能）。
 *
 *  - 绑定：浏览器 OAuth 授权码 + PKCE(S256)，回调 abyss://oauth/github；
 *  - 设备码登录：GitHub 要求 client_secret 时的 Device Flow 回退；
 *  - 解除绑定：清除 Keystore 加密 token。
 * 每次拿到 token 都由仓库重新向 GitHub /user 复核身份。
 */
@Composable
internal fun AccountSectionPage(
    gitHubAuth: GitHubAuthController?,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val state = gitHubAuth?.accountState()?.collectAsState()?.value
    val user = state?.user
    val device = state?.deviceFlow

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionHeader(title = "账号")
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth(),
        ) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "GitHub 绑定",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        LabeledStatusChip(
                            text = if (user != null) "已绑定" else "未绑定",
                            tone = if (user != null) ChipTone.OK else ChipTone.NEUTRAL,
                        )
                    }
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = user?.let { "@${it.login}" } ?: "登录为可选能力，不登录不影响任何功能",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    user?.name?.let {
                        Spacer(Modifier.size(2.dp))
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    state?.error?.let {
                        Spacer(Modifier.size(8.dp))
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    state?.message?.let {
                        Spacer(Modifier.size(8.dp))
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (gitHubAuth?.isConfigured() != true) {
                        Spacer(Modifier.size(8.dp))
                        Text(
                            text = "请 Owner 在 AbyssServiceChannels 填入 GITHUB_OAUTH_CLIENT_ID",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Spacer(Modifier.size(12.dp))
                    if (device != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.padding(12.dp)) {
                                Text(
                                    text = "设备码 ${device.userCode}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                                Spacer(Modifier.size(4.dp))
                                Text(
                                    text = "请在浏览器打开 ${device.verificationUri} 输入设备码",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                                Spacer(Modifier.size(8.dp))
                                OutlinedButton(onClick = { gitHubAuth?.cancelDeviceFlow() }) {
                                    Text("取消设备登录")
                                }
                            }
                        }
                        Spacer(Modifier.size(10.dp))
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (hudRightHanded()) { Spacer(Modifier.weight(1f)) }
                        if (user == null) {
                            Button(
                                enabled = gitHubAuth?.isConfigured() == true && device == null && state?.busy != true,
                                onClick = {
                                    val url = gitHubAuth?.beginOAuth() ?: return@Button
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)))
                                    }
                                },
                            ) { Text("绑定 GitHub") }
                            Spacer(Modifier.size(8.dp))
                            OutlinedButton(
                                enabled = gitHubAuth?.isConfigured() == true && device == null && state?.busy != true,
                                onClick = { scope.launch { gitHubAuth?.startDeviceFlow() } },
                            ) { Text("设备码登录") }
                        } else {
                            OutlinedButton(onClick = { gitHubAuth?.unbind() }) { Text("解除绑定") }
                        }
                    }
                }
            }
    }
}
