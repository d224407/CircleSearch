package dev.app.circlesearch

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PreviewSheet(
    hit: Hit,
    related: List<Hit>,
    onSelect: (Hit) -> Unit,
    onOpen: (Hit) -> Unit,
    onSearch: (ImageBitmap) -> Unit,
    onDismiss: () -> Unit
) = ModalBottomSheet(onDismissRequest = onDismiss) {
    val context = LocalContext.current
    // A new grid per hit starts at the top
    key(hit.url) {
        // The thumbnail shows until the original arrives, and stays if it cannot
        val image by produceState(hit.picture) {
            value = withContext(Dispatchers.IO) { originalImage(hit.full) } ?: hit.picture
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    image?.let {
                        Image(it, hit.title, Modifier.fillMaxWidth().heightIn(max = 360.dp), contentScale = ContentScale.Fit)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        hit.favicon?.let { Image(it, null, Modifier.size(20.dp).clip(CircleShape)) }
                        val host = Uri.parse(hit.url).host.orEmpty()
                        Text(
                            listOf(hit.source, host).filter { it.isNotEmpty() }.joinToString(" - "),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                    SelectionContainer {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(hit.title, style = MaterialTheme.typography.titleMedium)
                            if (hit.price.isNotEmpty()) Text(hit.price, style = MaterialTheme.typography.titleLarge)
                            if (hit.meta.isNotEmpty()) Text(hit.meta, style = MaterialTheme.typography.bodyMedium)
                            if (hit.about.isNotEmpty()) Text(hit.about, style = MaterialTheme.typography.bodyMedium)
                            if (hit.size.isNotEmpty()) Text(
                                stringResource(R.string.image_size, hit.size),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onOpen(hit) }) { Text(stringResource(R.string.open_page)) }
                        FilledTonalButton(onClick = { image?.let(onSearch) }) { Text(stringResource(R.string.search_image)) }
                        FilledTonalButton(onClick = {
                            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, hit.url)
                            context.startActivity(Intent.createChooser(send, null))
                        }) { Text(stringResource(R.string.share)) }
                        FilledTonalButton(onClick = {
                            context.getSystemService(ClipboardManager::class.java)
                                .setPrimaryClip(ClipData.newPlainText(hit.title, hit.url))
                        }) { Text(stringResource(R.string.copy_link)) }
                    }
                    if (related.isNotEmpty()) Text(stringResource(R.string.more_results), style = MaterialTheme.typography.titleSmall)
                }
            }
            items(related, key = { it.url }) { other ->
                other.picture?.let {
                    Image(
                        it, other.title,
                        Modifier.aspectRatio(1f).clip(MaterialTheme.shapes.medium).clickable { onSelect(other) },
                        contentScale = ContentScale.Crop
                    )
                }
            }
        }
    }
}
