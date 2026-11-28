package com.wangzan101.mika.ui.components

import android.graphics.Paint as AndroidPaint
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.R
import com.wangzan101.mika.ui.ChatCopy
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import java.time.LocalTime
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val GeminiBlue = Color(0xFF4285F4)
private val GeminiCyan = Color(0xFF24C1E0)
private val GeminiViolet = Color(0xFF9B72CB)
private val GeminiRose = Color(0xFFD96570)
private val GeminiPalette = listOf(GeminiBlue, GeminiCyan, GeminiViolet, GeminiRose)

/**
 * Gemini 极光流光背景：API 33+ 且开启正常动效时使用 AGSL [RuntimeShader] GPU 渲染；
 * 低版本或系统开启「减弱动态效果」时自动回退为静态/轻柔渐变。
 */
@Composable
internal fun GeminiAuroraBackground(
    modifier: Modifier = Modifier,
    isDark: Boolean,
    reduceMotion: Boolean,
    intensity: Float = 1f,
    verticalBias: Float = 0.42f,
) {
    val phase = if (reduceMotion) 0.45f else {
        rememberInfiniteTransition(label = "gemini-aurora").animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Restart),
            label = "aurora-phase",
        ).value
    }
    val smoothIntensity by animateFloatAsState(
        targetValue = intensity.coerceIn(0.4f, 1.8f),
        animationSpec = if (reduceMotion) snap() else tween(450),
        label = "aurora-intensity",
    )
    val shader = if (!reduceMotion && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        rememberAuroraShader()
    } else null
    val paint = remember { AndroidPaint() }

    Box(
        modifier.drawBehind {
            val w = size.width.coerceAtLeast(1f)
            val h = size.height.coerceAtLeast(1f)
            if (shader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val drawn = runCatching {
                    shader.setFloatUniform("resolution", w, h)
                    shader.setFloatUniform("phase", phase)
                    shader.setFloatUniform("intensity", smoothIntensity)
                    shader.setFloatUniform("verticalBias", verticalBias)
                    shader.setFloatUniform("darkMode", if (isDark) 1f else 0f)
                    paint.shader = shader
                    drawIntoCanvas { canvas -> canvas.nativeCanvas.drawRect(0f, 0f, w, h, paint) }
                }.isSuccess
                if (drawn) return@drawBehind
            }
            drawFallbackAurora(w, h, phase, smoothIntensity, verticalBias, isDark)
        },
    )
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawFallbackAurora(
    w: Float,
    h: Float,
    phase: Float,
    intensity: Float,
    verticalBias: Float,
    isDark: Boolean,
) {
    val baseAlpha = (if (isDark) 0.24f else 0.13f) * intensity
    val dx = sin(phase) * 0.14f
    val dy = cos(phase) * 0.04f
    drawRect(
        Brush.radialGradient(
            listOf(GeminiBlue.copy(alpha = baseAlpha), Color.Transparent),
            center = Offset(w * (0.28f + dx), h * (verticalBias - 0.03f + dy)),
            radius = w * 0.72f,
        ),
    )
    drawRect(
        Brush.radialGradient(
            listOf(GeminiViolet.copy(alpha = baseAlpha * 0.88f), Color.Transparent),
            center = Offset(w * (0.74f - dx), h * (verticalBias + 0.02f - dy)),
            radius = w * 0.66f,
        ),
    )
    drawRect(
        Brush.radialGradient(
            listOf(GeminiCyan.copy(alpha = baseAlpha * 0.68f), Color.Transparent),
            center = Offset(w * (0.50f + dx * 0.7f), h * (verticalBias + 0.04f)),
            radius = w * 0.54f,
        ),
    )
    val y0 = h * verticalBias
    val amp = h * 0.018f * intensity
    val ribbon = Path().apply {
        moveTo(-w * 0.08f, y0 + sin(phase) * amp)
        cubicTo(
            w * 0.26f, y0 - cos(phase) * amp * 1.4f,
            w * 0.66f, y0 + sin(phase + 1.2f) * amp * 1.4f,
            w * 1.08f, y0 - sin(phase) * amp,
        )
    }
    val strokeGrad = Brush.horizontalGradient(
        0.0f to Color.Transparent,
        0.25f to GeminiCyan.copy(alpha = (if (isDark) 0.55f else 0.35f) * intensity),
        0.55f to GeminiBlue.copy(alpha = (if (isDark) 0.72f else 0.45f) * intensity),
        0.82f to GeminiViolet.copy(alpha = (if (isDark) 0.60f else 0.38f) * intensity),
        1.0f to Color.Transparent,
    )
    drawPath(ribbon, strokeGrad, style = Stroke(width = 2.dp.toPx()))
}

