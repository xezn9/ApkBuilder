package com.apkbuilder.ui.galaxy

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * مجرة نجوم تتحول بين الأشكال (بديل أنيميشن الانتظار).
 * [paused] = true يجمّد الحركة (مثلاً عند انقطاع الإنترنت).
 * الرسم كله داخل Canvas فقط، فلا إعادة composition لكل إطار.
 */
@Composable
fun GalaxyView(
    modifier: Modifier = Modifier,
    paused: Boolean = false,
    starCount: Int = 2600,
    /** تكبير/تصغير حجم النجوم نفسها */
    starScale: Float = 0.85f,
) {
    // بناء المحرك (يحسب مطابقة النقاط بين الأشكال) في خيط خلفي حتى لا يتأخر ظهور الشاشة
    var engine by remember { mutableStateOf<GalaxyEngine?>(null) }
    LaunchedEffect(starCount) {
        engine = withContext(Dispatchers.Default) { GalaxyEngine(count = starCount) }
    }

    val paints = remember {
        Array(GalaxyEngine.BUCKETS) {
            Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
        }
    }

    var time by remember { mutableFloatStateOf(0f) }
    val isPaused by rememberUpdatedState(paused)
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.1f)
                last = now
                if (!isPaused) time += dt
            }
        }
    }

    Canvas(modifier) {
        val eng = engine ?: return@Canvas
        val t = time // قراءتها هنا = إعادة رسم فقط
        val w = size.width
        val h = size.height
        val d = density * starScale

        eng.update(t, 0f, 0f, 1f, w, h)
        val en = eng.energy

        // توهج النواة وقت التحول فقط
        if (en > 0.01f) {
            val core = Color(eng.binColors[0])
            val glowR = minOf(w, h) * (0.25f + 0.30f * en)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(core.copy(alpha = 0.34f * en), Color.Transparent),
                    center = Offset(w / 2f, h / 2f),
                    radius = glowR,
                ),
                radius = glowR,
                center = Offset(w / 2f, h / 2f),
            )
        }

        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            for (bk in 0 until GalaxyEngine.BUCKETS) {
                val start = eng.bucketStart[bk]
                val end = eng.bucketStart[bk + 1]
                if (end == start) continue
                val depth = bk / GalaxyEngine.COLOR_BINS
                val colorBin = bk % GalaxyEngine.COLOR_BINS
                val f = depth / (GalaxyEngine.DEPTH_BINS - 1f)
                val alpha = (90 + 165 * f + 50 * en).toInt().coerceAtMost(255)
                val p = paints[bk]
                p.strokeWidth = (1.1f + 2.3f * f) * (1f + 0.35f * en) * d
                p.color = (alpha shl 24) or (eng.binColors[colorBin] and 0xFFFFFF)
                nc.drawPoints(eng.sorted, start * 2, (end - start) * 2, p)
            }
        }
    }
}
