@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package dev.app.circlesearch

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.net.URL

data class Hit(
    val title: String, val url: String, val image: String, val price: String,
    val icon: String, val source: String, val meta: String, val about: String,
    val picture: ImageBitmap? = null, val favicon: ImageBitmap? = null,
    // Original image and its "width x height", when the page lists them
    val full: String = "", val size: String = ""
)

// Reads the rendered page by structure, not by Google's class names
const val PARSE_SCRIPT = """
(function (document) {
  // Lazy thumbnails are delivered by inline scripts as data URI plus element ids
  var lazy = {};
  Array.prototype.forEach.call(document.scripts, function (s) {
    var re = /var s='(data:image[^']+)';\s*var ii=\[([^\]]*)\]/g, m;
    while ((m = re.exec(s.textContent))) {
      var data = m[1].replace(/\\x3d/g, '=').replace(/\\\//g, '/');
      m[2].split(',').forEach(function (id) { lazy[id.replace(/'/g, '').trim()] = data; });
    }
  });
  // Page URL and thumbnail of Lens matches, keyed by result id in the script data
  var real = {};
  Array.prototype.forEach.call(document.scripts, function (s) {
    var re = /\[0,"([\w-]+)",\["(https:\/\/encrypted-tbn[^"]+)"[\s\S]{0,2000}?"2003":\[null,"[^"]*","(https?:[^"]+)"/g, m;
    while ((m = re.exec(s.textContent))) {
      try {
        real[m[1]] = { image: JSON.parse('"' + m[2] + '"'), url: JSON.parse('"' + m[3] + '"') };
      } catch (e) {}
    }
  });
  // Other thumbnails and icons are listed as an id to URL map
  Array.prototype.forEach.call(document.scripts, function (s) {
    var re = /"((?:dimg|tsuid)_[\w-]+)":"(https:[^"]+)"/g, m;
    while ((m = re.exec(s.textContent))) {
      lazy[m[1]] = m[2].replace(/\\+u003d/g, '=').replace(/\\+u0026/g, '&').replace(/\\+\//g, '/');
    }
  });
  function target(raw) {
    try {
      var u = new URL(raw, location.href);
      if (/^books\.google\./.test(u.hostname)) return u.href;
      if (/(^|\.)google\.[a-z.]+$/.test(u.hostname)) {
        // Opaque redirect used by Lens result cards
        if (u.pathname === '/goto') return u.href;
        var q = u.searchParams.get('imgrefurl') || (u.pathname === '/url' && (u.searchParams.get('q') || u.searchParams.get('url')));
        if (!q) return null;
        u = new URL(q);
      }
      return /^https?:$/.test(u.protocol) && !/(^|\.)(google\.[a-z.]+|gstatic\.com)$/.test(u.hostname) ? u.href : null;
    } catch (e) { return null; }
  }
  function source(i) {
    return lazy[i.id] || i.getAttribute('data-src') || i.getAttribute('src') || '';
  }
  function isIcon(i) {
    var box = i.closest('[style*="width:"]');
    return box && parseInt(box.style.width, 10) < 48 || i.getAttribute('width') && +i.getAttribute('width') < 48 ||
      i.width > 0 && i.width < 48 || /favicon/.test(source(i));
  }
  function picture(node, icon) {
    var list = node.querySelectorAll('img');
    for (var n = 0; n < list.length; n++) {
      var src = source(list[n]);
      if (!!isIcon(list[n]) === icon && /^(https:|data:image\/(?!gif))/.test(src)) return list[n];
    }
    return null;
  }
  function line(text) {
    return (text || '').trim().split('\n')[0];
  }
  var seen = {}, out = [];
  var originals = {};
  document.querySelectorAll('a[href*="/imgres?"]').forEach(function (a) {
    try {
      var q = new URL(a.getAttribute('href'), location.href).searchParams;
      var w = q.get('w'), h = q.get('h');
      originals[new URL(q.get('imgrefurl')).href] = { full: q.get('imgurl') || '', size: w && h ? w + ' x ' + h : '' };
    } catch (e) {}
  });
  var priced = /^([₫$€£¥₩₹]\s?\d[\d.,]*|\d[\d.,]*\s?[₫€đ])\*?$/;
  // Shopping products carry no link, so they open as a search for that item
  document.querySelectorAll('[data-pid][data-cid]').forEach(function (card) {
    var thumb = picture(card, false), favicon = picture(card, true);
    var photo = card.querySelector('img[alt]:not([alt=""])');
    var head = card.querySelector('[style*="line-clamp"]');
    var title = ((photo && photo.alt) || (head && head.textContent) || '').trim();
    if (!title) return;
    var texts = [];
    card.querySelectorAll('span, div').forEach(function (e) {
      var t = (e.textContent || '').trim();
      if (!e.children.length && t) texts.push(t);
    });
    var at = -1;
    for (var n = 0; at < 0 && n < texts.length; n++) if (priced.test(texts[n])) at = n;
    var rest = at < 0 ? [] : texts.slice(at + 1).filter(function (t) { return !priced.test(t) && t[0] !== '('; });
    var condition = rest.length && /^(pre-owned|used|refurbished|đã qua sử dụng)$/i.test(rest[0]) ? rest.shift() : '';
    var shop = rest[0] || '';
    var rated = rest.filter(function (t) { return /^[0-5][.,]\d$/.test(t); })[0];
    var query = encodeURIComponent((title + ' ' + shop).trim());
    out.push({
      title: title, price: at < 0 ? '' : texts[at], source: shop, about: '',
      url: new URL('/search?udm=28&q=' + query, location.href).href + '#' + card.getAttribute('data-pid'),
      image: thumb ? source(thumb) : '', icon: favicon ? source(favicon) : '',
      meta: [rated ? '★ ' + rated : '', condition].filter(Boolean).join(' · ')
    });
  });
  document.querySelectorAll('a[href], [data-lpage]').forEach(function (a) {
    var url = target(a.getAttribute('data-lpage') || a.getAttribute('href'));
    if (!url || seen[url]) return;
    // A card is the largest ancestor that holds only this link
    var card = a;
    for (var depth = 0; depth < 4 && card.parentElement; depth++) {
      if (card.parentElement.querySelectorAll('a[href]').length > 1) break;
      card = card.parentElement;
    }
    var thumb = picture(card, false), favicon = picture(card, true);
    var image = thumb ? source(thumb) : '', icon = favicon ? source(favicon) : '';
    var name = '';
    var holder = favicon && favicon.closest('[style*="width:"]');
    for (var up = 0; holder && up < 2 && !holder.nextElementSibling; up++) holder = holder.parentElement;
    if (holder && holder.nextElementSibling) name = (holder.nextElementSibling.textContent || '').trim();
    var meta = '';
    var rating = card.querySelector('[role="img"][aria-label]');
    if (rating && rating.parentElement) {
      var info = (rating.parentElement.textContent || '').trim().replace(/\s*·\s*/g, ' · ');
      if (/^\d/.test(info) && info.length < 60) meta = '★ ' + info.replace('(', ' (');
    }
    // Lens cards carry their result id next to the link
    var match = null;
    for (var node = a, level = 0; !match && node && level < 3; level++, node = node.parentElement) {
      var tag = node.querySelector('[id^="e-"]');
      if (tag) match = real[tag.id.slice(2)];
    }
    var head = a.querySelector('h3, [role="heading"]');
    var img = a.querySelector('img[alt]:not([alt=""])');
    var title = line(head && head.innerText) || line(a.getAttribute('aria-label')) ||
      line(a.parentElement.getAttribute('aria-label')) ||
      line(a.innerText) || line(img && img.alt) || line(card.innerText);
    if (!title) return;
    // Redirect links without heading or thumbnail are sidebar duplicates
    if (!image && !match && !head && url.indexOf('/goto?') > 0) return;
    seen[url] = true;
    if (match) {
      url = match.url;
      image = match.image;
    }
    if (seen[url] === 2) return;
    seen[url] = 2;
    var price = '';
    var leaves = card.querySelectorAll('span, div');
    for (var k = 0; !price && k < leaves.length; k++) {
      var t = (leaves[k].textContent || '').trim();
      if (!leaves[k].children.length && t.length < 20 && /^([₫$€£¥₩₹]\s?\d[\d.,]*|\d[\d.,]*\s?[₫€đ])\*?$/.test(t)) price = t;
    }
    var about = '';
    var clamps = card.querySelectorAll('[style*="line-clamp"]');
    for (var c = 0; !about && c < clamps.length; c++) {
      var body = (clamps[c].textContent || '').trim();
      if (!clamps[c].closest('h3, [role="heading"]') && body !== title && body.length > 30) about = body;
    }
    out.push({
      title: title, url: url, image: image, price: price,
      icon: icon, source: name, meta: meta, about: about,
      full: (originals[url] || {}).full || '', size: (originals[url] || {}).size || ''
    });
  });
  return JSON.stringify(out.slice(0, 300));
})(window.raw)
"""

