package com.itos.coui.effect

import android.graphics.BlendMode
import android.graphics.BlendModeColorFilter
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.util.DisplayMetrics
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode as ComposeBlendMode
import androidx.compose.ui.graphics.CanvasHolder
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.draw
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.fastAny
import androidx.compose.ui.util.fastFirstOrNull
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.shape.CouiCapsuleShape
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min

data class CouiFloatingMaterial(
    val firstColor: Color,
    val firstBlendMode: BlendMode,
    val secondColor: Color,
    val edgeAlpha: Float,
    val innerGlowAlpha: Float,
    val secondBlendMode: BlendMode = BlendMode.LUMINOSITY,
    val blurRadius: Float = 25f,
    val strokeType: Int = 1,
    val extension: Int = 0,
    val lightColor: Color = Color.White,
    /** 染色基准色；透明或未指定颜色关闭染色，非透明按库内固定强度执行保亮度染色。 */
    val themeTint: Color = Color.Transparent,
    val edgeWidthDp: Float = 2.5f,
    val innerGlowScale: Float = 1f,
)

/** 长度均为像素; lightZ=0 保留原厂 renderer 默认高度, smoothCorner 对应底栏的 fullsmooth Outline。 */
data class CouiFloatingShadow(
    val elevation: Float,
    val color: Color,
    val lightY: Float,
    val lightZ: Float,
    val lightRadius: Float,
    val causticColor: Color,
    val layout: Rect,
    val sdf: Float,
    val power: Float = 0.6f,
    val powerMix: Float = 0.6f,
    val speed: Float = 18f,
    val smoothCorner: Boolean = false,
)

/** 构造时取得所需的着色程序，首次编译失败时由宿主处理。 */
@RequiresApi(34)
class CouiFloatingRenderer {
    internal val materialProgram = SharedFloatingResources.material
    internal val shadowRenderer = CouiShadowRenderer()
    internal val causticProgram = SharedFloatingResources.caustic
    internal val destinationEffect: RenderEffect = SharedFloatingResources.destinationEffect
}

/** 每次完整写入当前主体的 uniform，并在其他调用写入前生成独立的 RenderEffect 快照。 */
@RequiresApi(34)
internal class FloatingShaderProgram(source: String) {
    private val shader = RuntimeShader(source)

    inline fun createEffect(setUniforms: RuntimeShader.() -> Unit): RenderEffect = synchronized(shader) {
        shader.setUniforms()
        RenderEffect.createRuntimeShaderEffect(shader, "u_originShader")
    }
}

@RequiresApi(34)
private object SharedFloatingResources {
    val material by lazy { FloatingShaderProgram(couiFloatingStandaloneShader()) }
    val caustic by lazy { FloatingShaderProgram(CouiCausticShader) }
    val destinationEffect: RenderEffect by lazy {
        RenderEffect.createRuntimeShaderEffect(
            RuntimeShader("uniform shader image; half4 main(float2 p) { return image.eval(p); }"), "image",
        )
    }
}

/**
 * 单主体 BaseShader; 不绑定底栏, 不创建融球资源。
 * foregroundComposition 为 true 时材质和光晕仅输出前景; 共用 backdrop, 源须覆盖不透明 SDR 页面。
 * beforeContent 在材质之后、内容之前直接混合到目标；接收内容的缓存裁剪路径，调用方不得修改。
 * 回调坐标仍为节点本地坐标，变换及裁剪由调用方提供。
 * renderer、contentLayer 与返回的 Modifier 绑定一个绘制节点，不跨节点复用。
 */
