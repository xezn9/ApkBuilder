package com.apkbuilder.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.withFrameNanos
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.catalog.components.LiquidDialog
import kotlinx.coroutines.delay

/**
 * LiquidDialog يجب أن يُرسم خارج الصندوق الذي يسجّل الشاشة (layerBackdrop)،
 * لذلك الحوارات تُسجَّل هنا وتُرسم في GlassDialogLayer فوق الشاشة كلها.
 */
internal val LocalDialogBackdrop = staticCompositionLocalOf<Backdrop?> { null }
internal val LocalGlassDialogHost = staticCompositionLocalOf<GlassDialogHost?> { null }

internal class DialogEntry(val body: State<@Composable () -> Unit>)

internal class GlassDialogHost {
    val entries = mutableStateListOf<DialogEntry>()
}

@Composable
internal fun GlassDialogLayer(host: GlassDialogHost) {
    host.entries.toList().forEach { e -> key(e) { e.body.value.invoke() } }
}

/** غلاف حول LiquidDialog (كما هو) يضيف أنيميشن الدخول/الخروج ومحتوى مخصصاً. */
@Composable
internal fun GlassDialog(
    visible: Boolean,
    onDismiss: () -> Unit,
    title: String,
    message: String = "",
    confirmText: String = "",
    dismissText: String = "إلغاء",
    confirmTint: Color = LocalAccent.current,
    confirmEnabled: Boolean = true,
    onConfirm: () -> Unit = {},
    content: (@Composable ColumnScope.() -> Unit)? = null
) {
    val host = LocalGlassDialogHost.current
    val backdrop = LocalDialogBackdrop.current
    if (host == null || backdrop == null) return

    var mounted by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(visible) {
        if (visible) {
            mounted = true
            withFrameNanos { }
            shown = true
        } else {
            shown = false
            delay(400)
            mounted = false
        }
    }

    val wrapped: (@Composable ColumnScope.() -> Unit)? = content?.let { c ->
        val w: @Composable ColumnScope.() -> Unit = {
            CompositionLocalProvider(LocalContentColor provides Color.White) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    c.invoke(this)
                }
            }
        }
        w
    }
    val body: @Composable () -> Unit = {
        LiquidDialog(
            visible = shown,
            onDismiss = onDismiss,
            backdrop = backdrop,
            dark = true,
            title = title,
            message = message,
            confirmText = confirmText,
            dismissText = dismissText,
            onConfirm = onConfirm,
            confirmTint = confirmTint,
            modifier = Modifier.imePadding(),
            confirmEnabled = confirmEnabled,
            content = wrapped
        )
    }
    val latest = rememberUpdatedState(body)
    val entry = remember { DialogEntry(latest) }
    DisposableEffect(mounted) {
        if (mounted) host.entries.add(entry)
        onDispose { host.entries.remove(entry) }
    }
}
