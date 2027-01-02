package com.abyss.tools.feature.settings

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import com.abyss.tools.core.designsystem.component.AbyssIcons
import com.abyss.tools.core.github.GitHubAuthManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 头像内存缓存：同 URL 再次进入设置页不重复下载（LRU 上限 8 条）。 */
private object AvatarMemoryCache {
    private val cache = LinkedHashMap<String, ImageBitmap>(8, 0.75f, true)

    fun get(url: String): ImageBitmap? = synchronized(cache) { cache[url] }

    fun put(url: String, bitmap: ImageBitmap) = synchronized(cache) {
        cache[url] = bitmap
        while (cache.size > 8) cache.remove(cache.keys.first())
    }
}

/**
 * GitHub 账号头像：圆形裁剪 + 首字母 / 图标回退。
 * 头像只是装饰 —— 下载失败绝不阻塞或影响登录态展示。
 */
@Composable
internal fun GitHubAvatar(
    avatarUrl: String?,
    fallbackText: String,
    size: Dp,
    githubAuth: GitHubAuthManager?,
    modifier: Modifier = Modifier,
) {
    var avatar by remember(avatarUrl) {
        mutableStateOf(avatarUrl?.let { AvatarMemoryCache.get(it) })
    }
    LaunchedEffect(avatarUrl) {
        val url = avatarUrl ?: return@LaunchedEffect
        if (avatar != null) return@LaunchedEffect
        val api = githubAuth?.api ?: return@LaunchedEffect
        val bytes = api.fetchAvatar(url).getOrNull() // 头像仅装饰：失败回退首字母，不影响登录态
        if (bytes != null) {
            val bitmap = withContext(Dispatchers.Default) {
                // 坏图片字节属可选装饰解码失败：回退首字母展示
                runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }.getOrNull()
            }
            if (bitmap != null) {
                AvatarMemoryCache.put(url, bitmap)
                avatar = bitmap
            }
        }
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)),
        contentAlignment = Alignment.Center,
    ) {
        val image = avatar
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = "GitHub 头像",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else if (fallbackText.isNotBlank()) {
            Text(
                text = fallbackText.take(1).uppercase(),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                textAlign = TextAlign.Center,
            )
        } else {
            Icon(
                imageVector = AbyssIcons.icon("group"),
                contentDescription = "未绑定账号",
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(size * 0.55f),
            )
        }
    }
}