@RequiresApi(34)
@Composable
fun Modifier.couiFloatingSurface(
    backdrop: CouiBackdrop,
    renderer: CouiFloatingRenderer,
    material: CouiFloatingMaterial,
    shadow: CouiFloatingShadow,
    shape: Shape,
    contentLayer: GraphicsLayer,
    contourGlowEnabled: Boolean,
    foregroundComposition: Boolean = false,
    beforeContent: (DrawScope.(Path) -> Unit)? = null,
    useMenuLightEdge: Boolean = false,
    surface: () -> CouiFloatingSurface,
): Modifier {
    val configuration = LocalConfiguration.current
    val recordingDensity = LocalDensity.current
    val density = recordingDensity.density
    val view = LocalView.current
    val lightZCache = remember(configuration, density, view) { FloatArray(1) { Float.NaN } }
    val shadowLayer = rememberGraphicsLayer()
    val causticLayer = rememberGraphicsLayer()
    val materialLayer = rememberGraphicsLayer()
    val patchCache = remember(causticLayer, materialLayer) {
        FloatingPatchCache(listOf(causticLayer, materialLayer))
    }
    val capsuleOutline = remember(renderer) { arrayOfNulls<Pair<Size, Outline>>(1) }
    val materialInput = remember(material) {
        // 顶栏默认半径为零, 仍须保留采样及两层混色。
        val blur = if (material.blurRadius == 0f) {
            RenderEffect.createOffsetEffect(0f, 0f)
        } else {
            RenderEffect.createBlurEffect(material.blurRadius, material.blurRadius, Shader.TileMode.MIRROR)
        }
        val color1 = RenderEffect.createColorFilterEffect(BlendModeColorFilter(material.firstColor.toArgb(), material.firstBlendMode), blur)
        RenderEffect.createColorFilterEffect(BlendModeColorFilter(material.secondColor.toArgb(), material.secondBlendMode), color1)
    }
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null, neverEqualPolicy()) }
    return onGloballyPositioned { coordinates = it }.drawWithCache {
        val target = coordinates
        val node = surface()
        if (target?.isAttached == true && size.width > 0f && size.height > 0f &&
            node.bounds.width > 0f && node.bounds.height > 0f
        ) {
            val viewport = target.localBoundingBoxOf(target.findRootCoordinates(), false)
            val patches = ArrayList<FloatingPatch>(2)
            fun appendPatch(layer: GraphicsLayer, crop: Rect,
                blendMode: ComposeBlendMode = ComposeBlendMode.Src,
                pointwise: Boolean = true,
                includePrefix: Boolean = true, effect: (Rect) -> RenderEffect) {
                val clipped = crop.intersect(viewport)
                if (clipped.width <= 0f || clipped.height <= 0f) return
                val bounds = Rect(floor(clipped.left), floor(clipped.top), ceil(clipped.right), ceil(clipped.bottom))
                layer.topLeft = IntOffset(bounds.left.toInt(), bounds.top.toInt())
                layer.clip = true
                // 完整 patch 用 Src; 分离后的透明前景只使用 SrcOver。
                if (layer.blendMode != blendMode) {
                    layer.renderEffect = null
                    layer.blendMode = blendMode
                }
                val prefix = if (includePrefix) {
                    val caustic = patches.firstOrNull()
                    if (caustic != null && caustic.bounds.overlaps(bounds)) {
                        listOf(shadowLayer, caustic.layer)
                    } else {
                        listOf(shadowLayer)
                    }
                } else emptyList()
                patches.add(FloatingPatch(layer, bounds, prefix, effect(bounds), pointwise))
            }
            val outlineSize = node.bounds.size
            val outline = if (shape === CouiCapsuleShape) {
                val cached = capsuleOutline[0]
                if (cached?.first == outlineSize) {
                    cached.second
                } else {
                    shape.createOutline(outlineSize, layoutDirection, this).also {
                        capsuleOutline[0] = outlineSize to it
                    }
                }
            } else {
                capsuleOutline[0] = null
                shape.createOutline(outlineSize, layoutDirection, this)
            }
            val beforeClip = if (beforeContent != null) {
                if (outline is Outline.Generic) outline.path else Path().apply { addOutline(outline) }
            } else null
            val defaultLightZ = if (lightZCache[0].isNaN()) {
                val metrics = DisplayMetrics()
                @Suppress("DEPRECATION")
                checkNotNull(view.display).getRealMetrics(metrics)
                // PJZ110 renderer 的默认资源与显示尺寸校准; 不继承其他 OEM 的不同光照主题。
                (500f * density * (2f + min(metrics.widthPixels, metrics.heightPixels) /
                    (450f * metrics.density)) / 3f).also { lightZCache[0] = it }
            } else lightZCache[0]
            val windowOrigin = target.localToWindow(Offset.Zero)
            contentLayer.apply {
                translationX = node.bounds.left
                translationY = node.bounds.top
                scaleX = node.scaleX
                scaleY = node.scaleY
                alpha = node.alpha
            }
            shadowLayer.apply {
                translationX = node.bounds.center.x - node.bounds.width * node.scaleX * 0.5f
                translationY = node.bounds.center.y - node.bounds.height * node.scaleY * 0.5f
                scaleX = 1f
                scaleY = 1f
                alpha = 1f
                clip = false
                // alpha 不触发按主体尺寸离屏, 避免收放时裁掉外部半影。
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }
            contentLayer.setOutline(outline)
            contentLayer.clip = true
            // 前景模式下, 原 Shader 在此阈值内严格输出透明, 无需录制背景或创建光晕图层。
            // 完整 destination 模式仍需回填, 不能套用这一短路。
            if (contourGlowEnabled && (!foregroundComposition ||
                    shadow.causticColor.alpha * node.alpha > 0.001f)) {
                val optical = Rect(shadow.layout.left, shadow.layout.top,
                    node.bounds.width + shadow.layout.right, node.bounds.height + shadow.layout.bottom)
                // 顶栏不回填背景; 默认路径仍保留完整 destination, 不改成 PLUS 光贡献。
                appendPatch(causticLayer, node.mapRect(optical),
                    blendMode = if (foregroundComposition) ComposeBlendMode.SrcOver else ComposeBlendMode.Src) { bounds ->
                    renderer.causticProgram.createEffect {
                        setIntUniform("u_foregroundComposition", if (foregroundComposition) 1 else 0)
                        setFloatUniform("u_offset", bounds.left - node.bounds.left, bounds.top - node.bounds.top)
                        setFloatUniform("u_invScale", 1f / node.scaleX, 1f / node.scaleY)
                        setFloatUniform("u_commonArray", floatArrayOf(0f, 0f, 0f, 0f, node.bounds.width,
                            node.bounds.height, node.resolvedCornerRadius, 0f, 0f, 0f, 0f, 0f))
                        setFloatUniform("u_pyrolysisArray", floatArrayOf(shadow.causticColor.red, shadow.causticColor.green,
                            shadow.causticColor.blue, shadow.causticColor.alpha * node.alpha, shadow.layout.left, shadow.layout.top,
                            shadow.layout.right, shadow.layout.bottom, shadow.sdf, shadow.power, shadow.powerMix,
                            shadow.speed, 0.45f, 0.6f))
                    }
                }
            }
            appendPatch(materialLayer, node.materialRect(material.extension),
                blendMode = if (foregroundComposition) ComposeBlendMode.SrcOver else ComposeBlendMode.Src,
                pointwise = material.blurRadius == 0f,
                includePrefix = !foregroundComposition) { bounds ->
                val height = bounds.height
                val origin = bounds.topLeft
                val ball = node.ball(height, origin)
                val program = renderer.materialProgram
                val materialEffect = program.createEffect {
                    val common = floatArrayOf(bounds.width * 0.5f, height * 0.5f, ball[0], ball[1], ball[2],
                        ball[3], ball[4], ball[5], ball[6], ball[7], height, 0f)
                    setFloatUniform("u_size", bounds.width, height)
                    // 只淡出材质前景; 最后合成的 destination 必须保持原 alpha。
                    setFloatUniform("u_alpha", node.alpha)
                    setFloatUniform("uUseMenuLightEdge", if (useMenuLightEdge) 1f else 0f)
                    setFloatUniform("u_commonArray", common)
                    setFloatUniform("u_baseShapeCtxArray", floatingShapeContext(ball[2], ball[3], ball[5], ball[4]))
                    val edge = floatingEdge(ball, material.edgeWidthDp * density,
                        if (contourGlowEnabled) material.edgeAlpha else 0f, material.strokeType)
                    val glow = floatingInnerGlow(ball, if (contourGlowEnabled) material.innerGlowAlpha else 0f,
                        material.strokeType, material.innerGlowScale)
                    for (parameters in listOf(edge, glow)) {
                        parameters[0] = material.lightColor.red
                        parameters[1] = material.lightColor.green
                        parameters[2] = material.lightColor.blue
                    }
                    setFloatUniform("u_edgeArray", edge)
                    setFloatUniform("u_shadowArray", glow)
                    setFloatUniform("u_shadowShapeCtxArray", floatingShadowShapeContext(ball, glow))
                    setColorUniform("u_color", Color.Transparent.toArgb())
                    setColorUniform("u_themeTint", resolveCouiThemeTint(material.themeTint).toArgb())
                }
                val effect = RenderEffect.createChainEffect(materialEffect, materialInput)
                // 分开材质前景与完整背景, 不让材质 patch 外沿覆盖实际 destination。
                // shortcut: 独立兄弟节点不自动录制；重叠时由宿主加入 backdrop。
                if (foregroundComposition) effect else
                    RenderEffect.createBlendModeEffect(renderer.destinationEffect, effect, BlendMode.SRC_OVER)
            }
            patchCache.prepare(patches, recordingDensity, layoutDirection)
            onDrawWithContent {
                drawContent()
                val bounds = node.bounds
                val recordSize = IntSize(ceil(bounds.width * node.scaleX).toInt().coerceAtLeast(1),
                    ceil(bounds.height * node.scaleY).toInt().coerceAtLeast(1))
                // 纯投影不录制 drawContent; 显式 Density 避免重定向外层作用域后形成循环引用。
                shadowLayer.record(density = recordingDensity, layoutDirection = layoutDirection, size = recordSize) {
                    drawIntoCanvas { canvas ->
                        val roundedRect = node.cornerRadius != null &&
                            node.resolvedCornerRadius < min(bounds.width, bounds.height) * 0.5f
                        renderer.shadowRenderer.draw(canvas.nativeCanvas, bounds.width, bounds.height,
                            node.scaleX, node.scaleY, windowOrigin.x + shadowLayer.translationX,
                            windowOrigin.y + shadowLayer.translationY, node.alpha, shadow.color.toArgb(),
                            shadow.elevation, shadow.lightY,
                            if (shadow.lightZ > 0f) shadow.lightZ else defaultLightZ,
                            shadow.lightRadius,
                            if (roundedRect) CouiShadowOutline.RoundRect
                            else if (shadow.smoothCorner) CouiShadowOutline.SmoothCapsule else CouiShadowOutline.Oval,
                            radius = node.resolvedCornerRadius, clipping = !roundedRect)
                    }
                }
                patches.forEach { patch ->
                    patch.layer.record(recordingDensity, layoutDirection, patch.size) {
                        patchCache.drawPatch(this, patch, backdrop, target)
                    }
                }
                drawLayer(shadowLayer)
                patches.forEach { drawLayer(it.layer) }
                if (beforeClip != null) beforeContent?.invoke(this, beforeClip)
                drawLayer(contentLayer)
            }
        } else {
            patchCache.prepare(emptyList(), recordingDensity, layoutDirection)
            onDrawWithContent { drawContent() }
        }
    }
}

