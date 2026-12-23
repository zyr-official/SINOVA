package com.sinova.app

import android.os.Bundle
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private const val API_BASE = "https://api.pingooshop.ir"
private val Night = Color(0xFF080B16)
private val Panel = Color(0xFF11182A)
private val Blue = Color(0xFF4D8DFF)
private val Violet = Color(0xFF9A65FF)
private val Muted = Color(0xFF9AA7C2)

data class Episode(val id: Int, val season: Int, val number: Int, val name: String, val streamUrl: String)
data class Film(
    val id: Int, val slug: String, val title: String, val type: String, val synopsis: String,
    val year: Int?, val genre: String, val posterUrl: String, val streamUrl: String,
    val episodes: List<Episode> = emptyList()
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(8, 11, 22)
        window.navigationBarColor = android.graphics.Color.rgb(8, 11, 22)
        setContent { SinovaApp() }
    }
}

private fun JSONObject.str(key: String) = optString(key, "").takeUnless { it == "null" } ?: ""
private fun parseEpisode(o: JSONObject) = Episode(o.optInt("id"), o.optInt("season"), o.optInt("episode"), o.str("name"), o.str("stream_url"))
private fun parseFilm(o: JSONObject): Film {
    val eps = mutableListOf<Episode>()
    val array = o.optJSONArray("episodes") ?: JSONArray()
    for (i in 0 until array.length()) eps += parseEpisode(array.getJSONObject(i))
    return Film(o.optInt("id"), o.str("slug"), o.str("title"), o.str("type"), o.str("synopsis"),
        if (o.isNull("year")) null else o.optInt("year"), o.str("genre"), o.str("poster_url"), o.str("stream_url"), eps)
}
private suspend fun loadCatalog(): List<Film> = withContext(Dispatchers.IO) {
    val connection = (URL("$API_BASE/api/titles").openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"; connectTimeout = 12000; readTimeout = 15000
        setRequestProperty("Accept", "application/json")
    }
    try {
        if (connection.responseCode !in 200..299) error("پاسخ سرور: ${connection.responseCode}")
        val body = connection.inputStream.bufferedReader().use { it.readText() }
        val array = JSONArray(body)
        (0 until array.length()).map { parseFilm(array.getJSONObject(it)) }
    } finally { connection.disconnect() }
}
private suspend fun loadDetail(id: Int): Film = withContext(Dispatchers.IO) {
    val connection = (URL("$API_BASE/api/titles/$id").openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"; connectTimeout = 12000; readTimeout = 15000
    }
    try {
        if (connection.responseCode !in 200..299) error("دریافت جزئیات ناموفق بود")
        parseFilm(JSONObject(connection.inputStream.bufferedReader().use { it.readText() }))
    } finally { connection.disconnect() }
}

