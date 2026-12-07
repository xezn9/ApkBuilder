package com.apkbuilder.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apkbuilder.engine.Phase
import com.apkbuilder.ui.galaxy.GalaxyView
import kotlinx.coroutines.delay

/** مؤشر انتظار أثناء البناء: مجرة نجوم تتحول بين الأشكال + مراحل + مؤقت. */
@Composable
fun BuildLoader(phase: Phase, status: String, startedAt: Long, modifier: Modifier = Modifier, paused: Boolean = false) {
    val t = rememberInfiniteTransition(label = "loader")
    val pulse by t.animateFloat(
        0.8f, 1.05f, infiniteRepeatable(tween(1300, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "p"
    )

    var elapsed by remember { mutableLongStateOf(0L) }
    LaunchedEffect(startedAt) {
        while (true) {
            elapsed = (System.currentTimeMillis() - startedAt) / 1000
            delay(1000)
        }
    }

    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        GalaxyView(Modifier.size(240.dp), paused = paused)

        Text(
            "%02d:%02d".format(elapsed / 60, elapsed % 60),
            color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(vertical = 8.dp)
        )
        Text(
            if (paused) "⏸ $status" else status,
            color = if (paused) Color(0xFFFFB84D) else Color.White.copy(alpha = 0.85f), fontSize = 14.sp
        )

        val index = when (phase) { Phase.UPLOADING -> 0; Phase.QUEUED -> 1; Phase.BUILDING -> 2; else -> 3 }
        Row(
            Modifier.padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf("الرفع", "الانتظار", "البناء", "التنزيل").forEachIndexed { i, label ->
                val state = when { i < index -> 2; i == index -> 1; else -> 0 }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        Modifier
                            .size(10.dp)
                            .alpha(if (state == 1) pulse else if (state == 2) 1f else 0.3f)
                            .background(if (state == 2) Color(0xFF3DDC97) else Color.White, CircleShape)
                    )
                    Text(
                        label, fontSize = 12.sp,
                        color = Color.White.copy(alpha = if (state == 0) 0.45f else 1f),
                        fontWeight = if (state == 1) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }
        }
        Text(
            if (paused) "تقدّمك محفوظ — يكمل التطبيق تلقائياً من نفس النقطة عند عودة الإنترنت"
            else "البناء على GitHub قد يستغرق عدة دقائق — إن انقطع الإنترنت يكمل التطبيق من نفس النقطة",
            color = Color.White.copy(alpha = 0.55f), fontSize = 11.sp
        )
    }
}
