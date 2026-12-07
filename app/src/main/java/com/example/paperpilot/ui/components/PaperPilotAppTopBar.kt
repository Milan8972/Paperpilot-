package com.example.paperpilot.ui.components

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PersonOutline
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.paperpilot.auth.PaperPilotUser
import com.example.paperpilot.engine.PdfReaderRenderer
import com.example.ui.theme.PaperCrimson
import com.example.ui.theme.PaperIndigo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Clean minimal top header matching Reference Image 2:
 * Left: Official red geometric M logo (clickable to return to Home).
 * Right: Search icon + circular User Profile icon (or signed-in avatar).
 */
@Composable
fun PaperPilotAppTopBar(
    user: PaperPilotUser?,
    onOpenSearch: () -> Unit,
    onOpenProfile: () -> Unit,
    onLogoClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onLogoClick)
                .testTag("top_logo_home_button"),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_paperpilot_official),
                contentDescription = "Mr PaperPilot Home",
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(30.dp)
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            IconButton(
                onClick = onOpenSearch,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("top_search_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = "Search documents, tools, and recent PDFs",
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(26.dp)
                )
            }

            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onOpenProfile)
                    .testTag("top_profile_button"),
                contentAlignment = Alignment.Center
            ) {
                if (!user?.photoUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = user.photoUrl,
                        contentDescription = "Profile",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                    )
                } else if (user != null) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(PaperIndigo),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = user.displayName.firstOrNull()?.uppercase() ?: "M",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                } else {
                    Surface(
                        shape = CircleShape,
                        color = Color.Transparent,
                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.onSurfaceVariant),
                        modifier = Modifier.size(32.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(2.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PersonOutline,
                                contentDescription = "Profile & Account",
                                tint = Color.White,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private object PdfThumbnailCache {
    private val cache = object : LruCache<String, Bitmap>(48) {}
    fun get(key: String): Bitmap? = cache.get(key)?.takeIf { !it.isRecycled }
    fun put(key: String, bitmap: Bitmap) {
        if (!bitmap.isRecycled) cache.put(key, bitmap)
    }
}

/**
 * Renders and caches a crisp miniature first-page thumbnail for any local PDF file.
 */
@Composable
fun PdfThumbnailBox(
    filePath: String,
    encrypted: Boolean,
    width: Dp = 44.dp,
    height: Dp = 56.dp
) {
    val file = remember(filePath) { File(filePath) }
    val cacheKey = remember(filePath, file.lastModified()) { "$filePath@${file.lastModified()}" }
    var thumb by remember(cacheKey) { mutableStateOf(PdfThumbnailCache.get(cacheKey)) }

    LaunchedEffect(cacheKey, encrypted) {
        if (!encrypted && thumb == null && file.exists()) {
            val rendered = withContext(Dispatchers.IO) {
                PdfReaderRenderer.renderPageBitmap(file, pageIndex = 0, targetWidthPx = 160).getOrNull()
            }
            if (rendered != null) {
                PdfThumbnailCache.put(cacheKey, rendered)
                thumb = rendered
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (encrypted) MaterialTheme.colorScheme.primaryContainer else Color.White,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.size(width = width, height = height)
    ) {
        val bmp = thumb
        if (!encrypted && bmp != null && !bmp.isRecycled) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "PDF preview",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        if (encrypted) PaperIndigo.copy(alpha = 0.08f)
                        else PaperCrimson.copy(alpha = 0.07f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (encrypted) Icons.Filled.Lock else Icons.Filled.PictureAsPdf,
                    contentDescription = if (encrypted) "Protected PDF" else "PDF document",
                    tint = if (encrypted) PaperIndigo else PaperCrimson,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}