@Composable
private fun SinovaApp() {
    val appContext = LocalContext.current
    val favoritesPrefs = remember { appContext.getSharedPreferences("sinova_preferences", android.content.Context.MODE_PRIVATE) }
    var films by remember { mutableStateOf<List<Film>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var tab by remember { mutableIntStateOf(0) }
    var genre by remember { mutableStateOf("همه") }
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<Film?>(null) }
    var favorites by remember { mutableStateOf(favoritesPrefs.getStringSet("favorites", emptySet())?.mapNotNull { it.toIntOrNull() }?.toSet() ?: emptySet()) }
    var playing by remember { mutableStateOf<Pair<String, String>?>(null) }

    val scope = rememberCoroutineScope()
    fun refresh() {
        scope.launch {
            loading = true; error = null
            try { films = loadCatalog() } catch (e: Exception) { error = e.message ?: "خطا در ارتباط با سرور" }
            loading = false
        }
    }
    LaunchedEffect(Unit) { refresh() }
    LaunchedEffect(favorites) { favoritesPrefs.edit().putStringSet("favorites", favorites.map { it.toString() }.toSet()).apply() }

    MaterialTheme(colorScheme = darkColorScheme(background = Night, surface = Panel, primary = Blue, secondary = Violet)) {
        Surface(Modifier.fillMaxSize(), color = Night) {
            when {
                playing != null -> PlayerScreen(playing!!.first, playing!!.second) { playing = null }
                selected != null -> {
                    val item = selected!!
                    DetailScreen(item, item.id in favorites,
                        { favorites = if (item.id in favorites) favorites - item.id else favorites + item.id },
                        { selected = null },
                        { url, label -> playing = url to label },
                        )
                }
                else -> Column(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f)) {
                        when (tab) {
                            0 -> HomeScreen(films, loading, error, genre, { genre = it }, query, { query = it },
                                favorites, { id -> favorites = if (id in favorites) favorites - id else favorites + id },
                                { selected = it }, { refresh() })
                            1 -> SearchScreen(films, query, { query = it }, { selected = it })
                            else -> SavedScreen(films.filter { it.id in favorites }) { selected = it }
                        }
                    }
                    NavigationBar(containerColor = Color(0xFF0D1221)) {
                        NavigationBarItem(tab == 0, { tab = 0 }, icon = { Icon(Icons.Rounded.Home, null) }, label = { Text("خانه") })
                        NavigationBarItem(tab == 1, { tab = 1 }, icon = { Icon(Icons.Rounded.Search, null) }, label = { Text("جستجو") })
                        NavigationBarItem(tab == 2, { tab = 2 }, icon = { Icon(Icons.Rounded.BookmarkBorder, null) }, label = { Text("ذخیره‌ها") })
                    }
                }
            }
        }
    }
}

@Composable
private fun Header() {
    Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("SINOVA", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
            Text("دنیای فیلم و سریال", color = Muted, fontSize = 11.sp)
        }
        Box(Modifier.size(42.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Blue, Violet))), contentAlignment = Alignment.Center) {
            Text("S", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black)
        }
    }
}

