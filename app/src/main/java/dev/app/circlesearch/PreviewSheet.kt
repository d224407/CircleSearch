package dev.app.circlesearch

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Laid out like the Lens image viewer: source, picture, actions, related results
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PreviewSheet(
    hit: Hit,
    related: List<Hit>,
    onSelect: (Hit) -> Unit,
    onOpen: (Hit) -> Unit,
    onSearch: (ImageBitmap) -> Unit,
    onDismiss: () -> Unit
) = ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
) {
    val context = LocalContext.current
    // A new grid per hit starts at the top
    key(hit.url) {
        // The thumbnail shows until the original arrives, and stays if it cannot
        val thumbnail = rememberPicture(hit.image)
        val original by produceState<ImageBitmap?>(null) {
            value = withContext(Dispatchers.IO) { originalImage(hit.full) }
        }
        val image = original ?: thumbnail
        LazyVerticalStaggeredGrid(
            columns = StaggeredGridCells.Fixed(2),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalItemSpacing = 12.dp
        ) {
            item(span = StaggeredGridItemSpan.FullLine) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        rememberPicture(hit.icon)?.let { Image(it, null, Modifier.size(32.dp).clip(CircleShape)) }
                        Column(Modifier.weight(1f)) {
                            val host = Uri.parse(hit.url).host.orEmpty()
                            Text(hit.source.ifEmpty { host }, maxLines = 1, style = MaterialTheme.typography.titleSmall)
                            Text(host, maxLines = 1, style = MaterialTheme.typography.bodySmall)
                        }
                        FilledTonalIconButton(onClick = onDismiss) {
                            Icon(painterResource(R.drawable.ic_close), stringResource(R.string.close))
                        }
                    }
                    image?.let {
                        Box(
                            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraLarge)
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        ) {
                            val ratio = (it.width.toFloat() / it.height).coerceIn(0.75f, 2f)
                            Image(it, hit.title, Modifier.fillMaxWidth().aspectRatio(ratio), contentScale = ContentScale.Fit)
                            FilledTonalIconButton(
                                onClick = { onSearch(it) },
                                modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp)
                            ) { Icon(painterResource(R.drawable.ic_search), stringResource(R.string.search_image)) }
                        }
                    }
                    SelectionContainer {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(hit.title, style = MaterialTheme.typography.titleLarge)
                            if (hit.price.isNotEmpty()) Text(hit.price, style = MaterialTheme.typography.titleMedium)
                            if (hit.meta.isNotEmpty()) Text(hit.meta, style = MaterialTheme.typography.bodyMedium)
                            if (hit.extra.isNotEmpty()) Text(hit.extra, style = MaterialTheme.typography.bodyMedium)
                            if (hit.about.isNotEmpty()) Text(hit.about, style = MaterialTheme.typography.bodyMedium)
                            if (hit.size.isNotEmpty()) Text(
                                stringResource(R.string.image_size, hit.size),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onOpen(hit) }, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.open_page))
                        }
                        FilledTonalButton(onClick = {
                            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, hit.url)
                            context.startActivity(Intent.createChooser(send, null))
                        }) { Text(stringResource(R.string.share)) }
                        FilledTonalButton(onClick = {
                            context.getSystemService(ClipboardManager::class.java)
                                .setPrimaryClip(ClipData.newPlainText(hit.title, hit.url))
                        }) { Text(stringResource(R.string.copy_link)) }
                    }
                    if (related.isNotEmpty()) Text(stringResource(R.string.more_results), style = MaterialTheme.typography.titleMedium)
                }
            }
            items(related, key = { it.url }) { other ->
                val picture = rememberPicture(other.image)
                Column(
                    Modifier.clickable { onSelect(other) },
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val ratio = picture?.let { (it.width.toFloat() / it.height).coerceIn(0.6f, 1.8f) } ?: 1f
                    Box(
                        Modifier.fillMaxWidth().aspectRatio(ratio).clip(MaterialTheme.shapes.large)
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    ) {
                        picture?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                    }
                    Text(other.source, maxLines = 1, style = MaterialTheme.typography.labelMedium)
                    Text(
                        other.title, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}
