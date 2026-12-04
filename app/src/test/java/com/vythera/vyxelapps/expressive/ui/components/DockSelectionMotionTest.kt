package com.vythera.vyxelapps.expressive.ui.components

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.*
import org.junit.Test

class DockSelectionMotionTest {
    private val first=dockBubbleBounds(Rect(8f,8f,72f,60f),48f,4f)
    private val last=dockBubbleBounds(Rect(280f,8f,344f,60f),48f,4f)
    private val oldNotch=DockNotchGeometry(first.center.x,44f,40f)
    private val newNotch=DockNotchGeometry(last.center.x,44f,40f)
    private fun tile(p: Float,amount: Float=1f)=dockSelectionPose(DockSelectionPose(first),last,p,amount,60f)
    private fun notch(p: Float,amount: Float=1f)=dockNotchPose(oldNotch,newNotch,p,amount)

    @Test fun dragHandsOffOnlyWhenTheFingerReachesTheNextIcon() {
        val slots = mapOf("Today" to first, "Explore" to first.translate(136f, 0f), "Library" to last)
        assertEquals(DockDragSelection("Today", 175f), dockDragSelection("Today", 175f, slots))
        assertEquals(DockDragSelection("Explore", 176f), dockDragSelection("Today", 176f, slots))
        assertEquals(DockDragSelection("Explore", 311f), dockDragSelection("Explore", 311f, slots))
        assertEquals(DockDragSelection("Library", 312f), dockDragSelection("Explore", 312f, slots))
    }

    @Test fun dragCanReverseOrCrossSeveralIconsWithoutGoingPastTheDock() {
        val slots = mapOf("Library" to last, "Today" to first, "Explore" to first.translate(136f, 0f))
        assertEquals(DockDragSelection("Library", 312f), dockDragSelection("Today", 500f, slots))
        assertEquals(DockDragSelection("Library", 177f), dockDragSelection("Library", 177f, slots))
        assertEquals(DockDragSelection("Explore", 176f), dockDragSelection("Library", 176f, slots))
        assertEquals(DockDragSelection("Today", 40f), dockDragSelection("Explore", -10f, slots))
    }