/** Gemini 标志性四芒星呼吸图标（system 减弱动效时保持静止）。 */
@Composable
internal fun GeminiSparkleIcon(
    modifier: Modifier = Modifier,
    reduceMotion: Boolean = MikaTheme.reduceMotion,
) {
    val scale = if (reduceMotion) 1f else {
        rememberInfiniteTransition(label = "gemini-sparkle").animateFloat(
            initialValue = 0.94f,
            targetValue = 1.08f,
            animationSpec = infiniteRepeatable(tween(2400), RepeatMode.Reverse),
            label = "sparkle-scale",
        ).value
    }
    val tilt = if (reduceMotion) 0f else {
        rememberInfiniteTransition(label = "gemini-sparkle-rot").animateFloat(
            initialValue = -4f,
            targetValue = 6f,
            animationSpec = infiniteRepeatable(tween(3200), RepeatMode.Reverse),
            label = "sparkle-tilt",
        ).value
    }
    Box(
        modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
            rotationZ = tilt
        }.drawBehind {
            val w = size.width
            val h = size.height
            val cx = w * 0.5f
            val cy = h * 0.5f
            val waist = w * 0.17f
            val path = Path().apply {
                moveTo(cx, 0f)
                quadraticTo(cx + waist, cy - waist, w, cy)
                quadraticTo(cx + waist, cy + waist, cx, h)
                quadraticTo(cx - waist, cy + waist, 0f, cy)
                quadraticTo(cx - waist, cy - waist, cx, 0f)
                close()
            }
            drawPath(
                path,
                Brush.linearGradient(
                    listOf(GeminiCyan, GeminiBlue, GeminiViolet),
                    start = Offset.Zero,
                    end = Offset(w, h),
                ),
            )
        },
    )
}

/**
 * 方案 B 优化版空对话问候页：左对齐问候语 + 中部极光留白 + 紧贴输入栏上方的单行横滑轻胶囊。
 */
