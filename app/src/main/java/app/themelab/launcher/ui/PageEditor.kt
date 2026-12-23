package app.themelab.launcher.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.themelab.launcher.data.HomeStore
import app.themelab.launcher.logic.HomeItem
import app.themelab.launcher.logic.ItemKind
import app.themelab.launcher.logic.Pages

/** All pages side by side: open one, move it, remove an empty one, add a new one. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PageEditor(store: HomeStore, env: ItemEnv, onOpenPage: (Int) -> Unit, onClose: () -> Unit) {
    val t = LocalLab.current
    val state = store.state
    val count = state.pageCount
    LabPage("Pages", onDone = onClose) {
        Note(
            if (state.config.autoRemovePages) "Empty pages are removed by themselves. Turn that off below to keep them."
            else "Pages stay as they are, also empty ones. The bin takes an empty page away.",
        )
        FlowRow(
            Modifier.fillMaxWidth().padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            repeat(count) { page ->
                val empty = Pages.isEmpty(state, page)
                Column(Modifier.width(108.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box {
                        PageThumbnail(state.items.filter { it.page == page }, env, Modifier.testTag("page:$page").clickable { onOpenPage(page) })
                        // The star marks the page the Home button goes to.
                        val main = page == state.mainPage.coerceIn(0, count - 1)
                        Box(Modifier.align(Alignment.TopEnd).padding(4.dp)) {
                            SmallButton(
                                if (main) UiIcons.Star else UiIcons.StarOutline,
                                if (main) "Page ${page + 1} is the main page" else "Make page ${page + 1} the main page",
                                true,
                            ) { store.update { it.copy(mainPage = page) } }
                        }
                    }
                    LabText(
                        if (empty) "Page ${page + 1}, empty" else "Page ${page + 1}",
                        Modifier.padding(vertical = 5.dp), size = 12, color = t.textDim, lines = 1, align = TextAlign.Center,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        SmallButton(UiIcons.Back, "Move page ${page + 1} left", page > 0) { store.update { Pages.move(it, page, page - 1) } }
                        SmallButton(UiIcons.Delete, "Remove page ${page + 1}", empty && count > 1) {
                            store.update { Pages.remove(it, page) ?: it }
                        }
                        SmallButton(UiIcons.Forward, "Move page ${page + 1} right", page < count - 1) { store.update { Pages.move(it, page, page + 1) } }
                    }
                }
            }
            Box(
                Modifier.size(108.dp, 188.dp).testTag("addPage").clip(RoundedCornerShape(28.dp)).background(t.card)
                    .border(1.5.dp, t.accent.copy(alpha = 0.5f), RoundedCornerShape(28.dp))
                    .clickable { store.update { Pages.add(it) } },
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(48.dp).clip(CircleShape).background(t.accent), contentAlignment = Alignment.Center) {
                        Icon(UiIcons.Add, null, Modifier.size(24.dp), tint = t.onAccent)
                    }
                    LabText("Add page", Modifier.padding(top = 10.dp), size = 13)
                }
            }
        }
        Group {
            SwitchRow(
                "Remove empty pages automatically", state.config.autoRemovePages,
                "A page disappears as soon as nothing is left on it.",
            ) { v -> store.update { Pages.tidy(it.copy(config = it.config.copy(autoRemovePages = v))) } }
        }
    }
}

@Composable
private fun SmallButton(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    val t = LocalLab.current
    Box(
        Modifier.size(32.dp).alpha(if (enabled) 1f else 0.3f).clip(CircleShape).background(t.cardHigh)
            .clickable(enabled = enabled, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, Modifier.size(16.dp), tint = t.text) }
}

@Composable
private fun PageThumbnail(items: List<HomeItem>, env: ItemEnv, modifier: Modifier) {
    val t = LocalLab.current
    BoxWithConstraints(modifier.size(108.dp, 188.dp).clip(RoundedCornerShape(20.dp)).background(t.card).padding(6.dp)) {
        val cw = maxWidth / env.config.cols
        val ch = maxHeight / env.config.rows
        items.forEach { item ->
            Box(
                Modifier.offset(cw * item.col, ch * item.row).size(cw * item.spanX, ch * item.spanY).padding(1.5.dp),
                contentAlignment = Alignment.Center,
            ) {
                val app = env.apps[item.ref]
                when {
                    item.kind == ItemKind.APP && app != null -> Image(app.icon, null, Modifier.fillMaxSize())
                    item.kind == ItemKind.FOLDER -> Box(Modifier.fillMaxSize().clip(RoundedCornerShape(6.dp)).background(t.folder)) {
                        item.children.take(4).forEachIndexed { i, key ->
                            val child = env.apps[key] ?: return@forEachIndexed
                            val s = cw * item.spanX * 0.34f
                            Image(child.icon, null, Modifier.offset(3.dp + s * (i % 2), 3.dp + s * (i / 2)).size(s * 0.9f))
                        }
                    }
                    else -> Box(Modifier.fillMaxSize().clip(RoundedCornerShape(6.dp)).background(t.cardHigh))
                }
            }
        }
    }
}
