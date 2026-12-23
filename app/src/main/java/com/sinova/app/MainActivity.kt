package com.sinova.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Night = Color(0xFF080B16)
private val Panel = Color(0xFF11182A)
private val Blue = Color(0xFF4D8DFF)
private val Violet = Color(0xFF9A65FF)
private val Muted = Color(0xFF9AA7C2)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(8, 11, 22)
        window.navigationBarColor = android.graphics.Color.rgb(8, 11, 22)
        setContent { SinovaApp() }
    }
}

private data class Film(val title: String, val genre: String, val year: String, val rating: String, val mark: String, val colors: List<Color>)

private val films = listOf(
    Film("Beyond the Night", "علمی‌تخیلی", "2025", "8.7", "BN", listOf(Color(0xFF173B66), Color(0xFF6D4ACB))),
    Film("Last Horizon", "ماجراجویی", "2024", "8.2", "LH", listOf(Color(0xFF8A452D), Color(0xFFDB9A53))),
    Film("Silent City", "درام", "2025", "7.9", "SC", listOf(Color(0xFF263B4C), Color(0xFF647D8D))),
    Film("Neon Run", "اکشن", "2023", "8.4", "NR", listOf(Color(0xFF174E56), Color(0xFF8A3B91)))
)

@Composable
private fun SinovaApp() {
    var tab by remember { mutableIntStateOf(0) }
    var genre by remember { mutableStateOf("همه") }
    var query by remember { mutableStateOf("") }
    var detail by remember { mutableStateOf<Film?>(null) }
    var favorites by remember { mutableStateOf(setOf<String>()) }

    MaterialTheme(colorScheme = darkColorScheme(background = Night, surface = Panel, primary = Blue, secondary = Violet)) {
        Surface(Modifier.fillMaxSize(), color = Night) {
            if (detail != null) {
                DetailScreen(detail!!, detail!!.title in favorites, { title ->
                    favorites = if (title in favorites) favorites - title else favorites + title
                }) { detail = null }
            } else {
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f)) {
                    when (tab) {
                        0 -> HomeScreen(genre, { genre = it }, query, { query = it }, favorites,
                            { title -> favorites = if (title in favorites) favorites - title else favorites + title },
                            { detail = it })
                        1 -> SearchScreen(query, { query = it }, { detail = it })
                        else -> SavedScreen(favorites) { title -> detail = films.firstOrNull { it.title == title } }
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
private fun HomeScreen(
    genre: String, onGenre: (String) -> Unit, query: String, onQuery: (String) -> Unit,
    favorites: Set<String>, onFavorite: (String) -> Unit, onFilm: (Film) -> Unit
) {
    val genres = listOf("همه", "اکشن", "درام", "علمی‌تخیلی", "ماجراجویی")
    val shown = films.filter { (genre == "همه" || it.genre == genre) && it.title.contains(query, true) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().padding(22.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("SINOVA", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
                Text("دنیای فیلم و سریال", color = Muted, fontSize = 11.sp)
            }
            Box(Modifier.size(42.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Blue, Violet))), contentAlignment = Alignment.Center) {
                Text("S", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black)
            }
        }
        OutlinedTextField(
            value = query, onValueChange = onQuery, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            placeholder = { Text("جستجوی فیلم، سریال یا ژانر…", color = Muted) },
            leadingIcon = { Icon(Icons.Rounded.Search, null, tint = Muted) }, singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Blue, unfocusedBorderColor = Panel, focusedContainerColor = Panel, unfocusedContainerColor = Panel)
        )
        Text("پیشنهاد ویژه", Modifier.padding(start = 22.dp, top = 26.dp, bottom = 12.dp), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Box(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).height(185.dp).clip(RoundedCornerShape(24.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF17436C), Color(0xFF31245F), Color(0xFF10182B))))
                .clickable { onFilm(films.first()) }.padding(20.dp)
        ) {
            Column(Modifier.align(Alignment.CenterStart)) {
                Text("انتخاب سردبیر", color = Color(0xFFB7C9FF), fontSize = 11.sp)
                Spacer(Modifier.height(8.dp))
                Text("Beyond the Night", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold)
                Text("ماجراجویی فراتر از مرزهای زمان", color = Color.White.copy(alpha = .75f), fontSize = 12.sp)
                Spacer(Modifier.height(14.dp))
                Text("مشاهده جزئیات  ›", color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
        Text("دسته‌بندی‌ها", Modifier.padding(start = 22.dp, top = 25.dp, bottom = 10.dp), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            genres.forEach { item ->
                FilterChip(selected = genre == item, onClick = { onGenre(item) }, label = { Text(item) })
            }
        }
        Text("منتخب سینووا", Modifier.padding(start = 22.dp, top = 22.dp, bottom = 12.dp), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        shown.chunked(2).forEach { group ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                group.forEach { film ->
                    FilmCard(film, film.title in favorites, { onFavorite(film.title) }, { onFilm(film) }, Modifier.weight(1f))
                }
                if (group.size == 1) Spacer(Modifier.weight(1f))
            }
            Spacer(Modifier.height(14.dp))
        }
        Spacer(Modifier.height(18.dp))
    }
}

@Composable
private fun FilmCard(film: Film, saved: Boolean, onSave: () -> Unit, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier) {
        Box(Modifier.fillMaxWidth().height(165.dp).clip(RoundedCornerShape(18.dp)).background(Brush.linearGradient(film.colors)).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
            Text(film.mark, color = Color.White.copy(alpha = .85f), fontSize = 42.sp, fontWeight = FontWeight.Black)
            Text(if (saved) "♥" else "♡", Modifier.align(Alignment.TopEnd).clickable(onClick = onSave).padding(10.dp), color = Color.White, fontSize = 23.sp)
            Text("★ " + film.rating, Modifier.align(Alignment.BottomStart).padding(9.dp), color = Color.White, fontSize = 11.sp)
        }
        Text(film.title, Modifier.padding(top = 8.dp), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        Text(film.year + "  •  " + film.genre, color = Muted, fontSize = 10.sp)
    }
}

@Composable
private fun SearchScreen(query: String, onQuery: (String) -> Unit, onFilm: (Film) -> Unit) {
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Text("جستجو", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(query, onQuery, Modifier.fillMaxWidth(), placeholder = { Text("نام فیلم یا سریال…") }, singleLine = true)
        Spacer(Modifier.height(14.dp))
        films.filter { it.title.contains(query, true) }.forEach { film ->
            Text(film.title + "   •   " + film.genre, Modifier.fillMaxWidth().padding(vertical = 6.dp)
                .clip(RoundedCornerShape(12.dp)).background(Panel).clickable { onFilm(film) }.padding(16.dp), color = Color.White)
        }
    }
}

@Composable
private fun SavedScreen(favorites: Set<String>, onFilm: (String) -> Unit) {
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Text("علاقه‌مندی‌ها", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(14.dp))
        val saved = films.filter { it.title in favorites }
        if (saved.isEmpty()) Text("هنوز عنوانی ذخیره نکرده‌ای.", color = Muted)
        saved.forEach { film ->
            Text(film.title + "   •   " + film.genre, Modifier.fillMaxWidth().padding(vertical = 6.dp)
                .clip(RoundedCornerShape(12.dp)).background(Panel).clickable { onFilm(film.title) }.padding(16.dp), color = Color.White)
        }
    }
}

@Composable
private fun DetailScreen(film: Film, saved: Boolean, onSave: (String) -> Unit, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text("‹  بازگشت", Modifier.clickable(onClick = onBack).padding(vertical = 10.dp), color = Blue)
        Box(Modifier.fillMaxWidth().height(250.dp).clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(film.colors)), contentAlignment = Alignment.Center) {
            Text(film.mark, color = Color.White, fontSize = 70.sp, fontWeight = FontWeight.Black)
        }
        Spacer(Modifier.height(18.dp))
        Text(film.title, color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.ExtraBold)
        Text(film.year + "  •  " + film.genre + "  •  ★ " + film.rating, color = Muted, modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(18.dp))
        Text("درباره عنوان", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Text("این صفحه نمونه‌ای از جزئیات عنوان در سینوواست. اطلاعات رسمی، خلاصه داستان، عوامل و نسخه‌های صوتی پس از اتصال کاتالوگ دارای مجوز نمایش داده می‌شوند.", color = Muted, modifier = Modifier.padding(top = 8.dp))
        Spacer(Modifier.height(20.dp))
        Button(onClick = { onSave(film.title) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Icon(Icons.Rounded.BookmarkBorder, null)
            Spacer(Modifier.width(8.dp))
            Text(if (saved) "حذف از ذخیره‌ها" else "افزودن به علاقه‌مندی‌ها")
        }
        Spacer(Modifier.height(12.dp))
        Text("پخش آنلاین پس از اتصال منبع محتوای مجاز فعال می‌شود.", color = Muted, fontSize = 12.sp)
    }
}
