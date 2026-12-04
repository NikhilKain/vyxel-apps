package com.vythera.vyxelapps.expressive.ui.components

import androidx.compose.ui.geometry.Rect
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.min

internal fun dockBubbleBounds(slot: Rect, diameter: Float, centerY: Float): Rect =
    Rect(slot.center.x-diameter/2f,centerY-diameter/2f,slot.center.x+diameter/2f,centerY+diameter/2f)

internal data class DockSelectionPose(val bounds: Rect,val alpha: Float=1f)
internal data class DockNotchGeometry(val centerX: Float,val halfWidth: Float,val depth: Float)

internal data class DockDragSelection(val key: String, val centerX: Float)

/** Keep ownership until the finger reaches another tab's center, in either direction. */
internal fun dockDragSelection(currentKey: String, fingerX: Float, slots: Map<String, Rect>): DockDragSelection? {
    val origin = slots[currentKey]?.center?.x ?: return null
    val center = fingerX.coerceIn(slots.minOf { it.value.center.x }, slots.maxOf { it.value.center.x })
    var key = currentKey
    var reached = origin
    for ((candidate, bounds) in slots) {
        val x = bounds.center.x
        if ((center >= x && x > reached) || (center <= x && x < reached)) {
            key = candidate
            reached = x
        }
    }
    return DockDragSelection(key, center)
}

/** Full-sized outgoing disc sinks below the rim before its hidden transfer. */
internal fun dockSelectionPose(from: DockSelectionPose,to: Rect,progress: Float,emphasis: Float,depth: Float): DockSelectionPose {
    val p=progress.coerceIn(0f,1f)
    val amount=emphasis.coerceIn(0f,1f)
    if(p<=0f) return from
    if(p>=1f) return DockSelectionPose(to)
    if(amount==0f) return DockSelectionPose(rectBlend(from.bounds,to,smooth(p)),mix(from.alpha,1f,p))
    // Both profiles must bury the whole circle; reduced flair must not expose a
    // cap when alpha switches under the dock. The renderer clips it at the rim.
    val departure=transform(from.bounds,.98f,depth)
    val arrival=transform(to,.98f,depth)
    val crest=transform(to,1f+.03f*amount,-depth*.07f*amount)
    return when {
        p<.30f -> DockSelectionPose(rectBlend(from.bounds,departure,smooth(p/.30f)),from.alpha)
        p<.55f -> DockSelectionPose(rectBlend(departure,arrival,smooth((p-.30f)/.25f)),0f)
        p<.88f -> DockSelectionPose(rectBlend(arrival,crest,smooth((p-.55f)/.33f)))
        else -> DockSelectionPose(rectBlend(crest,to,smooth((p-.88f)/.12f)))
    }
}

/** The cavity stays open and physically slides between tabs while the orb is buried. */
internal fun dockNotchPose(from: DockNotchGeometry,to: DockNotchGeometry,progress: Float,emphasis: Float): DockNotchGeometry {
    val p=progress.coerceIn(0f,1f)
    val amount=emphasis.coerceIn(0f,1f)
    if(p<=0f) return from
    if(p>=1f) return to
    val travel=if(amount==0f) p else ((p-.18f)/.52f).coerceIn(0f,1f)
    val q=smooth(travel)
    val wave=sin(Math.PI.toFloat()*travel)*amount
    val stretch=min(abs(to.centerX-from.centerX)*.06f,to.halfWidth*.12f)*wave
    val width=(mix(from.halfWidth,to.halfWidth,smooth(p))+stretch).coerceIn(to.halfWidth,to.halfWidth*1.12f)
    val depth=(mix(from.depth,to.depth,smooth(p))-to.depth*.08f*wave).coerceIn(to.depth*.92f,to.depth)
    return DockNotchGeometry(mix(from.centerX,to.centerX,q),width,depth)
}

internal fun dockBubbleRotation(progress: Float,emphasis: Float,origin: Float=0f): Float {
    val p=progress.coerceIn(0f,1f)
    val amount=emphasis.coerceIn(0f,1f)
    if(amount==0f || p>=1f) return 0f
    if(p<.55f) return origin
    return if(p<.88f) mix(-110f*amount,8f*amount,smooth((p-.55f)/.33f))
        else mix(8f*amount,0f,smooth((p-.88f)/.12f))
}

private fun transform(rect: Rect,scale: Float,y: Float): Rect {
    val w=rect.width*scale/2f;val h=rect.height*scale/2f
    return Rect(rect.center.x-w,rect.center.y+y-h,rect.center.x+w,rect.center.y+y+h)
}
private fun rectBlend(from: Rect,to: Rect,p: Float)=Rect(mix(from.left,to.left,p),mix(from.top,to.top,p),mix(from.right,to.right,p),mix(from.bottom,to.bottom,p))
private fun smooth(p: Float)=p*p*(3f-2f*p)
private fun mix(from: Float,to: Float,p: Float)=from+(to-from)*p
