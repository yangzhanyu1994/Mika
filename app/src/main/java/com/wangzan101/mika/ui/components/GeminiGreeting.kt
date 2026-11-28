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
    visible: Boolean = true,
    intensity: Float = 1f,
    verticalBias: Float = 0.42f,
) {
    val visibility by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else tween(if (visible) 420 else 560),
        label = "aurora-visibility",
    )
    if (visibility <= 0.005f) return

    val smoothBias by animateFloatAsState(
        targetValue = verticalBias,
        animationSpec = if (reduceMotion) snap() else tween(650),
        label = "aurora-bias",
    )
    val phase = if (reduceMotion) 0.45f else {
        rememberInfiniteTransition(label = "gemini-aurora").animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(7200, easing = LinearEasing), RepeatMode.Restart),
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
        modifier.graphicsLayer { alpha = visibility }.drawBehind {
            val w = size.width.coerceAtLeast(1f)
            val h = size.height.coerceAtLeast(1f)
            if (shader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val drawn = runCatching {
                    shader.setFloatUniform("resolution", w, h)
                    shader.setFloatUniform("phase", phase)
                    shader.setFloatUniform("intensity", smoothIntensity)
                    shader.setFloatUniform("verticalBias", smoothBias)
                    shader.setFloatUniform("darkMode", if (isDark) 1f else 0f)
                    paint.shader = shader
                    drawIntoCanvas { canvas -> canvas.nativeCanvas.drawRect(0f, 0f, w, h, paint) }
                }.isSuccess
                if (drawn) return@drawBehind
            }
            drawFallbackAurora(w, h, phase, smoothIntensity, smoothBias, isDark)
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
    val y0 = h * verticalBias
    val minDim = minOf(w, h)
    val scale = intensity.coerceIn(0.65f, 1.5f)
    val strandSpecs = listOf(
        floatArrayOf(0.064f, 1.0f, 0.0f, -0.015f, 0.72f),
        floatArrayOf(0.052f, -1.0f, 1.4f, 0.012f, 0.65f),
        floatArrayOf(0.072f, 1.0f, 2.7f, 0.0f, 0.92f),
        floatArrayOf(0.044f, 2.0f, 4.1f, -0.008f, 0.58f),
    )
    val path = Path()
    val steps = 40
    for ((idx, spec) in strandSpecs.withIndex()) {
        val amp = minDim * spec[0] * scale
        val speed = spec[1]
        val offset = spec[2]
        val yShift = minDim * spec[3]
        val opacity = spec[4] * (if (isDark) 0.90f else 0.78f)
        path.reset()
        for (i in 0..steps) {
            val t = i / steps.toFloat()
            val env = sin(t * PI).toFloat()
            val yWave = sin(t * 2f * PI.toFloat() * 1.15f - phase * speed + offset) * amp * env +
                sin(t * 2f * PI.toFloat() * 2.1f + phase * speed + offset * 0.6f) * (amp * 0.34f) * env
            val px = t * w
            val py = y0 + yShift + yWave
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        val c1 = GeminiPalette[idx % GeminiPalette.size]
        val c2 = GeminiPalette[(idx + 1) % GeminiPalette.size]
        val c3 = GeminiPalette[(idx + 2) % GeminiPalette.size]
        val veilBrush = Brush.horizontalGradient(
            0.0f to Color.Transparent,
            0.14f to c1.copy(alpha = 0.16f * opacity),
            0.52f to c2.copy(alpha = 0.22f * opacity),
            0.86f to c3.copy(alpha = 0.15f * opacity),
            1.0f to Color.Transparent,
        )
        val coreBrush = Brush.horizontalGradient(
            0.0f to Color.Transparent,
            0.10f to c1.copy(alpha = 0.72f * opacity),
            0.50f to c2.copy(alpha = 0.92f * opacity),
            0.90f to c3.copy(alpha = 0.72f * opacity),
            1.0f to Color.Transparent,
        )
        drawPath(path, veilBrush, style = Stroke(width = 5.dp.toPx()))
        drawPath(path, coreBrush, style = Stroke(width = 1.4.dp.toPx()))
    }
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
 * Gemini 思考中流光指示器：呼吸四芒星 + 横向流动扫光文字（[reduceMotion] 时保持静止渐变）。
 */
@Composable
internal fun GeminiThinkingIndicator(
    label: String,
    modifier: Modifier = Modifier,
    reduceMotion: Boolean = MikaTheme.reduceMotion,
) {
    val c = MikaTheme.colors
    val sweep = if (reduceMotion) 0.5f else {
        rememberInfiniteTransition(label = "gemini-thinking-shimmer").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1500, easing = LinearEasing), RepeatMode.Restart),
            label = "thinking-sweep",
        ).value
    }
    val baseColor = if (c.isDark) Color(0xFFB5C3DF) else Color(0xFF42506B)
    val highlightColor = if (c.isDark) Color(0xFFFFFFFF) else GeminiBlue
    val textBrush = if (reduceMotion) {
        Brush.linearGradient(listOf(highlightColor, baseColor))
    } else {
        val center = sweep * 260f - 40f
        Brush.linearGradient(
            colors = listOf(baseColor, highlightColor, GeminiViolet.copy(alpha = 0.9f), baseColor),
            start = Offset(center - 90f, 0f),
            end = Offset(center + 90f, 0f),
        )
    }
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        GeminiSparkleIcon(Modifier.size(18.dp), reduceMotion = reduceMotion)
        Text(
            label,
            style = MikaType.Caption.copy(brush = textBrush),
        )
    }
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
            voiceActive -> if (isDark) 0.94f else 0.92f
            focused -> if (isDark) 0.82f else 0.80f
            else -> if (isDark) 0.36f else 0.36f
        },
        animationSpec = if (reduceMotion) snap() else tween(280),
        label = "composer-glow-alpha",
    )
    val angle = if (reduceMotion) 0.5f else {
        rememberInfiniteTransition(label = "composer-glow-rot").animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(if (active) 3800 else 8600, easing = LinearEasing), RepeatMode.Restart),
            label = "composer-glow-angle",
        ).value
    }
    val strokeDp = if (active) 1.6.dp else 1.15.dp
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
                GeminiRose.copy(alpha = alpha * 0.88f),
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

    float3 palette(float t, float dark) {
        float p = fract(t) * 4.0;
        float3 d0 = float3(0.18, 0.86, 0.98);
        float3 d1 = float3(0.32, 0.58, 1.00);
        float3 d2 = float3(0.68, 0.48, 0.96);
        float3 d3 = float3(0.95, 0.44, 0.66);

        float3 l0 = float3(0.00, 0.64, 0.88);
        float3 l1 = float3(0.14, 0.40, 0.94);
        float3 l2 = float3(0.46, 0.22, 0.88);
        float3 l3 = float3(0.86, 0.20, 0.56);

        float3 c0 = mix(l0, d0, dark);
        float3 c1 = mix(l1, d1, dark);
        float3 c2 = mix(l2, d2, dark);
        float3 c3 = mix(l3, d3, dark);

        float3 col = mix(c0, c1, clamp(p, 0.0, 1.0));
        col = mix(col, c2, clamp(p - 1.0, 0.0, 1.0));
        col = mix(col, c3, clamp(p - 2.0, 0.0, 1.0));
        col = mix(col, c0, clamp(p - 3.0, 0.0, 1.0));
        return col;
    }

    float4 over(float4 top, float4 bottom) {
        return top + bottom * (1.0 - top.a);
    }

    float4 strand(
        float x,
        float y,
        float aspectY,
        float ph,
        float waveScale,
        float dark,
        float yShift,
        float amp1,
        float freq1,
        float speed1,
        float off1,
        float amp2,
        float freq2,
        float speed2,
        float off2,
        float coreW,
        float veilW,
        float veilDir,
        float flowSpeed,
        float colorShift,
        float opacity
    ) {
        float tau = 6.2831853;
        float pi = 3.14159265;
        float sEnv = max(sin(x * pi), 0.0001);
        float env = pow(sEnv, 0.55);
        float dEnv = 0.55 * pow(sEnv, -0.45) * pi * cos(x * pi);
        float edge = smoothstep(0.0, 0.07, x) * smoothstep(1.0, 0.93, x);

        float k1 = freq1 * tau;
        float k2 = freq2 * tau;
        float k3 = (freq1 * 2.0 + 0.5) * tau;

        float theta1 = x * k1 - ph * speed1 + off1;
        float theta2 = x * k2 + ph * speed2 + off2;
        float theta3 = x * k3 - ph * (speed1 + speed2) + off1 * 0.7;

        float a1 = amp1 * waveScale;
        float a2 = amp2 * waveScale;
        float a3 = amp2 * 0.38 * waveScale;

        float raw = a1 * sin(theta1) + a2 * sin(theta2) + a3 * cos(theta3);
        float dRaw = a1 * k1 * cos(theta1) + a2 * k2 * cos(theta2) - a3 * k3 * sin(theta3);

        float waveY = yShift + raw * env;
        float slope = (dRaw * env + raw * dEnv) * aspectY;
        float d = (y - waveY) / sqrt(1.0 + slope * slope);
        float ad = abs(d);

        float core = clamp(
            smoothstep(coreW * 1.65, 0.0, ad) * 0.68 + exp(-ad / max(coreW * 0.72, 0.0005)) * 0.55,
            0.0,
            1.0
        );
        float rim = exp(-ad / max(coreW * 3.2, 0.001)) * 0.34;

        float side = d * veilDir;
        float veil = exp(-max(side, 0.0) / max(veilW, 0.004)) * smoothstep(-coreW * 1.1, coreW * 1.8, side);

        float flow = 0.66 + 0.34 * sin(x * tau * 1.5 - ph * flowSpeed + off1);
        float glint = pow(max(0.0001, sin(x * tau - ph * (flowSpeed + 1.0) + off2)), 6.0);

        float3 col = palette(x * 0.9 - ph / tau + colorShift, dark);
        float3 darkCore = mix(col, float3(0.95, 0.99, 1.0), core * (0.48 + glint * 0.42));
        float3 lightCore = mix(col, float3(0.92, 0.97, 1.0), core * glint * 0.28);
        float3 finalColor = mix(lightCore, darkCore, dark);

        float a = clamp((core * 0.92 + rim * 0.40 + veil * 0.24) * edge * flow * opacity * (1.0 + glint * 0.25), 0.0, 0.96);
        return float4(finalColor * a, a);
    }

    half4 main(float2 fragCoord) {
        float w = max(resolution.x, 1.0);
        float h = max(resolution.y, 1.0);
        float minDim = min(w, h);
        float x = fragCoord.x / w;
        float y = (fragCoord.y - h * verticalBias) / minDim;
        float aspectY = minDim / w;

        float waveScale = clamp(0.85 + (intensity - 1.0) * 0.55, 0.72, 1.45);
        float brightScale = clamp(0.75 + (intensity - 1.0) * 0.40, 0.62, 1.28);

        float tau = 6.2831853;
        float pi = 3.14159265;
        float ambientCenter = 0.025 * sin(x * tau - phase + 0.4) * pow(max(sin(x * pi), 0.0001), 0.6);
        float ambientDist = abs(y - ambientCenter);
        float ambientGlow = exp(-(ambientDist * ambientDist) / 0.018) * smoothstep(0.0, 0.14, x) * smoothstep(1.0, 0.86, x);
        float3 ambientCol = palette(x * 0.8 - phase / tau + 0.12, darkMode);
        float ambientA = ambientGlow * mix(0.055, 0.08, darkMode) * brightScale;
        float4 acc = float4(ambientCol * ambientA, ambientA);

        float4 s1 = strand(x, y, aspectY, phase, waveScale, darkMode, -0.020, 0.072, 1.05, 1.0, 0.3, 0.026, 2.25, 1.0, 1.8, 0.0028, 0.042, 1.0, 1.0, 0.00, 0.66 * brightScale);
        float4 s2 = strand(x, y, aspectY, phase, waveScale, darkMode, 0.018, 0.064, 1.25, -1.0, 2.1, 0.024, 2.40, 2.0, 0.9, 0.0024, 0.036, -1.0, -1.0, 0.24, 0.72 * brightScale);
        float4 s3 = strand(x, y, aspectY, phase, waveScale, darkMode, -0.004, 0.086, 0.95, 1.0, 3.6, 0.030, 1.95, 1.0, 4.2, 0.0021, 0.026, 1.0, 2.0, 0.48, 0.94 * brightScale);
        float4 s4 = strand(x, y, aspectY, phase, waveScale, darkMode, 0.010, 0.056, 1.45, 2.0, 1.2, 0.022, 2.85, -1.0, 2.9, 0.0018, 0.022, -1.0, 2.0, 0.70, 0.88 * brightScale);
        float4 s5 = strand(x, y, aspectY, phase, waveScale, darkMode, -0.012, 0.048, 1.65, -2.0, 4.9, 0.018, 3.10, 1.0, 0.4, 0.0017, 0.016, 1.0, 3.0, 0.86, 0.80 * brightScale);

        acc = over(s1, acc);
        acc = over(s2, acc);
        acc = over(s3, acc);
        acc = over(s4, acc);
        acc = over(s5, acc);
        return half4(half3(acc.rgb), half(clamp(acc.a, 0.0, 1.0)));
    }
"""
