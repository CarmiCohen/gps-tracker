package com.jd.core.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.materialIcon
import androidx.compose.material.icons.materialPath
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The pages of the menu bar, and the main screen it sits on: the Monitor's map, the Sensor's console. */
enum class MenuPage { MAIN, SETUP, EVENTS, INFO, GRAPHS }

/**
 * The menu's icons on the header line of the Events, Info and Graphs pages: a tap goes straight to that page, MAIN back
 * to the main screen, SETUP to the main screen with its Setup dialog. [isMap] picks the map icon (Monitor) or the home
 * icon (Sensor, which has no map); [setupTint] is each app's own Setup colour.
 */
class PageLinks(val isMap: Boolean, val setupTint: Color, val onPage: (MenuPage) -> Unit)

/** The icons of every page but [current], in the menu bar's order after the main screen's. */
@Composable
@Suppress("UnusedReceiverParameter") // RowScope: the icons belong on a header's row.
fun RowScope.PageLinkIcons(links: PageLinks, current: MenuPage) {
    MenuPage.entries.filter { it != current }.forEach { page ->
        val icon: ImageVector = when (page) {
            MenuPage.MAIN -> if (links.isMap) MapIcon else Icons.Default.Home
            MenuPage.SETUP -> Icons.Default.Build
            MenuPage.EVENTS -> Icons.AutoMirrored.Filled.List
            MenuPage.INFO -> Icons.Default.Info
            MenuPage.GRAPHS -> GraphsIcon
        }
        val label: Int = when (page) {
            MenuPage.MAIN -> if (links.isMap) R.string.menu_map else R.string.menu_main
            MenuPage.SETUP -> R.string.menu_setup
            MenuPage.EVENTS -> R.string.menu_events
            MenuPage.INFO -> R.string.menu_info
            MenuPage.GRAPHS -> R.string.menu_graphs
        }
        val tint: Color = when (page) {
            MenuPage.MAIN -> Color.White
            MenuPage.SETUP -> links.setupTint
            MenuPage.EVENTS -> BrandGold
            MenuPage.INFO -> InfoBlue
            MenuPage.GRAPHS -> GraphsBrown
        }
        Box(
            modifier = Modifier
                .size(width = PAGE_LINK_WIDTH, height = MENU_ICON_TAP)
                .clickable(role = Role.Button) { links.onPage(page) }
                .testTag(pageLinkTag(page)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = stringResource(label), tint = tint, modifier = Modifier.size(MENU_ICON_SIZE))
        }
    }
}

/**
 * The Setup dialog's title, as the pages' headers: in the app's own colour, with the other pages' icons after it
 * (ISSUE-DEC24.7-O297). One line: a long title (Hebrew, large font scale) shrinks to fit beside the icons instead of
 * wrapping (ISSUE-DEC24.9-O299).
 */
@Composable
fun SetupDialogTitle(title: String, links: PageLinks) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val style = LocalTextStyle.current.merge(color = LocalAppColor.current, fontWeight = FontWeight.Bold)
        BasicText(
            title,
            style = style,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(minFontSize = SETUP_TITLE_MIN_FONT, maxFontSize = style.fontSize),
            modifier = Modifier.weight(1f).testTag(SETUP_DIALOG_TITLE_TAG)
        )
        PageLinkIcons(links, MenuPage.SETUP)
    }
}

const val SETUP_DIALOG_TITLE_TAG = "setup_dialog_title"

private val SETUP_TITLE_MIN_FONT = 12.sp

/** Narrower than a menu bar icon, so four fit beside a title on the S21FE and in a landscape side column. */
val PAGE_LINK_WIDTH = 36.dp

fun pageLinkTag(page: MenuPage) = "page_link_${page.name}"

/** The Monitor's map page: Material's "map", which the core icon set lacks. */
val MapIcon: ImageVector = materialIcon(name = "Filled.Map") {
    materialPath {
        moveTo(20.5f, 3.0f)
        lineToRelative(-0.16f, 0.03f)
        lineTo(15.0f, 5.1f)
        lineTo(9.0f, 3.0f)
        lineTo(3.36f, 4.9f)
        curveToRelative(-0.21f, 0.07f, -0.36f, 0.25f, -0.36f, 0.48f)
        verticalLineTo(20.5f)
        curveToRelative(0.0f, 0.28f, 0.22f, 0.5f, 0.5f, 0.5f)
        lineToRelative(0.16f, -0.03f)
        lineTo(9.0f, 18.9f)
        lineToRelative(6.0f, 2.1f)
        lineToRelative(5.64f, -1.9f)
        curveToRelative(0.21f, -0.07f, 0.36f, -0.25f, 0.36f, -0.48f)
        verticalLineTo(3.5f)
        curveToRelative(0.0f, -0.28f, -0.22f, -0.5f, -0.5f, -0.5f)
        close()
        moveTo(15.0f, 19.0f)
        lineToRelative(-6.0f, -2.11f)
        verticalLineTo(5.0f)
        lineToRelative(6.0f, 2.11f)
        verticalLineTo(19.0f)
        close()
    }
}
