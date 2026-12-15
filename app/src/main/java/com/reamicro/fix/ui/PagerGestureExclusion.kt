package com.reamicro.fix.ui

import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.pager.PagerState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.node.SemanticsModifierNode
import androidx.compose.ui.node.invalidateSemantics
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.unit.IntSize
import top.yukonga.miuix.kmp.utils.PagerInterceptionMode
import top.yukonga.miuix.kmp.utils.pagerGestureOverride

internal fun Modifier.modulePagerGestureOverride(
    pagerState: PagerState,
    flingBehavior: FlingBehavior,
    mode: PagerInterceptionMode,
    enabled: Boolean,
    isExcluded: (windowPosition: Offset) -> Boolean,
): Modifier {
    // Keep the parent pointer chain attached when a child long-press drag takes ownership.
    // Gate the pointer nodes instead of removing the child's active hit path.
    val elements = Modifier.pagerGestureOverride(
        pagerState = pagerState,
        flingBehavior = flingBehavior,
        mode = mode,
        enabled = true,
    ).foldIn(emptyList<Modifier.Element>()) { list, element ->
        list + element
    }
    return elements.foldIndexed(this) { index, modifier, element ->
        // CrossAxis supplies non-touch followed by touch; Native adds no elements.
        val pointerElement = mode == PagerInterceptionMode.CrossAxis
        if (pointerElement && element is ModifierNodeElement<*>) {
            @Suppress("UNCHECKED_CAST")
            val libraryElement = element as ModifierNodeElement<Modifier.Node>
            modifier.then(
                when {
                    index == elements.lastIndex ->
                        CrossAxisTouchExclusionElement(libraryElement, enabled, isExcluded)
                    else ->
                        CrossAxisNonTouchExclusionElement(libraryElement, enabled, isExcluded)
                },
            )
        } else {
            modifier.then(element)
        }
    }
}

private sealed class PagerExclusionElement : ModifierNodeElement<PagerExclusionNode>() {
    abstract val libraryElement: ModifierNodeElement<Modifier.Node>
    abstract val enabled: Boolean
    abstract val isExcluded: (Offset) -> Boolean

    final override fun create() = PagerExclusionNode(libraryElement, enabled, isExcluded)
    final override fun update(node: PagerExclusionNode) {
        libraryElement.update(node.libraryNode)
        node.updateGate(enabled, isExcluded)
    }
    final override fun InspectorInfo.inspectableProperties() {
        name = "modulePagerGestureOverride"
    }
}

// Compose reuses nodes by element class; keep the two upstream pointer node types distinct.
private data class CrossAxisTouchExclusionElement(
    override val libraryElement: ModifierNodeElement<Modifier.Node>,
    override val enabled: Boolean,
    override val isExcluded: (Offset) -> Boolean,
) : PagerExclusionElement()

private data class CrossAxisNonTouchExclusionElement(
    override val libraryElement: ModifierNodeElement<Modifier.Node>,
    override val enabled: Boolean,
    override val isExcluded: (Offset) -> Boolean,
) : PagerExclusionElement()

private class PagerExclusionNode(
    libraryElement: ModifierNodeElement<Modifier.Node>,
    private var enabled: Boolean,
    var isExcluded: (Offset) -> Boolean,
) : DelegatingNode(), PointerInputModifierNode, GlobalPositionAwareModifierNode, SemanticsModifierNode {
    val libraryNode = delegate(libraryElement.create())
    private val libraryPointer = libraryNode as PointerInputModifierNode
    private val librarySemantics = libraryNode as? SemanticsModifierNode
    private var coordinates: LayoutCoordinates? = null
    private var inGesture = false
    private var excluded = false

    fun updateGate(enabled: Boolean, isExcluded: (Offset) -> Boolean) {
        val semanticsChanged = this.enabled != enabled
        if (this.enabled && !enabled) {
            libraryPointer.onCancelPointerInput()
            // A re-enabled pager must not join the middle of the child's drag.
            if (inGesture) excluded = true
        }
        this.enabled = enabled
        this.isExcluded = isExcluded
        if (semanticsChanged && isAttached) invalidateSemantics()
    }

    /** Hide the delegated page actions while the pager is temporarily locked. */
    override fun SemanticsPropertyReceiver.applySemantics() {
        if (!enabled) return
        val semantics = librarySemantics ?: return
        with(semantics) { this@applySemantics.applySemantics() }
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        this.coordinates = coordinates
    }

    override fun onDensityChange() {
        onCancelPointerInput()
        libraryNode.onDensityChange()
    }

    override fun onLayoutDirectionChange() {
        onCancelPointerInput()
        libraryNode.onLayoutDirectionChange()
    }

    override fun onViewConfigurationChange() {
        onCancelPointerInput()
        libraryPointer.onViewConfigurationChange()
    }

    override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
        if (pass == PointerEventPass.Initial && !inGesture) {
            val down = pointerEvent.changes.firstOrNull { it.pressed }
            if (down != null) {
                inGesture = true
                val windowPosition = coordinates?.takeIf { it.isAttached }?.localToWindow(down.position)
                excluded = !enabled || (windowPosition != null && isExcluded(windowPosition))
            }
        }
        if (enabled && !excluded) libraryPointer.onPointerEvent(pointerEvent, pass, bounds)

        if (pass == PointerEventPass.Final && pointerEvent.changes.none { it.pressed }) {
            inGesture = false
            excluded = false
        }
    }

    override fun onCancelPointerInput() {
        libraryPointer.onCancelPointerInput()
        inGesture = false
        excluded = false
    }
}
