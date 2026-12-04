package com.vythera.vyxelapps.store

import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.vythera.vyxelapps.expressive.ui.theme.StrideMotion
import com.vythera.vyxelapps.expressive.ui.components.LocalPageScope

internal val LocalStoreTabActive=staticCompositionLocalOf {true}

/** At most six visited roots. Hidden roots keep composition but are not measured/placed. */
@Composable
internal fun RetainedTabs(selected: String, preview: String?, progress: Float,
    content: @Composable (String)->Unit) {
    val visited=remember {mutableStateListOf(selected)}
    val tabs=(visited+listOfNotNull(selected,preview)).distinct()
    SideEffect {tabs.forEach {if(it !in visited) visited.add(it)}}
    val state=remember {SeekableTransitionState(selected)}
    val transition=rememberTransition(state,label="retainedTabs")
    LaunchedEffect(selected,preview,progress) {
        if(preview!=null) state.seekTo(progress,preview)
        else state.animateTo(selected)
    }
    val order=listOf("Today","Explore","Search","Activity","Library","Settings")
    val pageScope=LocalPageScope.current
    val direction=if(order.indexOf(transition.targetState)>=order.indexOf(transition.currentState)) 1 else -1
    Box(Modifier.fillMaxSize()) {
        tabs.forEach {tab -> key(tab) {
            val active=tab==selected
            val alpha=transition.animateFloat(transitionSpec={StrideMotion.tabTiming()},label="tab:$tab") {
                if(it==tab) 1f else 0f
            }
            Box(Modifier.fillMaxSize().zIndex(if(active) 1f else 0f)
                .then(if(active) Modifier else Modifier.clearAndSetSemantics {}.pointerInput(Unit) {
                    awaitPointerEventScope {
                        while(true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach {it.consume()}
                    }
                })
                .layout {measurable,constraints ->
                    if(active || alpha.value>0f) {
                        val placeable=measurable.measure(constraints)
                        layout(placeable.width,placeable.height) {placeable.place(0,0)}
                    } else layout(constraints.maxWidth,constraints.maxHeight) {}
                }.graphicsLayer {
                    this.alpha=alpha.value
                    translationX=(1f-alpha.value)*16.dp.toPx()*if(active) direction else -direction
                }) {
                CompositionLocalProvider(LocalStoreTabActive provides active,
                    LocalPageScope provides if(active) pageScope else null) {content(tab)}
            }
        }}
    }
}
