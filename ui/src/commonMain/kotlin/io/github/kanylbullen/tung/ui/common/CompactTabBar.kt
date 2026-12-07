package io.github.kanylbullen.tung.ui.common

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.kanylbullen.tung.ui.theme.Tung

/** The compact bar's height over the home indicator: an iOS tab bar is 49 points. */
private val COMPACT_TAB_BAR_HEIGHT = 52.dp

/**
 * A low bottom bar for iOS ([compactTabBar]): the tabs in a row of
 * [COMPACT_TAB_BAR_HEIGHT] just above the home indicator, the plate running
 * on under it to the screen's edge, as the platform's own tab bars do.
 */
@Composable
internal fun CompactTabBar(content: @Composable RowScope.() -> Unit) {
    Surface(color = Tung.colors.raised) {
        Row(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .height(COMPACT_TAB_BAR_HEIGHT),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

/** One tab of [CompactTabBar]: icon over label, the selected one in the text colour and the rest muted. */
@Composable
internal fun RowScope.CompactTab(selected: Boolean, onClick: () -> Unit, icon: Painter, label: String) {
    val color = if (selected) Tung.colors.text else Tung.colors.muted
    Column(
        Modifier
            .weight(1f)
            .fillMaxHeight()
            .selectable(
                selected = selected,
                onClick = onClick,
                role = Role.Tab,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            color = color,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