private class FloatingPatch(
    val layer: GraphicsLayer,
    val bounds: Rect,
    val prefix: List<GraphicsLayer>,
    val effect: RenderEffect,
    val pointwise: Boolean,
) {
    val size = IntSize(bounds.width.toInt(), bounds.height.toInt())
    var filteredNode: RenderNode? = null
}

@RequiresApi(34)
private class FloatingPatchCache(private val layers: List<GraphicsLayer>) {
    private val filters = arrayOfNulls<RenderNode>(layers.size)
    private val canvasHolder = CanvasHolder()

    fun prepare(patches: List<FloatingPatch>, density: Density, layoutDirection: LayoutDirection) {
        for (i in layers.indices) {
            val layer = layers[i]
            val patch = patches.fastFirstOrNull { it.layer === layer }
            val wasCached = layer.compositingStrategy == CompositingStrategy.Offscreen
            if (patch == null && !wasCached && layer.renderEffect == null) continue
            // 主画布已消费一次。仅缓存有下游采样的点运算，模糊还依赖脏区以外的像素。
            val cache = patch != null && patch.pointwise && patches.fastAny { layer in it.prefix }
            if (wasCached && !cache) filters[i]?.discardFilter()
            if (patch == null) {
                // Src 和滤镜也会请求离屏。清空旧录制，让 Compose 同步解除子图层依赖。
                layer.renderEffect = null
                layer.blendMode = ComposeBlendMode.SrcOver
                layer.compositingStrategy = CompositingStrategy.Auto
                layer.record(density, layoutDirection, IntSize.Zero) {}
            } else if (cache) {
                layer.renderEffect = null
                layer.compositingStrategy = CompositingStrategy.Offscreen
                val node = filters[i] ?: RenderNode("COUI floating filter").apply {
                    setUseCompositingLayer(false, null)
                    setClipToBounds(true)
                    filters[i] = this
                }
                node.setPosition(0, 0, patch.size.width, patch.size.height)
                node.setRenderEffect(patch.effect)
                patch.filteredNode = node
            } else {
                layer.compositingStrategy = CompositingStrategy.Auto
                layer.renderEffect = patch.effect.asComposeRenderEffect()
            }
        }
    }

