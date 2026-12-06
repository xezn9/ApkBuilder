package com.apkbuilder.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import com.liquid.morph.drawMorphRim
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquid.morph.MorphMenuOverlay
import com.liquid.morph.MorphMenuState
import kotlinx.coroutines.launch

/**
 * زر يفتح قائمة بأنيميشن LiquidMenuMorph نفسه: الزر نفسه يبقى في مكانه داخل الشاشة،
 * وعند الضغط تُرسم الطبقة (الأنيميشن) فوق الشاشة كلها عبر GlassDialogHost.
 */
@Composable
internal fun MorphAnchor(
    modifier: Modifier,
    enabled: Boolean,
    anchorCorner: Dp,
    cardWidth: Dp?,
    cardHeight: Dp,
    anchorContent: @Composable () -> Unit,
    content: @Composable (run: (() -> Unit) -> Unit) -> Unit,
) {
    val host = LocalGlassDialogHost.current
    val state = remember { MorphMenuState() }
    val scope = rememberCoroutineScope()
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val noRipple = remember { MutableInteractionSource() }
    val density = LocalDensity.current
    val screenWidthPx = with(density) { LocalConfiguration.current.screenWidthDp.dp.toPx() }
    val cornerPx = with(density) { anchorCorner.toPx() }

    Box(
        modifier
            .onGloballyPositioned { coords = it }
            // hide the real button only once the overlay is really on screen (no blink on press),
            // and show it again in the very frame the overlay leaves (no pop at the end)
            .graphicsLayer {
                alpha = if (state.isClosed || !state.overlayDrawn) (if (enabled) 1f else 0.5f) else 0f
            }
            // same glass rim the animation's pill has at rest -> no rim pop when the animation starts / ends
            .drawWithContent {
                drawContent()
                drawMorphRim(cornerPx, screenWidthPx)
            }
            .clip(RoundedCornerShape(anchorCorner))
            .background(IosRow)
            .clickable(interactionSource = noRipple, indication = null, enabled = enabled && state.isClosed) {
                coords?.let { c -> scope.launch { state.open(c.boundsInRoot()) } }
            }
    ) { anchorContent() }

    val overlay: @Composable () -> Unit = {
        MorphMenuOverlay(
            state = state,
            onClose = { scope.launch { state.close() } },
            cardWidth = cardWidth,
            cardHeight = cardHeight,
            anchorCorner = anchorCorner,
            cardCorner = 28.dp,
            bottomReserve = 120.dp,
            baseGray = 44f, // = IosRow
            anchorContent = anchorContent,
            content = content
        )
    }
    val latest = rememberUpdatedState(overlay)
    val entry = remember { DialogEntry(latest) }
    val active = !state.isClosed
    DisposableEffect(active) {
        if (active && host != null) host.entries.add(entry)
        onDispose { host?.entries?.remove(entry) }
    }
}

/**
 * Latin text (repo names) inside an RTL app: fix its direction to LTR so characters like "-" / "_" stay where
 * they are typed, and keep it flush to the right edge like the Arabic rows.
 */
private fun latinStyle(text: String): androidx.compose.ui.text.TextStyle =
    if (text.none { it.code in 0x0590..0x08FF })
        androidx.compose.ui.text.TextStyle(textDirection = TextDirection.Ltr, textAlign = TextAlign.Right)
    else androidx.compose.ui.text.TextStyle()

@Composable
private fun MorphItemRow(
    label: String, icon: ImageVector?, enabled: Boolean = true, tint: Color = Color.White,
    iconTint: Color = tint, onClick: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
            if (icon != null) Icon(icon, null, tint = iconTint.copy(alpha = if (enabled) 1f else 0.4f), modifier = Modifier.size(22.dp))
        }
        Text(
            label, color = tint.copy(alpha = if (enabled) 1f else 0.4f), fontSize = 15.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = latinStyle(label), modifier = Modifier.weight(1f)
        )
    }
}

// ============================================================ زر ⋯ مع قائمة

internal class MorphAction(
    val label: String,
    val icon: ImageVector,
    val enabled: Boolean = true,
    val tint: Color = Color.White,
    val onClick: () -> Unit
)

@Composable
internal fun MorphDotsMenu(actions: List<MorphAction>, modifier: Modifier = Modifier) {
    MorphAnchor(
        modifier = modifier,
        enabled = true,
        anchorCorner = 18.dp,
        cardWidth = 280.dp,
        cardHeight = 52.dp * actions.size + 8.dp,
        anchorContent = {
            Row(
                Modifier.size(64.dp, 36.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(3) { Box(Modifier.size(6.dp).clip(CircleShape).background(Color.White)) }
            }
        }
    ) { run ->
        Column(Modifier.fillMaxSize().padding(vertical = 4.dp)) {
            actions.forEach { a ->
                MorphItemRow(a.label, a.icon, a.enabled, a.tint) { run { a.onClick() } }
            }
        }
    }
}

// ============================================================ صف اختيار مع قائمة

@Composable
internal fun <T> MorphSelectRow(
    label: String, value: String, enabled: Boolean,
    items: List<T>, selected: String?, itemLabel: (T) -> String, onPick: (T) -> Unit
) {
    MorphAnchor(
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled,
        anchorCorner = 16.dp,
        cardWidth = null,
        cardHeight = (52.dp * items.size.coerceAtLeast(1) + 8.dp).coerceAtMost(300.dp),
        anchorContent = {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(label, color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
                Text(
                    value, color = Color.White, fontSize = 14.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, style = latinStyle(value),
                    modifier = Modifier.weight(1f).padding(start = 12.dp)
                )
            }
        }
    ) { run ->
        if (items.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("لا توجد مستودعات", color = IosGray, fontSize = 14.sp)
            }
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(vertical = 4.dp)) {
                items(items) { item ->
                    val l = itemLabel(item)
                    MorphItemRow(l, if (l == selected) Icons.Filled.Check else null, iconTint = Ok) { run { onPick(item) } }
                }
            }
        }
    }
}
