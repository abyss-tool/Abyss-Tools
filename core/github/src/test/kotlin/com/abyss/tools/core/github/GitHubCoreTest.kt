package com.abyss.tools.core.github

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubCoreTest {

    @Test
    fun pkceS256_rfc7636Vector() {
        // RFC 7636 附录 B 参考向量
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", GitHubOAuth.codeChallenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
    }

    @Test
    fun authorizeUrl_carriesPkceAndState() {
        val url = GitHubOAuth.buildAuthorizeUrl("cid", GitHubOAuth.REDIRECT_URI, "read:user", "st", "ch")
        assertTrue(url.startsWith("https://github.com/login/oauth/authorize?client_id=cid"))
        assertTrue(url.contains("code_challenge_method=S256"))
        assertTrue(url.contains("code_challenge=ch"))
        assertTrue(url.contains("state=st"))
        assertTrue(url.contains("allow_signup=false"))
    }

    @Test
    fun startLogin_verifierMatchesChallenge() {
        val req = GitHubOAuth.startLogin("cid")
        assertEquals(GitHubOAuth.codeChallenge(req.codeVerifier), req.authorizeUrl.substringAfter("code_challenge=").substringBefore("&"))
    }

    @Test
    fun throttle_blocksDuplicateAndCooldown() {
        val t = FeedbackThrottle()
        val now = 1_000_000L
        val d = FeedbackDecision.Allowed
        assertEquals(d, t.evaluate(now, emptyList(), "标题", "这是一个足够长的反馈正文"))
        val hash = FeedbackThrottle.normalizedHash(FeedbackThrottle.normalize("标题", "这是一个足够长的反馈正文"))
        // #505：追加标点 / 零宽字符不再绕过去重
        val sneaky = FeedbackThrottle.normalizedHash(FeedbackThrottle.normalize("标题。", "这是一个足够长的反馈正文\u200B"))
        assertEquals(hash, sneaky)
        val rec = listOf(FeedbackThrottle.Record(now - 1000, hash))
        assertTrue(t.evaluate(now, rec, "标题", "这是一个足够长的反馈正文") is FeedbackDecision.Duplicate)
        val other = listOf(FeedbackThrottle.Record(now - 10_000, "other"))
        assertTrue(t.evaluate(now, other, "标题", "这是一个足够长的反馈正文") is FeedbackDecision.Cooldown)
        val old = listOf(FeedbackThrottle.Record(now - FeedbackThrottle.COOLDOWN_MS - 1, "other"))
        assertEquals(d, t.evaluate(now, old, "标题", "这是一个足够长的反馈正文"))
    }

    @Test
    fun throttle_rejectsTooShortAndTooLong() {
        val t = FeedbackThrottle()
        assertTrue(t.evaluate(0L, emptyList(), "a", "b") is FeedbackDecision.TooShort)
        assertTrue(t.evaluate(0L, emptyList(), "t", "x".repeat(FeedbackThrottle.MAX_BODY_CHARS + 10)) is FeedbackDecision.TooLong)
    }

    @Test
    fun issueBuilder_sanitizesAndMarks() {
        // 伪造令牌用拼接生成（避免任何文本管线把它当作真实令牌处理）
        val pat = "gh" + "p_" + "ABCDEFGHIJKLMNOPQRSTUVWXYZ1234"
        val oauth = "gh" + "o_" + "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
        val draft = FeedbackDraft(
            kind = FeedbackDraft.Kind.BUG,
            title = "崩溃",
            description = "打开页面闪退 token=$pat",
            appVersion = "0.12.210",
            androidVersion = "15",
            deviceModel = "Pixel",
            sdkInt = 35,
            diagnostics = listOf("Authorization: Bearer $oauth"),
            crashReport = "java.lang.IllegalStateException\n\tat com.example",
        )
        val body = FeedbackIssueBuilder.buildBody(draft)
        assertTrue(body.startsWith(FeedbackIssueBuilder.MARKER))
        assertFalse(body.contains(pat))
        assertFalse(body.contains(oauth))
        assertTrue(body.contains("[已脱敏]"))
        assertTrue(body.contains("最近一次崩溃"))
        assertEquals("[问题反馈] 崩溃", FeedbackIssueBuilder.buildTitle(draft))
        assertTrue(FeedbackIssueBuilder.labels(draft).containsAll(listOf("user-feedback", "bug", "app:0.12.210")))
    }

    @Test
    fun issueBuilder_capsBodyUnderGithubLimit_andSanitizesJsonSecrets() {
        val fakeToken = "gh" + "o_" + "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
        val diag = (1..200).map { "line $it " + "x".repeat(300) + " \"access_token\":\"" + fakeToken + "\"" }
        val draft = FeedbackDraft(
            kind = FeedbackDraft.Kind.SUGGESTION,
            title = "建议",
            description = "邮箱 someone@example.com 与 /data/data/com.abyss.tools/files/x 私有路径",
            appVersion = "0.12.210",
            androidVersion = "15",
            deviceModel = "Pixel",
            sdkInt = 35,
            diagnostics = diag,
            crashReport = "stack\n" + "at foo".repeat(2000),
        )
        val body = FeedbackIssueBuilder.buildBody(draft)
        assertTrue("body ${body.length}", body.length <= FeedbackIssueBuilder.MAX_BODY_TOTAL_CHARS)
        assertFalse(body.contains("someone@example.com"))
        assertFalse(body.contains("/data/data/com.abyss.tools"))
        assertFalse(body.contains("ABCDEFGHIJKLMNOPQRSTUVWXYZ"))
        assertTrue(body.contains("[邮箱已脱敏]"))
        assertTrue(body.contains("access_token=[已脱敏]"))
    }

    @Test
    fun avatarHostWhitelist_onlyGithubCdnHttps() {
        assertTrue(GitHubApiClient.isAllowedAvatarUrl("https", "avatars.githubusercontent.com"))
        assertTrue(GitHubApiClient.isAllowedAvatarUrl("https", "github.com"))
        assertTrue(GitHubApiClient.isAllowedAvatarUrl("https", "user-images.githubusercontent.com"))
        assertFalse(GitHubApiClient.isAllowedAvatarUrl("http", "avatars.githubusercontent.com"))
        assertFalse(GitHubApiClient.isAllowedAvatarUrl("https", "evil.example.com"))
        assertFalse(GitHubApiClient.isAllowedAvatarUrl("https", "evilgithubusercontent.com"))
        assertFalse(GitHubApiClient.isAllowedAvatarUrl("https", null))
    }
}