    fun drawPatch(scope: DrawScope, patch: FloatingPatch, backdrop: CouiBackdrop, target: LayoutCoordinates) {
        val node = patch.filteredNode
        val canvas = scope.drawContext.canvas.nativeCanvas
        if (node == null || !canvas.isHardwareAccelerated) {
            scope.drawInput(patch, backdrop, target)
            return
        }
        val recording = node.beginRecording()
        try {
            canvasHolder.drawInto(recording) {
                // 仅重定向输入画布，子图层仍由外层跟踪；位置和最终混合也只作用于外层。
                scope.draw(scope.drawContext.density, scope.layoutDirection, this, scope.size, patch.layer) {
                    drawInput(patch, backdrop, target)
                }
            }
        } finally {
            node.endRecording()
        }
        canvas.drawRenderNode(node)
    }

    private fun RenderNode.discardFilter() {
        setRenderEffect(null)
        discardDisplayList()
    }

    private fun DrawScope.drawInput(patch: FloatingPatch, backdrop: CouiBackdrop, target: LayoutCoordinates) {
        translate(-patch.bounds.left, -patch.bounds.top) {
            backdrop.draw(this, target)
            patch.prefix.forEach { drawLayer(it) }
        }
    }
}

private fun GraphicsLayer.setOutline(outline: Outline) {
    when (outline) {
        is Outline.Rectangle -> setRectOutline(outline.rect.topLeft, outline.rect.size)
        is Outline.Rounded -> setPathOutline(Path().apply { addRoundRect(outline.roundRect) })
        is Outline.Generic -> setPathOutline(outline.path)
    }
}