@Composable
private fun HomeScreen(
    films: List<Film>, loading: Boolean, error: String?, genre: String, onGenre: (String) -> Unit,
    query: String, onQuery: (String) -> Unit, favorites: Set<Int>, onFavorite: (Int) -> Unit,
    onFilm: (Film) -> Unit, onRefresh: () -> Unit
) {
    val genres = listOf("همه", "اکشن", "درام", "کمدی", "علمی‌تخیلی", "ماجراجویی", "ترسناک")
    val shown = films.filter { (genre == "همه" || it.genre.contains(genre, true)) &&
        (query.isBlank() || it.title.contains(query, true) || it.genre.contains(query, true)) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Header()
        OutlinedTextField(query, onQuery, Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            placeholder = { Text("جستجوی فیلم، سریال یا ژانر…", color = Muted) },
            leadingIcon = { Icon(Icons.Rounded.Search, null, tint = Muted) }, singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Blue, unfocusedBorderColor = Panel,
                focusedContainerColor = Panel, unfocusedContainerColor = Panel, focusedTextColor = Color.White, unfocusedTextColor = Color.White))
        Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 25.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("منتخب سینووا", Modifier.weight(1f), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            IconButton(onClick = onRefresh) { Icon(Icons.Rounded.Refresh, "بارگذاری مجدد", tint = Blue) }
        }
        when {
            loading -> Box(Modifier.fillMaxWidth().height(130.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Violet) }
            error != null -> Column(Modifier.fillMaxWidth().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("اتصال به سرور برقرار نشد", color = Color.White, fontWeight = FontWeight.Bold)
                Text(error, color = Muted, modifier = Modifier.padding(8.dp))
                Button(onClick = onRefresh) { Text("تلاش دوباره") }
            }
            films.isEmpty() -> Text("هنوز فیلم یا سریالی منتشر نشده است.", Modifier.padding(22.dp), color = Muted)
            else -> {
                val featured = films.first()
                Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp).height(175.dp).clip(RoundedCornerShape(24.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF17436C), Color(0xFF31245F), Panel)))
                    .clickable { onFilm(featured) }.padding(20.dp)) {
                    Column(Modifier.align(Alignment.CenterStart)) {
                        Text("پیشنهاد ویژه", color = Color(0xFFB7C9FF), fontSize = 11.sp)
                        Text(featured.title, color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold)
                        Text(featured.year?.toString() ?: "جدید", color = Muted)
                        Text("مشاهده جزئیات  ›", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        Text("دسته‌بندی‌ها", Modifier.padding(start = 22.dp, top = 25.dp, bottom = 10.dp), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            genres.forEach { item -> FilterChip(selected = genre == item, onClick = { onGenre(item) }, label = { Text(item) }) }
        }
        Text("همه عنوان‌ها", Modifier.padding(start = 22.dp, top = 22.dp, bottom = 12.dp), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        shown.chunked(2).forEach { group ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                group.forEach { film ->
                    FilmCard(film, film.id in favorites, { onFavorite(film.id) }, { onFilm(film) }, Modifier.weight(1f))
                }
                if (group.size == 1) Spacer(Modifier.weight(1f))
            }
            Spacer(Modifier.height(14.dp))
        }
        if (!loading && error == null && films.isNotEmpty() && shown.isEmpty())
            Text("موردی در این دسته‌بندی پیدا نشد.", Modifier.padding(22.dp), color = Muted)
        Spacer(Modifier.height(18.dp))
    }
}

@Composable
private fun FilmCard(film: Film, saved: Boolean, onSave: () -> Unit, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().height(165.dp).clip(RoundedCornerShape(18.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF173B66), Color(0xFF6D4ACB)))), contentAlignment = Alignment.Center) {
            if (film.posterUrl.isNotBlank()) AsyncImage(model = film.posterUrl, contentDescription = film.title,
                modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Text(film.title.take(2).uppercase(), color = Color.White.copy(alpha = .85f), fontSize = 42.sp, fontWeight = FontWeight.Black)
            IconButton(onClick = onSave, modifier = Modifier.align(Alignment.TopEnd)) {
                Icon(if (saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder, null, tint = Color.White)
            }
            Text(if (film.type == "series") "سریال" else "فیلم",
                Modifier.align(Alignment.BottomStart).padding(9.dp).clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha=.55f)).padding(horizontal=8.dp, vertical=4.dp),
                color = Color.White, fontSize = 10.sp)
        }
        Text(film.title, Modifier.padding(top = 8.dp), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(listOfNotNull(film.year?.toString(), film.genre.takeIf { it.isNotBlank() }).joinToString(" • "), color = Muted, fontSize = 10.sp, maxLines = 1)
    }
}

@Composable
private fun SearchScreen(films: List<Film>, query: String, onQuery: (String) -> Unit, onFilm: (Film) -> Unit) {
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Text("جستجو", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(query, onQuery, Modifier.fillMaxWidth(), placeholder = { Text("نام فیلم یا سریال…") }, singleLine = true)
        Spacer(Modifier.height(14.dp))
        val results = films.filter { it.title.contains(query, true) || it.genre.contains(query, true) }
        if (results.isEmpty()) Text("نتیجه‌ای پیدا نشد.", color = Muted)
        results.forEach { film ->
            Text(film.title + "   •   " + film.genre, Modifier.fillMaxWidth().padding(vertical = 6.dp)
                .clip(RoundedCornerShape(12.dp)).background(Panel).clickable { onFilm(film) }.padding(16.dp), color = Color.White)
        }
    }
}

@Composable
private fun SavedScreen(films: List<Film>, onFilm: (Film) -> Unit) {
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Text("علاقه‌مندی‌ها", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(14.dp))
        if (films.isEmpty()) Text("هنوز عنوانی ذخیره نکرده‌ای.", color = Muted)
        films.forEach { film ->
            Text(film.title + "   •   " + film.genre, Modifier.fillMaxWidth().padding(vertical = 6.dp)
                .clip(RoundedCornerShape(12.dp)).background(Panel).clickable { onFilm(film) }.padding(16.dp), color = Color.White)
        }
    }
}

