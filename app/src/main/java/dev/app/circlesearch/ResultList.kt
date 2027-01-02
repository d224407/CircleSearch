@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package dev.app.circlesearch

import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.util.LruCache
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridScope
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.app.circlesearch.data.UserSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import kotlinx.coroutines.withContext
import java.net.URL

data class Hit(
    val title: String, val url: String, val image: String, val price: String,
    val icon: String, val source: String, val meta: String, val about: String,
    // Original image and its "width x height", when the page lists them
    val full: String = "", val size: String = "",
    // A web result rather than a visual match
    val web: Boolean = false,
    // Address line, other short labels (stock, date, duration) and sitelinks
    val address: String = "", val extra: String = "", val links: List<Link> = emptyList()
)

data class Link(val title: String, val url: String)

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
      if (/^(books|play)\.google\./.test(u.hostname)) return u.href;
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
  // The element with a fixed pixel width around an image; max-width does not count
  function frame(i) {
    for (var e = i, n = 0; e && n < 3; n++, e = e.parentElement) {
      var m = /(^|;)\s*width:\s*(\d+)px/.exec(e.getAttribute('style') || '');
      if (m) return { element: e, width: +m[2] };
    }
    return null;
  }
  function isIcon(i) {
    var box = frame(i);
    return box && box.width < 48 || i.getAttribute('width') && +i.getAttribute('width') < 48 ||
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
  // Visible text pieces in order, without scripts and styles
  function texts(node) {
    var walker = node.ownerDocument.createTreeWalker(node, 4), list = [], t;
    while ((t = walker.nextNode())) {
      var value = t.nodeValue.replace(/\s+/g, ' ').trim();
      if (value && !t.parentElement.closest('script, style, noscript')) list.push({ value: value, node: t });
    }
    return list;
  }
  var marker = '[id^="e-"], a h3, a [role="heading"]';
  // The largest ancestor that holds a single result
  function container(a) {
    var node = a, best = null;
    for (var depth = 0; depth < 10 && node && node !== document.body; depth++, node = node.parentElement) {
      var count = node.querySelectorAll(marker).length;
      if (count > 1 || node.querySelectorAll('a[href]').length > 12) break;
      if (count === 1) best = node;
    }
    if (best) return best;
    var card = a;
    for (var up = 0; up < 4 && card.parentElement; up++) {
      if (card.parentElement.querySelectorAll('a[href]').length > 1) break;
      card = card.parentElement;
    }
    return card;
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
  var money = /^([₫$€£¥₩₹]\s?\d[\d.,]*|\d[\d.,]*\s?[₫€đ])\*?$/;
  document.querySelectorAll('a[href], [data-lpage]').forEach(function (a) {
    // Links inside the AI answer are sources, not results
    if (a.closest('[data-subtree="aimc"]')) return;
    var url = target(a.getAttribute('data-lpage') || a.getAttribute('href'));
    if (!url || seen[url]) return;
    var card = container(a);
    var thumb = picture(card, false), favicon = picture(card, true);
    var image = thumb ? source(thumb) : '', icon = favicon ? source(favicon) : '';
    // The uploaded picture itself is not a result
    if (image.indexOf('lens.usercontent.google.com') >= 0) return;
    // Site name and address sit next to the favicon
    var name = '', address = '';
    var holder = favicon && (frame(favicon) || {}).element;
    for (var up = 0; holder && up < 6 && !holder.nextElementSibling; up++) holder = holder.parentElement;
    if (holder && holder.nextElementSibling) {
      var parts = texts(holder.nextElementSibling);
      name = parts.length ? parts[0].value : '';
      address = parts.length > 1 ? parts[1].value : '';
    }
    var meta = '', ratingRow = null;
    var rating = card.querySelector('[role="img"][aria-label]');
    if (rating) {
      ratingRow = rating.closest('div') || rating.parentElement;
      var info = texts(ratingRow).map(function (t) { return t.value; }).join(' ').replace(/\s*·\s*/g, ' · ').trim();
      if (/^\d/.test(info) && info.length < 100) meta = '★ ' + info.replace(/\s*\(/, ' (');
      else ratingRow = null;
    }
    // Lens cards carry their result id next to the link
    var match = null;
    var tags = card.querySelectorAll('[id^="e-"]');
    if (tags.length === 1) match = real[tags[0].id.slice(2)] || null;
    var head = card.querySelector('a h3, a [role="heading"]');
    var img = a.querySelector('img[alt]:not([alt=""])');
    var clamps = Array.prototype.filter.call(card.querySelectorAll('[style*="line-clamp"]'), function (e) {
      return !e.closest('h3, [role="heading"]') && !e.querySelector('h3, [role="heading"]');
    });
    var label = card.querySelector('[aria-label] > a[href*="/imgres"]');
    var short = clamps.length && line(clamps[0].textContent);
    var title = line(head && head.textContent) || line(label && label.parentElement.getAttribute('aria-label')) ||
      short || line(a.getAttribute('aria-label')) || line(a.parentElement.getAttribute('aria-label')) ||
      line(a.innerText) || line(img && img.alt) || line(card.innerText);
    if (!title) return;
    // Redirect links without heading or thumbnail are sidebar duplicates
    if (!image && !match && !head && url.indexOf('/goto?') > 0) return;
    seen[url] = true;
    var about = '', aboutNode = null;
    for (var c = 0; !about && c < clamps.length; c++) {
      var body = texts(clamps[c]).map(function (t) { return t.value; }).join(' ');
      if (body !== title && body.length > 30) { about = body; aboutNode = clamps[c]; }
    }
    // Sitelinks: the other titled links of a web result
    var links = [];
    if (head) card.querySelectorAll('a[href]').forEach(function (other) {
      var to = target(other.getAttribute('href'));
      var text = line(other.textContent);
      if (!to || to === url || seen[to] || !text || links.length >= 6) return;
      if (other.contains(head) || other.querySelector('img, h3, [role="heading"]')) return;
      seen[to] = true;
      links.push({ title: text, url: to });
    });
    var price = '', extra = [];
    texts(card).forEach(function (t) {
      var v = t.value, e = t.node.parentElement;
      if (money.test(v)) { price = price || v; return; }
      if (v.length > 40 || v.length < 2 || v === title || v === name || v === address || extra.indexOf(v) >= 0) return;
      if (title.indexOf(v) >= 0 || (ratingRow && ratingRow.contains(e)) || (aboutNode && aboutNode.contains(e))) return;
      if (e.closest('h1, h2, h3, [role="heading"], [aria-hidden="true"], [role="button"] [aria-label], button, [style*="line-clamp"]')) return;
      if (links.some(function (l) { return l.title === v; })) return;
      extra.push(v);
    });
    var web = !!head && !tags.length;
    // Thumbnail and title links of one card differ, so the whole card counts as seen
    if (head || tags.length === 1) card.querySelectorAll('a[href]').forEach(function (other) {
      var to = target(other.getAttribute('href'));
      if (to) seen[to] = seen[to] || true;
    });
    if (match) {
      url = match.url;
      image = match.image || image;
    }
    if (seen[url] === 2) return;
    seen[url] = 2;
    var original = originals[url] || {};
    out.push({
      title: title, url: url, image: image, price: price,
      icon: icon, source: name, meta: meta, about: about,
      full: original.full || '', size: original.size || '',
      web: web, address: address === name ? '' : address,
      extra: extra.slice(0, 4).join(' · '), links: links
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

// The AI answer only exists in the rendered page; one line per block, "# " marks a heading
const val ANSWER_SCRIPT = """
(function () {
  var root = document.querySelector('[data-subtree="aimc"] [data-container-id="main-col"]');
  if (!root) return '';
  var copy = root.cloneNode(true);
  copy.querySelectorAll('script, style, button, [role="button"], svg').forEach(function (e) { e.remove(); });
  var lines = [], text = '';
  function flush(prefix) {
    var value = text.replace(/\s+/g, ' ').trim();
    if (value) lines.push((prefix || '') + value);
    text = '';
  }
  (function walk(node) {
    for (var child = node.firstChild; child; child = child.nextSibling) {
      if (child.nodeType === 3) text += child.nodeValue;
      if (child.nodeType !== 1 || /display:\s*none/.test(child.getAttribute('style') || '')) continue;
      var heading = /^H[1-6]$/.test(child.tagName) || child.getAttribute('role') === 'heading';
      var item = child.tagName === 'LI';
      // Screen reader title
      if (child.hasAttribute('data-ignore-copy')) continue;
      if (heading || item || /^(P|UL|OL|TR)$/.test(child.tagName)) flush();
      walk(child);
      if (heading) flush('# ');
      else if (item) flush('\u2022 ');
      else if (/^(P|DIV|TR)$/.test(child.tagName) && node === copy) flush();
    }
  })(copy);
  flush();
  return lines.join('\n');
})()
"""

// evaluateJavascript returns the script result as a JSON string literal
fun parseText(value: String): String = runCatching { JSONTokener(value).nextValue() as String }.getOrDefault("")

fun parseResults(value: String): List<Hit> = runCatching {
    val array = JSONArray(parseText(value))
    List(array.length()) {
        val item = array.getJSONObject(it)
        fun text(key: String) = item.optString(key)
        val links = item.optJSONArray("links")
        Hit(
            text("title"), text("url"), text("image"), text("price"),
            text("icon"), text("source"), text("meta"), text("about"),
            full = text("full"), size = text("size"), web = item.optBoolean("web"),
            address = text("address"), extra = text("extra"),
            links = List(links?.length() ?: 0) { n ->
                val link = links!!.getJSONObject(n)
                Link(link.getString("title"), link.getString("url"))
            }
        )
    }
}.getOrDefault(emptyList())

private val pictures = object : LruCache<String, ImageBitmap>(24 * 1024) {
    // Sized in KiB
    override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4 / 1024
}

private val downloads = Semaphore(8)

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

// Loaded when first drawn, so the list never waits for its images
@Composable
fun rememberPicture(source: String): ImageBitmap? = key(source) {
    val image by produceState<ImageBitmap?>(pictures.get(source), source) {
        if (value == null && source.isNotEmpty()) value = withContext(Dispatchers.IO) {
            downloads.withPermit { thumbnail(source) }?.also { pictures.put(source, it) }
        }
    }
    image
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

// Visual matches as a grid, then web results as full rows, in the order Google sends them
@Composable
fun ResultList(
    results: List<Hit>, answer: String, options: UserSettings, modifier: Modifier,
    onOpen: (Hit) -> Unit, onLink: (String) -> Unit
) {
    val (webHits, visualHits) = results.partition { it.web }
    val web = if (options.webResults) webHits else emptyList()
    val visual = if (options.visualMatches) visualHits else emptyList()
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Fixed(options.columns),
        modifier = modifier,
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalItemSpacing = 8.dp
    ) {
        if (options.aiOverview && answer.isNotEmpty()) {
            item(key = "answer", span = StaggeredGridItemSpan.FullLine) { AnswerCard(answer) }
        }
        fun visualMatches() {
            if (visual.isEmpty()) return
            header("visual", R.string.visual_matches)
            items(
                visual, key = { it.url },
                span = { if (it.image.isEmpty()) StaggeredGridItemSpan.FullLine else StaggeredGridItemSpan.SingleLane }
            ) { VisualCard(it, options) { onOpen(it) } }
        }
        fun webResults() {
            if (web.isEmpty()) return
            header("web", R.string.web_results)
            items(web, key = { it.url }, span = { StaggeredGridItemSpan.FullLine }) {
                WebCard(it, options, { onLink(it.url) }, onLink)
            }
        }
        if (options.webFirst) {
            webResults()
            visualMatches()
        } else {
            visualMatches()
            webResults()
        }
    }
}

private fun LazyStaggeredGridScope.header(key: String, title: Int) =
    item(key = key, span = StaggeredGridItemSpan.FullLine) {
        Text(stringResource(title), Modifier.padding(4.dp), style = MaterialTheme.typography.titleMedium)
    }

@Composable
private fun AnswerCard(answer: String) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Card(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.largeIncreased) {
        Column(Modifier.padding(16.dp).animateContentSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.ai_overview), style = MaterialTheme.typography.titleMediumEmphasized)
            val lines = answer.lines()
            (if (expanded) lines else lines.take(3)).forEach {
                Text(
                    it.removePrefix("# "),
                    style = if (it.startsWith("# ")) MaterialTheme.typography.titleSmall
                    else MaterialTheme.typography.bodyMedium
                )
            }
            if (lines.size > 3) Text(
                stringResource(if (expanded) R.string.show_less else R.string.show_more),
                color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge
            )
        }
    }
}

// Favicon in a circle, site name and, for web results, the address under it
@Composable
private fun SiteRow(hit: Hit, icon: Boolean, address: Boolean) = Row(
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
) {
    (if (icon) rememberPicture(hit.icon) else null)?.let {
        Image(it, null, Modifier.size(if (address) 28.dp else 16.dp).clip(CircleShape))
    }
    Column {
        Text(
            hit.source.ifEmpty { Uri.parse(hit.url).host.orEmpty() }, maxLines = 1,
            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium
        )
        if (address && hit.address.isNotEmpty()) Text(
            hit.address, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
private fun Details(hit: Hit) {
    if (hit.meta.isNotEmpty()) Text(hit.meta, style = MaterialTheme.typography.bodySmall)
    if (hit.extra.isNotEmpty()) Text(
        hit.extra, maxLines = 2, overflow = TextOverflow.Ellipsis,
        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall
    )
}

@Composable
private fun VisualCard(hit: Hit, options: UserSettings, onClick: () -> Unit) = Card(
    onClick = onClick,
    modifier = Modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.largeIncreased
) {
    if (hit.image.isNotEmpty()) Box(
        Modifier.fillMaxWidth().aspectRatio(1f).background(MaterialTheme.colorScheme.surfaceContainerHighest)
    ) {
        rememberPicture(hit.image)?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        if (hit.price.isNotEmpty()) Surface(
            Modifier.align(Alignment.BottomStart).padding(8.dp), shape = MaterialTheme.shapes.small
        ) {
            Text(hit.price, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelLargeEmphasized)
        }
    }
    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SiteRow(hit, options.siteIcons, address = false)
        Text(hit.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmallEmphasized)
        if (hit.image.isEmpty() && hit.price.isNotEmpty()) Text(hit.price, style = MaterialTheme.typography.labelLarge)
        if (options.details) Details(hit)
        if (options.details && hit.about.isNotEmpty()) Text(
            hit.about, maxLines = 3, overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
private fun WebCard(hit: Hit, options: UserSettings, onClick: () -> Unit, onLink: (String) -> Unit) = Card(
    onClick = onClick,
    modifier = Modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.largeIncreased
) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SiteRow(hit, options.siteIcons, address = true)
        Text(
            hit.title, maxLines = 2, overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (options.details && hit.about.isNotEmpty()) Text(
                hit.about, Modifier.weight(1f), maxLines = 4, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium
            )
            // The space is kept while loading so the text does not reflow
            if (hit.image.isNotEmpty()) Box(Modifier.size(88.dp).clip(MaterialTheme.shapes.medium)) {
                rememberPicture(hit.image)?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            }
        }
        if (hit.price.isNotEmpty()) Text(hit.price, style = MaterialTheme.typography.labelLarge)
        if (options.details) Details(hit)
        hit.links.forEach {
            TextButton(onClick = { onLink(it.url) }) { Text(it.title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}
