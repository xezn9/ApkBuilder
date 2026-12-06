package com.apkbuilder.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.shadow.InnerShadow

// ------------------------------------------------------------------ ألوان iOS الداكن
/** الخلفية: أسود تام (OLED) مثل iOS الداكن. */
internal val IosBlack = Color(0xFF000000)
/** سطح البطاقات المجمّعة (grouped) — systemGray6 الداكن. */
internal val IosCard = Color(0xFF1C1C1E)
/** سطح العناصر داخل البطاقات والأزرار — systemGray5 الداكن. */
internal val IosRow = Color(0xFF2C2C2E)
/** رمادي النصوص الثانوية والأيقونات الخافتة. */
internal val IosGray = Color(0xFF8E8E93)
/** الخط الفاصل بين صفوف القائمة. */
internal val IosSeparator = Color(0xFF38383A)
/** أخضر المفتاح (Switch) في iOS. */
internal val IosGreen = Color(0xFF34C759)

/** مفتاح تبديل بشكل iOS: ثمرة بيضاء، مسار أخضر عند التفعيل ورمادي داكن عند الإيقاف. */
@Composable
fun IosSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val backdrop = LocalDialogBackdrop.current
    if (backdrop != null) {
        com.kyant.backdrop.catalog.components.LiquidToggle(
            selected = { checked },
            onSelect = onCheckedChange,
            backdrop = backdrop,
            modifier = modifier,
            dark = true
        )
        return
    }
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        colors = SwitchDefaults.colors(
            checkedThumbColor = Color.White,
            checkedTrackColor = IosGreen,
            checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = Color.White,
            uncheckedTrackColor = Color(0xFF39393D),
            uncheckedBorderColor = Color.Transparent
        )
    )
}

/**
 * تأثير Liquid Glass الأصلي من مكتبة backdrop (io.github.kyant0:backdrop).
 * كل عنصر زجاجي في التطبيق يمر من هنا.
 */
fun Modifier.liquidGlass(
    backdrop: Backdrop,
    radius: Dp = 32.dp,
    tint: Color = Color.White.copy(alpha = 0.10f),
    blurRadius: Dp = 8.dp,
    refraction: Boolean = false,
    vibrant: Boolean = true
): Modifier = this.drawBackdrop(
    backdrop = backdrop,
    shape = { RoundedCornerShape(radius) },
    effects = {
        if (vibrant) vibrancy()
        blur(blurRadius.toPx())
        if (refraction) lens(14.dp.toPx(), 28.dp.toPx())
    },
    // ظل داخلي خفيف يعطي سماكة الزجاج
    innerShadow = { InnerShadow(radius = 6.dp, alpha = 0.22f) },
    // لمعة متدرجة: أفتح من الأعلى وأخف من الأسفل
    onDrawSurface = {
        drawRect(
            Brush.verticalGradient(
                listOf(
                    tint.copy(alpha = (tint.alpha * 1.6f).coerceAtMost(1f)),
                    tint.copy(alpha = tint.alpha * 0.6f)
                )
            )
        )
    }
)

/** يدوّر درجة اللون (Hue) للحصول على ألوان متناسقة مع لون التطبيق. */
fun Color.shiftHue(degrees: Float): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(this.toArgb(), hsv)
    hsv[0] = (hsv[0] + degrees + 360f) % 360f
    return Color(android.graphics.Color.HSVToColor(hsv))
}

/**
 * خلفية التطبيق: أسود تام مثل iOS الداكن. تبقى طبقة backdrop موجودة ليرى الشريط السفلي
 * (Liquid Glass) المحتوى من خلفه، لكن بلا بقع ملوّنة ولا أنيميشن.
 */
@Composable
fun GlassScene(
    @Suppress("UNUSED_PARAMETER") accent: Color,
    content: @Composable BoxScope.(backdrop: LayerBackdrop) -> Unit
) {
    val backdrop = rememberLayerBackdrop()
    Box(Modifier.fillMaxSize().background(IosBlack)) {
        Canvas(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
            drawRect(IosBlack)
        }
        content(backdrop)
    }
}

/** بطاقة مجمّعة بشكل iOS: سطح #1C1C1E بزوايا كبيرة (tint ملوّن اختياري للحالات مثل نجاح/فشل). */
@Composable
fun GlassCard(
    @Suppress("UNUSED_PARAMETER") backdrop: Backdrop,
    modifier: Modifier = Modifier,
    radius: Dp = 30.dp,
    tint: Color = Color.White.copy(alpha = 0.08f),
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(radius)
    // الـ tint الافتراضي (أبيض شفاف) لا يُطبَّق؛ فقط الألوان الدلالية (أخضر/أحمر/لون التطبيق)
    val colored = !(tint.red > 0.9f && tint.green > 0.9f && tint.blue > 0.9f)
    Column(
        modifier = modifier
            .clip(shape)
            .background(IosCard)
            .then(if (colored) Modifier.background(tint) else Modifier)
            .padding(20.dp),
        content = content
    )
}

/** زر بشكل iOS: كبسولة رمادية داكنة #2C2C2E، وعند تمرير accent تُلوَّن بشفافية (مثل أزرار الصورة). */
@Composable
fun GlassButton(
    @Suppress("UNUSED_PARAMETER") backdrop: Backdrop,
    text: String,
    icon: ImageVector? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Color? = null,
    enabled: Boolean = true,
    radius: Dp = 26.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 16.dp)
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, label = "press")
    val shape = RoundedCornerShape(radius)

    Box(
        modifier = modifier
            .scale(scale)
            .clip(shape)
            .background(IosRow)
            .then(if (accent != null) Modifier.background(accent.copy(alpha = if (enabled) 0.30f else 0.10f)) else Modifier)
            .clickable(interactionSource = source, indication = null, enabled = enabled, onClick = onClick)
            .padding(contentPadding),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (icon != null) Icon(icon, null, tint = Color.White.copy(alpha = if (enabled) 1f else 0.4f), modifier = Modifier.size(22.dp))
            Text(
                text,
                color = Color.White.copy(alpha = if (enabled) 1f else 0.4f),
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun GlassChip(@Suppress("UNUSED_PARAMETER") backdrop: Backdrop, text: String, tint: Color = Color.White.copy(alpha = 0.12f)) {
    Box(
        Modifier
            .background(tint, RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(text, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

/** بطاقة iOS بسيطة بدون أي معالجة backdrop — للعناصر الكثيرة أو المتحركة حتى لا يحدث لاق. */
@Composable
fun PlainCard(
    modifier: Modifier = Modifier,
    radius: Dp = 24.dp,
    tint: Color = Color.Transparent,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(radius)
    Column(
        modifier = modifier
            .clip(shape)
            .background(IosCard)
            .background(tint)
            .padding(16.dp),
        content = content
    )
}
