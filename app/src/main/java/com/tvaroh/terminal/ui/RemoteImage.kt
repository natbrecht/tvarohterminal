package com.tvaroh.terminal.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Tiny product-thumbnail loader: memory LRU + disk cache in cacheDir, no extra dependency. */
private object Thumbs {
    val mem = object : LruCache<String, ImageBitmap>(120) {}

    private fun key(url: String): String =
        MessageDigest.getInstance("MD5").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }

    fun load(context: Context, url: String, maxPx: Int): ImageBitmap? {
        mem.get(url)?.let { return it }
        val dir = File(context.cacheDir, "thumbs").apply { mkdirs() }
        val f = File(dir, key(url))
        if (!f.exists() || f.length() == 0L) {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 15_000
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) TvarohTerminal")
            }
            try {
                if (conn.responseCode != 200) return null
                val tmp = File(dir, f.name + ".part")
                conn.inputStream.use { input -> tmp.outputStream().use { input.copyTo(it) } }
                tmp.renameTo(f)
            } finally {
                conn.disconnect()
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.absolutePath, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxPx && bounds.outHeight / (sample * 2) >= maxPx) sample *= 2
        val bmp = BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        return bmp.asImageBitmap().also { mem.put(url, it) }
    }
}

@Composable
fun ProductThumb(url: String?, size: Dp = 48.dp, highlighted: Boolean = false) {
    val context = LocalContext.current
    val bmp = produceState<ImageBitmap?>(initialValue = url?.let { Thumbs.mem.get(it) }, url) {
        if (value != null || url == null) return@produceState
        value = withContext(Dispatchers.IO) { runCatching { Thumbs.load(context, url, 200) }.getOrNull() }
    }.value
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = Modifier
            .size(size)
            .clip(shape)
            .background(if (highlighted) ActiveSurface else Color(0xFF161208))
            .border(1.dp, if (highlighted) GoldMain.copy(alpha = 0.7f) else GoldDark.copy(alpha = 0.28f), shape),
        contentAlignment = Alignment.Center
    ) {
        if (bmp != null) {
            // Product shots are on white; a white plate keeps them crisp inside the dark card.
            Box(Modifier.fillMaxSize().padding(3.dp).clip(RoundedCornerShape(9.dp)).background(Color(0xFFF7F3E8))) {
                Image(bitmap = bmp, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(2.dp))
            }
        } else {
            TagIcon(size * 0.5f)
        }
    }
}