@Composable
internal fun GeminiGreetingContent(
    chat: Boolean,
    prompts: List<String>,
    onPrompt: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MikaTheme.colors
    val reduceMotion = MikaTheme.reduceMotion
    val hour = remember { LocalTime.now().hour }
    val titleBrush = remember(c) {
        if (c.isDark) Brush.linearGradient(listOf(Color(0xFFF5F7FC), Color(0xFFDCE7FF), Color(0xFFC2B0FA)))
        else Brush.linearGradient(listOf(c.ink, Color(0xFF2857C5), Color(0xFF6B4AB8)))
    }
    val pillBg = if (c.isDark) Color.White.copy(alpha = 0.06f) else c.surface.copy(alpha = 0.88f)
    val pillBorder = if (c.isDark) Color.White.copy(alpha = 0.11f) else c.hair

    Column(
        modifier.fillMaxSize().padding(top = 28.dp, bottom = 6.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
            GeminiSparkleIcon(Modifier.size(22.dp), reduceMotion = reduceMotion)
            Spacer(Modifier.height(10.dp))
            Text(
                ChatCopy.greeting(hour),
                style = MikaType.LargeTitle.copy(brush = titleBrush),
            )
            Text(
                stringResource(if (chat) R.string.mode_chat_description else R.string.mode_work_description),
                color = c.ink2,
                style = MikaType.Body,
                modifier = Modifier.padding(top = 6.dp),
            )
        }

        Spacer(Modifier.weight(1f).heightIn(min = 32.dp))

        if (prompts.isNotEmpty()) {
            val icons = listOf(MikaIcons.Search, MikaIcons.Message, MikaIcons.Spark, MikaIcons.Apps)
            LazyRow(
                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                contentPadding = PaddingValues(horizontal = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(prompts) { index, prompt ->
                    val accent = GeminiPalette[index % GeminiPalette.size]
                    val icon = icons[index % icons.size]
                    Row(
                        Modifier.height(34.dp)
                            .clip(MikaShapes.Pill)
                            .background(pillBg)
                            .border(0.75.dp, pillBorder, MikaShapes.Pill)
                            .clickable(role = Role.Button) { onPrompt(prompt) }
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(icon, null, Modifier.size(14.dp), tint = accent)
                        Text(
                            prompt,
                            color = c.ink2,
                            style = MikaType.Caption,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 底部输入栏 Gemini 旋转流光描边：待机时柔和呼吸，聚焦或语音输入时提亮加速；[reduceMotion] 时保持静态细边框。
 */
@Composable
internal fun Modifier.geminiComposerGlow(
    focused: Boolean,
    voiceActive: Boolean,
    reduceMotion: Boolean,
    isDark: Boolean,
    shape: Shape = MikaShapes.Composer,
): Modifier {
    val active = focused || voiceActive
    val alpha by animateFloatAsState(
        targetValue = when {
            voiceActive -> if (isDark) 0.90f else 0.72f
            focused -> if (isDark) 0.78f else 0.58f
            else -> if (isDark) 0.28f else 0.16f
        },
        animationSpec = if (reduceMotion) snap() else tween(280),
        label = "composer-glow-alpha",
    )
    val angle = if (reduceMotion) 0.5f else {
        rememberInfiniteTransition(label = "composer-glow-rot").animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(if (active) 3800 else 9500, easing = LinearEasing), RepeatMode.Restart),
            label = "composer-glow-angle",
        ).value
    }
    val strokeDp = if (active) 1.35.dp else 0.9.dp
    return drawWithContent {
        drawContent()
        val w = size.width.coerceAtLeast(1f)
        val h = size.height.coerceAtLeast(1f)
        val cx = w * (0.5f + 0.36f * cos(angle))
        val cy = h * (0.5f + 0.45f * sin(angle))
        val brush = Brush.linearGradient(
            colors = listOf(
                GeminiCyan.copy(alpha = alpha),
                GeminiBlue.copy(alpha = alpha),
                GeminiViolet.copy(alpha = alpha),
                GeminiRose.copy(alpha = alpha * 0.85f),
                GeminiCyan.copy(alpha = alpha),
            ),
            start = Offset(cx - w * 0.45f, cy - h),
            end = Offset(cx + w * 0.45f, cy + h),
        )
        drawOutline(
            outline = shape.createOutline(size, layoutDirection, this),
            brush = brush,
            style = Stroke(width = strokeDp.toPx()),
        )
    }
}

@RequiresApi(33)
@Composable
private fun rememberAuroraShader(): RuntimeShader? = remember {
    runCatching { RuntimeShader(AURORA_AGSL) }.getOrNull()
}

private const val AURORA_AGSL = """
    uniform float2 resolution;
    uniform float phase;
    uniform float intensity;
    uniform float verticalBias;
    uniform float darkMode;

    float gaussianBlob(float2 uv, float2 center, float2 scale) {
        float2 d = (uv - center) / scale;
        return exp(-dot(d, d));
    }

    half4 main(float2 fragCoord) {
        float2 uv = fragCoord / max(resolution, float2(1.0));
        float dx = sin(phase) * 0.14;
        float dy = cos(phase * 0.8) * 0.035;

        float b1 = gaussianBlob(uv, float2(0.28 + dx, verticalBias - 0.03 + dy), float2(0.46, 0.20));
        float b2 = gaussianBlob(uv, float2(0.74 - dx, verticalBias + 0.02 - dy), float2(0.44, 0.20));
        float b3 = gaussianBlob(uv, float2(0.50 + dx * 0.7, verticalBias + 0.04), float2(0.36, 0.16));
        float b4 = gaussianBlob(uv, float2(0.62 - dx * 0.5, verticalBias + 0.05), float2(0.28, 0.14));

        float wave1 = verticalBias + sin(uv.x * 4.4 + phase) * 0.018 + cos(uv.x * 2.5 - phase * 0.8) * 0.011;
        float wave2 = verticalBias + 0.012 + sin(uv.x * 3.8 + phase + 1.1) * 0.016;
        float r1 = exp(-pow((uv.y - wave1) / 0.0085, 2.0));
        float r2 = exp(-pow((uv.y - wave2) / 0.024, 2.0));

        float edgeFade = smoothstep(0.0, 0.18, uv.x) * smoothstep(1.0, 0.82, uv.x);
        float ribbon = (r1 * 0.52 + r2 * 0.24) * edgeFade;

        float3 cBlue = float3(0.259, 0.522, 0.957);
        float3 cViolet = float3(0.608, 0.447, 0.796);
        float3 cCyan = float3(0.141, 0.757, 0.878);
        float3 cRose = float3(0.851, 0.396, 0.439);

        float3 ribbonColor = mix(cCyan, cBlue, smoothstep(0.18, 0.52, uv.x));
        ribbonColor = mix(ribbonColor, cViolet, smoothstep(0.52, 0.84, uv.x));

        float modeScale = mix(0.52, 1.0, darkMode) * intensity;
        float3 rgb = (cBlue * b1 * 0.26 + cViolet * b2 * 0.23 + cCyan * b3 * 0.17 + cRose * b4 * 0.11 + ribbonColor * ribbon) * modeScale;
        float a = clamp((b1 * 0.26 + b2 * 0.22 + b3 * 0.16 + b4 * 0.10 + ribbon) * modeScale, 0.0, 0.85);
        return half4(half3(rgb), half(a));
    }
"""
