package com.robotdil.fire.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.robotdil.fire.research.Findings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/** Imágenes y referencias de lo que AUREX investiga, sobre el orbe. Se quita sola al terminar o con «Cerrar». */
@Composable
fun ResearchPanel(found: Findings, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).background(FireColors.Panel.copy(alpha = 0.9f)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (found.searching) "Investigando: ${found.query}…" else found.query,
                color = FireColors.VioletBright, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text("Cerrar", color = FireColors.Muted, fontSize = 12.sp, modifier = Modifier.clickable(onClick = onClose).padding(6.dp))
        }
        if (found.images.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(found.images) { url ->
                    RemoteImage(url, Modifier.size(width = 150.dp, height = 110.dp).clip(RoundedCornerShape(12.dp)))
                }
            }
        }
        found.refs.take(4).forEach { r ->
            Text(
                "${r.host} · ${r.title}", color = FireColors.Lavender, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().clickable { open(ctx, r.url) }.padding(vertical = 2.dp)
            )
        }
    }
}

private fun open(ctx: Context, url: String) {
    try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        // sin navegador: no pasa nada
    }
}

private val imageCache = LruCache<String, Bitmap>(24)

private suspend fun fetch(url: String): Bitmap? {
    imageCache.get(url)?.let { return it }
    return withContext(Dispatchers.IO) {
        try {
            val c = URL(url).openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 3000
                c.readTimeout = 4000
                c.setRequestProperty("User-Agent", "AUREX/1.8 (asistente personal; github.com/fireeking87/fire-aii)")
                if (c.responseCode !in 200..299) null
                else c.inputStream.use { BitmapFactory.decodeStream(it) }?.also { imageCache.put(url, it) }
            } finally {
                c.disconnect()
            }
        } catch (e: Exception) {
            null
        }
    }
}

@Composable
private fun RemoteImage(url: String, modifier: Modifier) {
    val bmp by produceState<Bitmap?>(null, url) { value = fetch(url) }
    Box(modifier.background(FireColors.Panel)) {
        bmp?.let { Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize()) }
    }
}
