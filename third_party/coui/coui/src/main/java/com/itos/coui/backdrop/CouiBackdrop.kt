package com.itos.coui.backdrop

import android.view.ViewTreeObserver
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isFinite
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.requireView
import androidx.compose.ui.platform.InspectorInfo

/** 每个源只挂到一个内容节点, 该子树不得采样自身。parent 用于叠加所属窗口。 */
@Composable
fun rememberCouiBackdrop(parent: CouiBackdrop? = null): CouiBackdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer, parent) { CouiBackdrop(layer, parent) }
}

fun Modifier.couiBackdrop(backdrop: CouiBackdrop): Modifier = then(BackdropElement(backdrop))

/** 只持有源图层和坐标, 不持有效果、组件动画或输入状态。 */
class CouiBackdrop internal constructor(
    private val layer: GraphicsLayer,
    private val parent: CouiBackdrop?,
) {
    private var isolateWhenIdle = true
    private var activeConsumers = 0
    private val redrawSignal = mutableStateOf(Unit, neverEqualPolicy())
    private val sourceToTarget = Matrix()
    // 首次采样可能先于源绘制, 就绪状态必须唤醒已等待的消费者。
    private var recorded by mutableStateOf(false)
    internal var coordinates: LayoutCoordinates? by mutableStateOf(null, neverEqualPolicy())

    init {
        layer.compositingStrategy = CompositingStrategy.Offscreen
        layer.clip = true
    }

    internal fun setIsolateWhenIdle(isolate: Boolean) {
        isolateWhenIdle = isolate
        updateCompositingStrategy()
    }

    /** 材质组合在退出动画期间仍须存在, 源及父链随该组合成对保留和释放。 */
    @Composable
    internal fun RetainWhileComposed() {
        DisposableEffect(this) {
            retain()
            onDispose { release() }
        }
    }

    private fun retain() {
        activeConsumers++
        parent?.retain()
        updateCompositingStrategy()
    }

    private fun release() {
        check(activeConsumers > 0) { "背景源消费者必须成对释放" }
        activeConsumers--
        parent?.release()
        updateCompositingStrategy()
    }

    private fun updateCompositingStrategy() {
        if (layer.isReleased) return
        // 保留源的指令、坐标和裁剪; 有消费者时仍先按原分辨率栅格化一次。
        layer.compositingStrategy = if (isolateWhenIdle || activeConsumers > 0) {
            CompositingStrategy.Offscreen
        } else {
            CompositingStrategy.Auto
        }
    }

    /** 目标 DrawScope 原点须对应 target; 扩展采样区由调用方平移。 */
    fun draw(scope: DrawScope, target: LayoutCoordinates) {
        parent?.draw(scope, target)
        val source = coordinates ?: return
        if (!recorded || !source.isAttached || !target.isAttached) return
        // 同窗口沿用 RenderNode 依赖更新; 仅跨窗口订阅 PreDraw, 避免持续驱动页面重绘。
        if (source.findRootCoordinates() !== target.findRootCoordinates()) redrawSignal.value
        val width = source.size.width.toFloat()
        val height = source.size.height.toFloat()
        if (width <= 0f || height <= 0f) return
        val origin = target.screenToLocal(source.localToScreen(Offset.Zero))
        val right = target.screenToLocal(source.localToScreen(Offset(width, 0f)))
        val bottom = target.screenToLocal(source.localToScreen(Offset(0f, height)))
        if (!origin.isFinite || !right.isFinite || !bottom.isFinite) return
        val xAxis = (right - origin) / width
        val yAxis = (bottom - origin) / height
        // shortcut: 仅支持二维仿射; 组件引入三维翻转时需使用完整投影矩阵。
        sourceToTarget[0, 0] = xAxis.x
        sourceToTarget[0, 1] = xAxis.y
        sourceToTarget[1, 0] = yAxis.x
        sourceToTarget[1, 1] = yAxis.y
        sourceToTarget[3, 0] = origin.x
        sourceToTarget[3, 1] = origin.y
        scope.withTransform({ transform(sourceToTarget) }) { drawLayer(layer) }
    }

    internal fun recordAndDraw(scope: ContentDrawScope) {
        scope.apply {
            layer.record { this@apply.drawContent() }
            drawLayer(layer)
        }
        recorded = true
        invalidate()
    }

    internal fun invalidate() {
        redrawSignal.value = Unit
    }

    internal fun detach() {
        coordinates = null
        recorded = false
        invalidate()
    }
}

private data class BackdropElement(val backdrop: CouiBackdrop) : ModifierNodeElement<BackdropNode>() {
    override fun create() = BackdropNode(backdrop)

    override fun update(node: BackdropNode) {
        if (node.backdrop === backdrop) return
        val coordinates = node.backdrop.coordinates
        node.backdrop.detach()
        node.backdrop = backdrop
        backdrop.coordinates = coordinates
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "couiBackdrop"
    }
}

private class BackdropNode(var backdrop: CouiBackdrop) : Modifier.Node(), DrawModifierNode,
    GlobalPositionAwareModifierNode, ViewTreeObserver.OnPreDrawListener {
    private var observer: ViewTreeObserver? = null

    override fun onAttach() {
        // Dialog 内必须从实际节点取得 View, 不使用外层 Composition 的 LocalView。
        observer = requireView().viewTreeObserver.also { it.addOnPreDrawListener(this) }
    }

    override fun onDetach() {
        val current = observer?.takeIf { it.isAlive } ?: requireView().viewTreeObserver
        current.removeOnPreDrawListener(this)
        observer = null
        backdrop.detach()
    }

    override fun onPreDraw(): Boolean {
        backdrop.invalidate()
        return true
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        backdrop.coordinates = coordinates
    }

    override fun ContentDrawScope.draw() = backdrop.recordAndDraw(this)
}