    @Test fun selectedCircleIsOnlySlightlyAboveOtherIcons() {
        for(slot in listOf(Rect(8f,8f,72f,60f),Rect(180f,0f,232f,52f),Rect(280f,8f,344f,60f))) {
            val circle=dockBubbleBounds(slot,48f,4f)
            assertEquals(48f,circle.width,.001f);assertEquals(circle.width,circle.height,.001f)
            assertEquals(slot.center.x,circle.center.x,.001f)
            assertEquals(12f,circle.center.y+8f,.001f)
            assertTrue(circle.top+8f<0f)
        }
    }
    @Test fun restingEndpointsAreExactForEveryProfile() {
        for(amount in listOf(0f,.85f,1f)) {
            assertEquals(DockSelectionPose(first),tile(0f,amount))
            assertEquals(DockSelectionPose(last),tile(1f,amount))
            assertEquals(newNotch,notch(1f,amount))
        }
    }
    @Test fun outgoingDiscVisiblyDipsWithoutShrinkingAwayOrFading() {
        var previous=first.center.y
        for(i in 0..29) {
            val pose=tile(i/100f)
            assertEquals(1f,pose.alpha,.001f)
            assertTrue(pose.bounds.width>=48f*.979f)
            assertEquals(first.center.x,pose.bounds.center.x,.001f)
            assertTrue(pose.bounds.center.y>=previous)
            previous=pose.bounds.center.y
        }
        assertTrue(tile(.20f).bounds.center.y-first.center.y>40f)
    }
    @Test fun discIsFullyBelowTheOpeningBeforeTheGlyphCanChange() {
        for(amount in listOf(.85f,1f)) for(p in listOf(.30f,.50f,.55f)) {
            val pose=tile(p,amount)
            assertTrue(pose.bounds.top+8f>notch(p,amount).depth)
        }
    }
    @Test fun nextDiscRisesAfterTheOldDiscIsBuriedThenSettles() {
        assertEquals(0f,tile(.45f).alpha,.001f)
        assertEquals(last.center.x,tile(.65f).bounds.center.x,.001f)
        assertTrue(tile(.65f).bounds.center.y>last.center.y)
        assertTrue(tile(.88f).bounds.center.y<last.center.y)
        assertEquals(DockSelectionPose(last),tile(1f))
    }
    @Test fun cavitySlidesContinuouslyWhileTheDiscIsHidden() {
        assertEquals(oldNotch.centerX,notch(.18f).centerX,.001f)
        val mid=notch(.45f)
        assertTrue(mid.centerX>oldNotch.centerX && mid.centerX<newNotch.centerX)
        assertEquals(0f,tile(.45f).alpha,.001f)
        assertEquals(newNotch.centerX,notch(.70f).centerX,.001f)
        assertTrue(mid.depth>0f)
    }
    @Test fun cavityNeverCollapsesAndStretchIsBoundedEvenOnLongJumps() {
        val far=newNotch.copy(centerX=10_000f)
        for(i in 0..1000) {
            val pose=dockNotchPose(oldNotch,far,i/1000f,1f)
            assertTrue(pose.halfWidth in 43.999f..49.281f)
            assertTrue(pose.depth in 36.799f..40.001f)
        }
    }
    @Test fun rapidRetargetCapturesActualCavityPositionAndShape() {
        for(p in listOf(.10f,.35f,.60f,.90f)) {
            val current=notch(p)
            assertEquals(current,dockNotchPose(current,oldNotch,0f,1f))
            val next=dockNotchPose(current,oldNotch,.0001f,1f)
            assertEquals(current.centerX,next.centerX,.001f)
            assertEquals(current.halfWidth,next.halfWidth,.001f)
            assertEquals(current.depth,next.depth,.001f)
        }
    }
    @Test fun repeatedInterruptionsCannotAccumulateElasticSize() {
        var current=oldNotch
        repeat(1000) { index ->
            current=dockNotchPose(current,if(index%2==0) newNotch else oldNotch,.45f,1f)
            assertTrue(current.halfWidth<=49.281f)
            assertTrue(current.depth>=36.799f)
        }
    }
    @Test fun discRetargetKeepsItsActualPoseAndOpacity() {
        for(p in listOf(.10f,.35f,.60f,.90f)) {
            val current=tile(p)
            assertEquals(current,dockSelectionPose(current,first,0f,1f,60f))
            val next=dockSelectionPose(current,first,.0001f,1f,60f)
            assertEquals(current.bounds.center.y,next.bounds.center.y,.001f)
            assertEquals(current.alpha,next.alpha,.001f)
        }
    }
    @Test fun calmGlidesCircleAndCavityTogetherWithoutDipRotationOrFade() {
        for(i in 0..100) {
            val p=i/100f
            val pose=tile(p,0f)
            val cavity=notch(p,0f)
            assertEquals(first.center.y,pose.bounds.center.y,.001f)
            assertEquals(1f,pose.alpha,.001f)
            assertEquals(pose.bounds.center.x,cavity.centerX,.001f)
            assertEquals(0f,dockBubbleRotation(p,0f),.001f)
        }
    }
    @Test fun oldGlyphStaysUprightAndNewGlyphRollsOnlyDuringArrival() {
        assertEquals(0f,dockBubbleRotation(.20f,1f),.001f)
        assertTrue(dockBubbleRotation(.65f,1f)<-20f)
        assertEquals(8f,dockBubbleRotation(.88f,1f),.001f)
        assertEquals(0f,dockBubbleRotation(1f,1f),.001f)
    }
    @Test fun interruptedRotationKeepsThePaintedAngleUntilBuried() {
        for(p in listOf(.10f,.35f,.65f,.90f)) {
            val current=dockBubbleRotation(p,1f)
            assertEquals(current,dockBubbleRotation(0f,1f,current),.001f)
            assertEquals(current,dockBubbleRotation(.20f,1f,current),.001f)
        }
    }
    @Test fun glyphSwitchIsHiddenAndTheCircleDoesNotJumpOnReveal() {
        assertEquals(0f,tile(.50f).alpha,.001f)
        assertTrue(tile(.55f).bounds.top+8f>notch(.55f).depth)
        assertEquals(1f,tile(.56f).alpha,.001f)
    }
    @Test fun visibleDiscRemainsWithinTheProtectedFloatingArea() {
        for(i in 0..1000) {
            val pose=tile(i/1000f)
            assertTrue(pose.bounds.top+8f>=-32f)
            // The renderer clips all pixels below the cavity's rim.
            assertTrue(minOf(pose.bounds.bottom+8f,notch(i/1000f).depth)<=68f)
        }
    }
    @Test fun allDiscBoundsRemainFiniteAndCloseToFullSize() {
        for(amount in listOf(.85f,1f)) for(i in 0..1000) {
            val pose=tile(i/1000f,amount)
            assertEquals(pose.bounds.width,pose.bounds.height,.001f)
            assertTrue(pose.bounds.width in 48f*.979f..48f*1.031f)
            assertTrue(pose.alpha in 0f..1f)
        }
    }
}