// One request per search: the page is fetched and parsed without being rendered
fun fetchScript(url: String) = """
(function () {
  window.raw = null;
  window.done = false;
  window.code = 0;
  window.blocked = false;
  fetch(${JSONObject.quote(url)})
    .then(function (r) {
      window.code = r.status;
      window.blocked = r.status === 429 || r.url.indexOf('/sorry/') >= 0;
      return r.ok ? r.text() : '';
    })
    .then(function (html) { window.raw = new DOMParser().parseFromString(html, 'text/html'); })
    .finally(function () { window.done = true; });
})()
"""

// The same parser over the page as drawn
val PARSE_SHOWN_SCRIPT = PARSE_SCRIPT.replace("})(window.raw)", "})(window.document)")

// evaluateJavascript returns the script result as a JSON string literal
fun parseResults(value: String): List<Hit> = runCatching {
    val array = JSONArray(JSONTokener(value).nextValue() as String)
    List(array.length()) {
        val item = array.getJSONObject(it)
        fun text(key: String) = item.getString(key)
        Hit(
            text("title"), text("url"), text("image"), text("price"),
            text("icon"), text("source"), text("meta"), text("about"),
            full = item.optString("full"), size = item.optString("size")
        )
    }
}.getOrDefault(emptyList())

private fun thumbnail(source: String) = runCatching {
    val bytes = when {
        source.startsWith("data:") -> Base64.decode(source.substringAfter(','), Base64.DEFAULT)
        source.startsWith("https:") -> URL(source).openConnection().run {
            connectTimeout = 3_000
            readTimeout = 3_000
            getInputStream().use { it.readBytes() }
        }
        else -> return@runCatching null
    }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
}.getOrNull()

