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
import com.wangzan101.mika.ui.theme.rememberMotionPaused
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
    val paused = rememberMotionPaused(reduceMotion, visible = visible)
    val phase = if (paused) 0.45f else {
        rememberInfiniteTransition(label = "gemini-aurora").animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(6520, easing = LinearEasing), RepeatMode.Restart),
            label = "aurora-phase",
        ).value
    }
    val smoothIntensity by animateFloatAsState(
        targetValue = intensity.coerceIn(0.4f, 1.8f),
        animationSpec = if (reduceMotion) snap() else tween(450),
        label = "aurora-intensity",
    )
    val shader = if (!paused && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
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
    val modeAlpha = if (isDark) 0.68f else 0.48f
    val waveSpecs = listOf(
        floatArrayOf(0.052f, 1.0f, 0.2f, -0.010f),
        floatArrayOf(0.044f, -1.0f, 2.3f, 0.012f),
    )
    val path = Path()
    val steps = 40
    for ((idx, spec) in waveSpecs.withIndex()) {
        val amp = minDim * spec[0] * scale
        val speed = spec[1]
        val offset = spec[2]
        val yShift = minDim * spec[3]
        path.reset()
        for (i in 0..steps) {
            val t = i / steps.toFloat()
            val env = sin(t * PI).toFloat()
            val yWave = sin(t * 2f * PI.toFloat() * 1.15f - phase * speed + offset) * amp * env
            val px = t * w
            val py = y0 + yShift + yWave
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        val c1 = GeminiPalette[idx % GeminiPalette.size]
        val c2 = GeminiPalette[(idx + 1) % GeminiPalette.size]
        val c3 = GeminiPalette[(idx + 2) % GeminiPalette.size]
        val haloBrush = Brush.horizontalGradient(
            0.0f to Color.Transparent,
            0.14f to c1.copy(alpha = modeAlpha * 0.42f * scale),
            0.52f to c2.copy(alpha = modeAlpha * 0.56f * scale),
            0.86f to c3.copy(alpha = modeAlpha * 0.42f * scale),
            1.0f to Color.Transparent,
        )
        val coreTint = if (isDark) Color(0xFFEAF7FF) else c2
        val coreBrush = Brush.horizontalGradient(
            0.0f to Color.Transparent,
            0.10f to c1.copy(alpha = modeAlpha * 0.90f * scale),
            0.50f to coreTint.copy(alpha = (modeAlpha * 1.12f * scale).coerceAtMost(0.95f)),
            0.90f to c3.copy(alpha = modeAlpha * 0.90f * scale),
            1.0f to Color.Transparent,
        )
        drawPath(path, haloBrush, style = Stroke(width = 12.dp.toPx()))
        drawPath(path, coreBrush, style = Stroke(width = 3.dp.toPx()))
    }
}

/** Gemini 标志性四芒星呼吸图标（system 减弱动效时保持静止）。 */
@Composable
internal fun GeminiSparkleIcon(
    modifier: Modifier = Modifier,
    reduceMotion: Boolean = MikaTheme.reduceMotion,
) {
    val paused = rememberMotionPaused(reduceMotion)
    val scale = if (paused) 1f else {
        rememberInfiniteTransition(label = "gemini-sparkle").animateFloat(
            initialValue = 0.94f,
            targetValue = 1.08f,
            animationSpec = infiniteRepeatable(tween(2400), RepeatMode.Reverse),
            label = "sparkle-scale",
        ).value
    }
    val tilt = if (paused) 0f else {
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
    val paused = rememberMotionPaused(reduceMotion)
    val sweep = if (paused) 0.5f else {
        rememberInfiniteTransition(label = "gemini-thinking-shimmer").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1500, easing = LinearEasing), RepeatMode.Restart),
            label = "thinking-sweep",
        ).value
    }
    val baseColor = if (c.isDark) Color(0xFFB5C3DF) else Color(0xFF2F3D57)
    val highlightColor = if (c.isDark) Color(0xFFFFFFFF) else GeminiBlue
    val textBrush = if (paused) {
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
    val pillBg = if (c.isDark) Color(0xFF1A1A1D).copy(alpha = 0.82f) else c.surface.copy(alpha = 0.94f)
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
    glowActive: Boolean = true,
): Modifier {
    val active = focused || voiceActive
    val paused = rememberMotionPaused(reduceMotion, visible = glowActive)
    val alpha by animateFloatAsState(
        targetValue = when {
            voiceActive -> if (isDark) 0.94f else 0.92f
            focused -> if (isDark) 0.82f else 0.80f
            else -> if (isDark) 0.36f else 0.36f
        },
        animationSpec = if (reduceMotion) snap() else tween(280),
        label = "composer-glow-alpha",
    )
    val angle = if (paused) 0.5f else {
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
        float3 d0 = float3(0.10, 0.88, 1.00);
        float3 d1 = float3(0.24, 0.56, 1.00);
        float3 d2 = float3(0.68, 0.44, 1.00);
        float3 d3 = float3(0.98, 0.38, 0.68);

        float3 l0 = float3(0.00, 0.66, 0.94);
        float3 l1 = float3(0.14, 0.44, 0.98);
        float3 l2 = float3(0.50, 0.26, 0.92);
        float3 l3 = float3(0.88, 0.24, 0.58);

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

    float4 evalBand(
        float x,
        float y,
        float aspectY,
        float ph,
        float waveScale,
        float brightScale,
        float dark,
        float yShift,
        float amp1,
        float freq1,
        float spd1,
        float off1,
        float amp2,
        float freq2,
        float spd2,
        float off2,
        float cw,
        float hw,
        float colorShift,
        float power
    ) {
        float tau = 6.2831853;
        float pi = 3.14159265;
        float sEnv = max(sin(x * pi), 0.0001);
        float env = pow(sEnv, 0.65);
        float dEnv = 0.65 * pow(sEnv, -0.35) * pi * cos(x * pi);
        float edge = smoothstep(0.0, 0.09, x) * smoothstep(1.0, 0.91, x);

        float k1 = freq1 * tau;
        float k2 = freq2 * tau;
        float th1 = x * k1 - ph * spd1 + off1;
        float th2 = x * k2 + ph * spd2 + off2;

        float a1 = amp1 * waveScale;
        float a2 = amp2 * waveScale;

        float raw = a1 * sin(th1) + a2 * sin(th2);
        float dRaw = a1 * k1 * cos(th1) + a2 * k2 * cos(th2);

        float waveY = yShift + raw * env;
        float slope = (dRaw * env + raw * dEnv) * aspectY;
        float d = abs(y - waveY) / sqrt(1.0 + slope * slope);

        float core = pow(clamp(cw / (d + cw), 0.0001, 1.0), 2.2);
        float halo = exp(-d / hw) * smoothstep(hw * 3.4, hw * 0.2, d);

        float travel = 0.58 + 0.42 * cos(x * tau * 1.2 - ph * 2.0 + off1);
        float glint = pow(max(0.0001, sin(x * tau - ph * 3.0 + off2)), 4.0);
        float e = (core * 1.15 + halo * 0.65) * edge * (travel + glint * 0.35) * power * brightScale;

        float3 col = palette(x * 0.85 - ph / tau + colorShift, dark);
        float coreOut = core * edge * (0.7 + glint * 0.5) * power * brightScale;
        return float4(col * e, coreOut);
    }

    half4 main(float2 fragCoord) {
        float w = max(resolution.x, 1.0);
        float h = max(resolution.y, 1.0);
        float minDim = min(w, h);
        float x = fragCoord.x / w;
        float y = (fragCoord.y - h * verticalBias) / minDim;
        float aspectY = minDim / w;

        float waveScale = clamp(0.88 + (intensity - 1.0) * 0.45, 0.72, 1.38);
        float brightScale = clamp(0.85 + (intensity - 1.0) * 0.35, 0.65, 1.25);

        float bottomMix = clamp((verticalBias - 0.72) / 0.16, 0.0, 1.0);
        float bottomMask = mix(1.0, smoothstep(-0.28, -0.02, y) * (1.0 - smoothstep(0.04, 0.14, y)), bottomMix);

        float4 b1 = evalBand(x, y, aspectY, phase, waveScale, brightScale, darkMode,
            -0.010, 0.056, 1.05, 1.0, 0.2, 0.020, 2.0, 1.0, 1.4,
            0.0045, 0.0192, 0.04, 1.05);
        float4 b2 = evalBand(x, y, aspectY, phase, waveScale, brightScale, darkMode,
            0.012, 0.046, 1.25, -1.0, 2.3, 0.018, 2.2, 1.0, 0.6,
            0.0038, 0.0160, 0.44, 1.00);

        float3 sumLight = (b1.rgb + b2.rgb) * bottomMask;
        float sumCore = (b1.a + b2.a) * bottomMask;

        // 夜间模式：零灰雾 HDR 物理曝光发光 + 冰白高光光心
        float3 rawDark = sumLight * 0.90 + float3(0.88, 0.96, 1.0) * min(sumCore * 0.46, 0.78);
        float3 glow = float3(1.0) - exp(-rawDark);
        float maxG = max(glow.r, max(glow.g, glow.b));
        float darkA = clamp(maxG, 0.0, 0.96);
        float3 darkPremul = glow * (darkA / max(maxG, 0.0001));

        // 白天模式：高饱和宝石色清透混合，外缘彻底衰减为 0 不脏白底
        float peak = max(sumLight.r, max(sumLight.g, sumLight.b));
        float3 jewelCol = sumLight / max(peak, 0.0001);
        float3 lightCol = mix(jewelCol, float3(0.76, 0.90, 1.0), clamp(sumCore * 0.20, 0.0, 0.24));
        float lightA = clamp(peak * 0.62 + sumCore * 0.18, 0.0, 0.72);
        float3 lightPremul = lightCol * lightA;

        float3 outRgb = mix(lightPremul, darkPremul, darkMode);
        float outA = mix(lightA, darkA, darkMode);
        return half4(half3(outRgb), half(outA));
    }
"""
