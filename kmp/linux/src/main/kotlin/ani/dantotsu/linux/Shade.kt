package ani.dantotsu.linux

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.Interaction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.currentValueOf
import kotlinx.coroutines.launch

/** What can be pressed answers as in libadwaita: a little of the words' colour over all of it, and no wave that spreads as on Android. */
object Shade : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = Node(interactionSource)
    override fun equals(other: Any?) = other === this
    override fun hashCode() = javaClass.hashCode()

    private const val OVER = 0.07f
    private const val FOCUSED = 0.13f
    private const val PRESSED = 0.16f

    private class Node(private val source: InteractionSource) : Modifier.Node(), DrawModifierNode, CompositionLocalConsumerModifierNode {
        private val shown = Animatable(0f)

        override fun onAttach() {
            coroutineScope.launch {
                val now = mutableSetOf<Interaction>()
                source.interactions.collect { one ->
                    when (one) {
                        is HoverInteraction.Exit -> now -= one.enter
                        is FocusInteraction.Unfocus -> now -= one.focus
                        is PressInteraction.Release -> now -= one.press
                        is PressInteraction.Cancel -> now -= one.press
                        else -> now += one
                    }
                    val goal = when {
                        now.any { it is PressInteraction.Press } -> PRESSED
                        now.any { it is FocusInteraction.Focus } -> FOCUSED
                        now.any { it is HoverInteraction.Enter } -> OVER
                        else -> 0f
                    }
                    if (goal != shown.targetValue) launch { shown.animateTo(goal, tween(200)) }
                }
            }
        }

        override fun ContentDrawScope.draw() {
            drawContent()
            if (shown.value > 0f) drawRect(currentValueOf(LocalContentColor), alpha = shown.value)
        }
    }
}