suspend fun withThumbnails(hits: List<Hit>): List<Hit> = coroutineScope {
    val gate = Semaphore(12)
    hits.map {
        async(Dispatchers.IO) {
            gate.withPermit { it.copy(picture = thumbnail(it.image), favicon = thumbnail(it.icon)) }
        }
    }.awaitAll()
}

// Downsampled so a huge original cannot exhaust memory
fun originalImage(source: String): ImageBitmap? = runCatching {
    if (!source.startsWith("https:")) return@runCatching null
    val bytes = URL(source).openConnection().run {
        connectTimeout = 5_000
        readTimeout = 5_000
        if (contentLengthLong > 15_000_000) return@runCatching null
        getInputStream().use { it.readBytes() }
    }
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    var sample = 1
    while (maxOf(options.outWidth, options.outHeight) / sample > 2048) sample *= 2
    options.inSampleSize = sample
    options.inJustDecodeBounds = false
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
}.getOrNull()

// Fixed cell sizes keep the grid from reflowing while it scrolls
@Composable
fun ResultList(results: List<Hit>, modifier: Modifier, onOpen: (Hit) -> Unit) {
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Fixed(2),
        modifier = modifier,
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalItemSpacing = 8.dp
    ) {
        items(
            results, key = { it.url },
            span = { if (it.picture == null) StaggeredGridItemSpan.FullLine else StaggeredGridItemSpan.SingleLane }
        ) { HitCard(it) { onOpen(it) } }
    }
}

@Composable
private fun HitCard(hit: Hit, onClick: () -> Unit) = Card(
    onClick = onClick,
    modifier = Modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.largeIncreased
) {
    hit.picture?.let {
        Box {
            Image(it, null, Modifier.fillMaxWidth().aspectRatio(1f), contentScale = ContentScale.Crop)
            if (hit.price.isNotEmpty()) Surface(
                Modifier.align(Alignment.BottomStart).padding(8.dp), shape = MaterialTheme.shapes.small
            ) {
                Text(hit.price, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelLargeEmphasized)
            }
        }
    }
    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            hit.favicon?.let { Image(it, null, Modifier.size(16.dp).clip(CircleShape)) }
            Text(
                hit.source.ifEmpty { android.net.Uri.parse(hit.url).host.orEmpty() }, maxLines = 1,
                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium
            )
        }
        Text(hit.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmallEmphasized)
        if (hit.picture == null && hit.price.isNotEmpty()) Text(hit.price, style = MaterialTheme.typography.labelLarge)
        if (hit.meta.isNotEmpty()) Text(hit.meta, maxLines = 1, style = MaterialTheme.typography.bodySmall)
        if (hit.about.isNotEmpty()) Text(
            hit.about, maxLines = 3, overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall
        )
    }
}
