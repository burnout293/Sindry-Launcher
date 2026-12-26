package io.github.burnout293.launcher.ui

import android.text.format.DateUtils
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.burnout293.launcher.R
import io.github.burnout293.launcher.Runner
import io.github.burnout293.launcher.news.Article
import io.github.burnout293.launcher.news.NewsOptions
import io.github.burnout293.launcher.news.NewsRepository
import kotlinx.coroutines.flow.distinctUntilChanged

@Composable
fun NewsPage(runner: Runner) {
    val app = LocalApp.current
    val shell = LocalShell.current
    val look = LocalLook.current
    val news by app.news.state.collectAsState()
    val options by app.news.options.collectAsState()
    val returns by runner.returns.collectAsState()
    val themes = options?.let { it.themes.isNotEmpty() && NewsOptions.THEME in it } == true
    val installed = remember(returns, news) { app.news.isSindryNewsInstalled }
    LaunchedEffect(Unit) {
        snapshotFlow { shell.x.value < .5f }.distinctUntilChanged().collect { app.news.visible = it }
    }
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = top + 8.dp, bottom = bottom + 24.dp)) {
        item("title") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.news), Modifier.weight(1f), style = Type.title)
                if (installed) GlyphButton(R.drawable.g_external_link, stringResource(R.string.news_open)) { runner.openNews() }
                if (themes) GlyphButton(R.drawable.g_sliders_horizontal, stringResource(R.string.news_themes)) { shell.show(Sheet.NewsThemes) }
                if (news.loading) CircularProgressIndicator(Modifier.padding(12.dp).size(20.dp), Color.White, 2.dp)
                else GlyphButton(R.drawable.g_refresh_cw, stringResource(R.string.refresh)) { app.news.refresh(force = true) }
            }
        }
        // Shown only once Sindry News can really be downloaded.
        if (NewsRepository.SINDRY_NEWS_PAGE.isNotEmpty() && !news.fromSindryNews && !installed) item("offer") {
            Column(
                Modifier.padding(vertical = 8.dp).fillMaxWidth().background(look.card, RoundedCornerShape(12.dp)).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.news_offer), style = Type.small)
                PillButton(stringResource(R.string.news_download), glyph = R.drawable.g_download) { runner.openLink(NewsRepository.SINDRY_NEWS_PAGE) }
            }
        }
        if (news.failed && !news.loading) item("failed") {
            Text(stringResource(if (news.articles.isEmpty()) R.string.news_failed else R.string.news_old), Modifier.padding(vertical = 10.dp), style = Type.small, color = look.dim)
        }
        if (news.fromSindryNews && news.articles.isEmpty() && !news.failed) item("nothing") {
            Text(stringResource(R.string.news_nothing), Modifier.padding(vertical = 14.dp), style = Type.body)
            Flow {
                if (themes) PillButton(stringResource(R.string.news_themes), glyph = R.drawable.g_sliders_horizontal) { shell.show(Sheet.NewsThemes) }
                PillButton(stringResource(R.string.news_open), glyph = R.drawable.g_external_link) { runner.openNews() }
            }
        }
        itemsIndexed(news.articles, key = { _, article -> article.link }) { i, article ->
            // The first story that has a picture is given more room.
            // The menu only makes sense for what Sindry News chose.
            val menu: (() -> Unit)? = if (news.fromSindryNews && options?.onArticles == true) ({ shell.show(Sheet.NewsArticle(article)) }) else null
            if (i == 0 && article.image != null) Headline(article, menu) { runner.openLink(article.link) }
            else Story(article, i > 0, menu) { runner.openLink(article.link) }
        }
    }
}

@Composable
private fun Details(article: Article, menu: (() -> Unit)?) = Row(verticalAlignment = Alignment.CenterVertically) {
    Text(details(article), Modifier.weight(1f), style = Type.small, color = LocalLook.current.dim)
    if (menu != null) GlyphButton(R.drawable.g_ellipsis_vertical, stringResource(R.string.news_article_menu), onClick = menu)
}

private fun details(article: Article): String =
    listOfNotNull(article.theme, article.source).joinToString(", ") + ", " +
        DateUtils.getRelativeTimeSpanString(article.time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString().replaceFirstChar { it.lowercase() }

@Composable
private fun Headline(article: Article, menu: (() -> Unit)?, onClick: () -> Unit) = Column(
    Modifier.fillMaxWidth().pressable(article.title, onClick, menu).padding(top = 6.dp, bottom = if (menu != null) 4.dp else 16.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp),
) {
    Picture(article.image!!, 1200, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
    Text(article.title, Modifier.padding(top = 5.dp), style = Type.strong.copy(fontSize = 21.sp, lineHeight = 27.sp))
    Details(article, menu)
}

@Composable
private fun Story(article: Article, line: Boolean, menu: (() -> Unit)?, onClick: () -> Unit) = Column(Modifier.pressable(article.title, onClick, menu)) {
    if (line) HorizontalDivider(color = LocalLook.current.rule)
    Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = if (menu != null) 4.dp else 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(if (menu != null) 0.dp else 5.dp)) {
            Text(article.title, style = Type.strong)
            Details(article, menu)
        }
        article.image?.let { Picture(it, 400, Modifier.size(96.dp, 78.dp)) }
    }
}

@Composable
private fun Picture(url: String, edge: Int, modifier: Modifier) {
    val pictures = LocalApp.current.pictures
    val picture by produceState(pictures.cached(url, edge), url) { if (value == null) value = pictures.load(url, edge) }
    Box(modifier.clip(RoundedCornerShape(10.dp)).background(LocalLook.current.card)) {
        picture?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}