@Composable
private fun DetailScreen(
    film: Film, saved: Boolean, onSave: () -> Unit, onBack: () -> Unit,
    onPlay: (String, String) -> Unit
) {
    var detail by remember(film.id) { mutableStateOf(film) }
    LaunchedEffect(film.id) { try { detail = loadDetail(film.id) } catch (_: Exception) { } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text("‹  بازگشت", Modifier.clickable(onClick = onBack).padding(vertical = 10.dp), color = Blue)
        Box(Modifier.fillMaxWidth().height(230.dp).clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF17436C), Color(0xFF31245F), Panel))), contentAlignment = Alignment.Center) {
            if (detail.posterUrl.isNotBlank()) AsyncImage(model = detail.posterUrl, contentDescription = detail.title,
                modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Text(detail.title.take(2).uppercase(), color = Color.White, fontSize = 68.sp, fontWeight = FontWeight.Black)
        }
        Spacer(Modifier.height(18.dp))
        Text(detail.title, color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.ExtraBold)
        Text(listOfNotNull(detail.year?.toString(), detail.genre, if (detail.type == "series") "سریال" else "فیلم").joinToString("  •  "), color = Muted, modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(18.dp))
        Text("درباره عنوان", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Text(detail.synopsis.ifBlank { "توضیحات این عنوان هنوز ثبت نشده است." }, color = Muted, modifier = Modifier.padding(top = 8.dp))
        Spacer(Modifier.height(18.dp))
        OutlinedButton(onClick = onSave, modifier = Modifier.fillMaxWidth()) {
            Icon(if (saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder, null)
            Spacer(Modifier.width(8.dp)); Text(if (saved) "حذف از علاقه‌مندی‌ها" else "افزودن به علاقه‌مندی‌ها")
        }
        if (detail.type == "movie") {
            Spacer(Modifier.height(10.dp))
            Button(onClick = { if (detail.streamUrl.isNotBlank()) onPlay(detail.streamUrl, detail.title) },
                enabled = detail.streamUrl.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                Text(if (detail.streamUrl.isBlank()) "پخش به‌زودی (منبع مجاز ثبت نشده)" else "پخش فیلم")
            }
        } else {
            Text("قسمت‌ها", Modifier.padding(top = 22.dp, bottom = 10.dp), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            if (detail.episodes.isEmpty()) Text("هنوز قسمتی ثبت نشده است.", color = Muted)
            detail.episodes.forEach { ep ->
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(12.dp)).background(Panel).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("فصل ${ep.season} • قسمت ${ep.number}", color = Color.White, fontWeight = FontWeight.Bold)
                        Text(ep.name, color = Muted, fontSize = 12.sp)
                    }
                    Button(onClick = { if (ep.streamUrl.isNotBlank()) onPlay(ep.streamUrl, "${detail.title} - ${ep.name}") },
                        enabled = ep.streamUrl.isNotBlank()) { Text("پخش") }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun PlayerScreen(url: String, title: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val player = remember(url) {
        ExoPlayer.Builder(context).build().apply { setMediaItem(MediaItem.fromUri(url)); prepare(); playWhenReady = true }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Text("‹  بازگشت     $title", Modifier.fillMaxWidth().clickable(onClick = onBack).padding(16.dp), color = Color.White)
        AndroidView(
            factory = { ctx -> PlayerView(ctx).apply { this.player = player; useController = true; layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT) } },
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)
        )
        Text("در صورت وجود زیرنویس در فایل یا جریان ویدئو، از تنظیمات پخش‌کننده آن را انتخاب کن.",
            Modifier.padding(16.dp), color = Muted, fontSize = 12.sp)
    }
}
