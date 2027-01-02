// 设置 → 反馈：需 GitHub 登录。提交 = 在反馈仓开 Issue（自动整理诊断 / 崩溃日志，
// 脱敏后附带）；防刷 = 本地冷却 + 同文去重 + 服务端近 24h 同作者 Issue 计数。
package com.abyss.tools.feature.settings

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.AppInfo
import com.abyss.tools.core.common.AbyssServiceChannels
import com.abyss.tools.core.common.CrashGuard
import com.abyss.tools.core.common.diagnostics.DiagnosticsLog
import com.abyss.tools.core.designsystem.component.AbyssLoadingIndicator
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.github.FeedbackDecision
import com.abyss.tools.core.github.FeedbackDraft
import com.abyss.tools.core.github.FeedbackIssueBuilder
import com.abyss.tools.core.github.FeedbackThrottle
import com.abyss.tools.core.github.GitHubAuthManager
import com.abyss.tools.core.designsystem.component.AbyssOutlinedTextField
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun FeedbackSectionPage(
    settings: SettingsRepository,
    githubAuth: GitHubAuthManager?,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val fallbackState = remember { kotlinx.coroutines.flow.MutableStateFlow(com.abyss.tools.core.github.GitHubAuthState(null, null)) }
    val state by (githubAuth?.state ?: fallbackState).collectAsState()
    var kind by remember { mutableStateOf(FeedbackDraft.Kind.BUG) }
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var attachLogs by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var resultUrl by remember { mutableStateOf<String?>(null) }
    var resultError by remember { mutableStateOf(false) }
    val throttle = remember { FeedbackThrottle() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionHeader(title = "反馈")
        if (!state.isLoggedIn) {
            Text(
                text = "提交反馈需要先绑定 GitHub（设置 → 账号），用于追溯与防止刷屏",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FeedbackDraft.Kind.entries.forEach { k ->
                FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(k.label) })
            }
        }
        AbyssOutlinedTextField(
            value = title,
            onValueChange = { title = it.take(80) },
            label = { Text("一句话标题") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        AbyssOutlinedTextField(
            value = description,
            onValueChange = { description = it.take(3000) },
            label = { Text("问题描述（发生了什么 / 期望什么 / 复现步骤）") },
            minLines = 4,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(text = "附带诊断与崩溃日志", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    text = "自动整理最近诊断与最近一次崩溃，令牌类信息会脱敏",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = attachLogs, onCheckedChange = { attachLogs = it })
        }
        Button(
            enabled = !busy && state.isLoggedIn && githubAuth != null,
            onClick = {
                val auth = githubAuth ?: return@Button
                val user = state.user ?: return@Button
                val token = state.token ?: return@Button
                busy = true
                result = null
                scope.launch {
                    val decision = throttle.evaluate(
                        nowMillis = System.currentTimeMillis(),
                        records = settings.feedbackHistory.records,
                        title = title,
                        body = description,
                    )
                    when (decision) {
                        is FeedbackDecision.Cooldown -> {
                            resultError = true
                            result = "提交太频繁，请 ${decision.remainingMillis / 1000 + 1} 秒后再试"
                        }
                        FeedbackDecision.Duplicate -> {
                            resultError = true
                            result = "24 小时内已提交过相同内容，请等待作者处理"
                        }
                        is FeedbackDecision.TooLong -> {
                            resultError = true
                            result = "内容过长（上限 ${decision.maxChars} 字）"
                        }
                        FeedbackDecision.TooShort -> {
                            resultError = true
                            result = "请把标题和描述写得更具体一些（至少 8 字）"
                        }
                        FeedbackDecision.Allowed -> {
                            // 组装（读崩溃文件 / 正则脱敏）与网络都在 IO 线程（#504 L16）
                            val submitted = withContext(kotlinx.coroutines.Dispatchers.IO) {
                                val draft = FeedbackDraft(
                                    kind = kind,
                                    title = title,
                                    description = description,
                                    appVersion = AppInfo.VERSION_NAME,
                                    androidVersion = Build.VERSION.RELEASE,
                                    deviceModel = "${Build.BRAND} ${Build.MODEL}",
                                    sdkInt = Build.VERSION.SDK_INT,
                                    diagnostics = DiagnosticsLog.recent(60).map { it.toString() },
                                    crashReport = CrashGuard.lastReport(context.filesDir),
                                    attachLogs = attachLogs,
                                )
                                // 服务端侧防刷（#505 fail-closed）：计数失败 = 拒绝本次提交，不放行
                                val since = java.time.Instant.now().minusSeconds(24 * 3600).toString()
                                val recent = auth.api.countIssuesCreatedSince(token, AbyssServiceChannels.GITHUB_FEEDBACK_REPO, user.login, since)
                                    .getOrElse { return@withContext null }
                                if (recent >= 10) {
                                    -1
                                } else {
                                    auth.api.createIssue(
                                        token = token,
                                        ownerRepo = AbyssServiceChannels.GITHUB_FEEDBACK_REPO,
                                        title = FeedbackIssueBuilder.buildTitle(draft),
                                        body = FeedbackIssueBuilder.buildBody(draft),
                                        labels = FeedbackIssueBuilder.labels(draft),
                                    ).fold(
                                        onSuccess = { issue ->
                                            settings.feedbackHistory.add(
                                                System.currentTimeMillis(),
                                                FeedbackThrottle.normalizedHash(FeedbackThrottle.normalize(title, description, kind.name, attachLogs)),
                                            )
                                            resultError = false
                                            result = "已提交 #${issue.number}，感谢反馈"
                                            resultUrl = issue.htmlUrl.takeIf { it.isNotBlank() }
                                            title = ""
                                            description = ""
                                            issue.number
                                        },
                                        onFailure = {
                                            resultError = true
                                            result = "提交失败：${it.message}"
                                            -2
                                        },
                                    )
                                }
                            }
                            if (submitted == null) {
                                resultError = true
                                result = "暂时无法校验提交频率（GitHub 限流或网络异常），请稍后再试"
                            } else if (submitted == -1) {
                                resultError = true
                                result = "你今天已提交满 10 条反馈，请明天再来"
                            }
                        }
                    }
                    busy = false
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (busy) {
                AbyssLoadingIndicator(modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(8.dp))
            }
            Text(
                text = if (state.isLoggedIn) "提交到 GitHub Issue" else "需先绑定 GitHub",
                color = MaterialTheme.colorScheme.onPrimary,
            )
        }
        result?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = if (resultError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            )
        }
        resultUrl?.let { url ->
            TextButton(onClick = { if (!safeOpenUri(uriHandler, url)) result = "没有可打开链接的应用" }) {
                Text("在 GitHub 查看", color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}
