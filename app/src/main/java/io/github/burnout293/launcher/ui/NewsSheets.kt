package io.github.burnout293.launcher.ui

import android.os.Bundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.burnout293.launcher.R
import io.github.burnout293.launcher.Runner
import io.github.burnout293.launcher.news.Article
import io.github.burnout293.launcher.news.NewsAnswer
import io.github.burnout293.launcher.news.NewsOptions

/** What the page of news can do through Sindry News: the same words as in the app. */
@Composable
fun NewsThemesSheet(runner: Runner) {
    val app = LocalApp.current
    val options by app.news.options.collectAsState()
    Scrolling {
        Head(stringResource(R.string.news_themes), stringResource(R.string.news_themes_why))
        Flow {
            options?.themes.orEmpty().forEach { theme ->
                // Shown at once: the answer of the other app comes a moment later.
                var on by remember(theme) { mutableStateOf(theme.on) }
                Chip(theme.name, on, Role.Checkbox) {
                    on = !on
                    runner.askNews(NewsOptions.THEME, theme.id, Bundle().apply { putBoolean("on", on) }, onFail = { on = theme.on })
                }
            }
        }
        PillButton(stringResource(R.string.news_open), Modifier.padding(top = 18.dp), R.drawable.g_external_link) { runner.openNews() }
    }
}

@Composable
fun NewsArticleSheet(article: Article, runner: Runner) {
    val shell = LocalShell.current
    val options = LocalApp.current.news.options.collectAsState().value ?: return
    val blocked = stringResource(R.string.news_blocked, article.source)
    Scrolling {
        Head(article.title, listOfNotNull(article.theme, article.source).joinToString(", "))
        if (options.tags && NewsOptions.MORE in options) ActionLine(R.drawable.g_thumbs_up, stringResource(R.string.news_more), stringResource(R.string.news_more_why)) { shell.show(Sheet.NewsTags(article, true)) }
        if (options.tags && NewsOptions.LESS in options) ActionLine(R.drawable.g_thumbs_down, stringResource(R.string.news_less), stringResource(R.string.news_less_why)) { shell.show(Sheet.NewsTags(article, false)) }
        if (NewsOptions.HIDE in options) ActionLine(R.drawable.g_ban, stringResource(R.string.news_block, article.source), stringResource(R.string.news_block_why)) {
            shell.sheets.clear()
            runner.askNews(NewsOptions.HIDE, article.source, done = blocked)
        }
    }
}

@Composable
fun NewsTagsSheet(article: Article, more: Boolean, runner: Runner) {
    val app = LocalApp.current
    val shell = LocalShell.current
    val answer by produceState<NewsAnswer?>(null, article) { value = app.news.ask(NewsOptions.TAGS, article.link) }
    var picked by remember { mutableStateOf(emptyList<String>()) }
    val n = picked.size
    val done = pluralStringResource(if (more) R.plurals.news_more_done else R.plurals.news_less_done, n, n)
    Scrolling {
        Head(stringResource(if (more) R.string.news_more else R.string.news_less), stringResource(if (more) R.string.news_more_pick else R.string.news_less_pick))
        val tags = answer?.tags
        if (tags != null && tags.isEmpty()) Text(answer?.message ?: stringResource(R.string.news_no_tag), style = Type.small, color = LocalLook.current.dim)
        Flow { tags.orEmpty().forEach { tag -> Chip(tag, tag in picked, Role.Checkbox) { picked = if (tag in picked) picked - tag else picked + tag } } }
        Row(Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton(stringResource(R.string.back)) { shell.closeSheet() }
            val label = if (n == 0) stringResource(R.string.news_pick_one) else pluralStringResource(if (more) R.plurals.news_more_do else R.plurals.news_less_do, n, n)
            PillButton(label, main = n > 0) {
                if (n > 0) {
                    shell.sheets.clear()
                    runner.askNews(if (more) NewsOptions.MORE else NewsOptions.LESS, article.link, Bundle().apply { putStringArray("tags", picked.toTypedArray()) }, done)
                }
            }
        }
    }
}
