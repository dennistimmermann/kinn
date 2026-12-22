package com.tmrmn.kinn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt

// corner() swept over screen radii, bar insets and Kinn radii, in screen px: x from the side, y from the screen's edge.
class CornerTest {
    private val radii = listOf(80f,120f,157f,200f)

    // The curve's points in screen px.
    private fun points(r:Float, inset:Float, screen:Float):List<Pair<Float,Float>> {
        val (high,a,b,wide) = corner(r,inset,screen)
        return (0..48).map { i ->
            val t = i/48f; val u = 1-t
            val x = 3*u*t*t*(wide-b)+t*t*t*wide
            val y = u*u*u*high+3*u*u*t*(high-a)
            x to inset+y
        }
    }

    // How far the curve leaves the screen's rounded corner, in px.
    private fun outside(r:Float, inset:Float, screen:Float) =
        points(r,inset,screen).filter { (x,y) -> x<screen && y<screen }.maxOf { (x,y) -> hypot(screen-x,screen-y)-screen }

    // Where the screen's corner meets the bar's edge.
    private fun meet(inset:Float, screen:Float) = screen-sqrt(screen*screen-(screen-inset)*(screen-inset))

    // Ends with radius r (as the quarter circle's cubic does), tangent to side and bar, never short of x r and about where the
    // screen's corner crosses the bar plus r at most.
    @Test fun startsOnTheScreensCornerAndEndsWithRadiusR() {
        for(screen in radii) for(inset in 1 until screen.toInt()) for(r in 1..screen.toInt()) {
            val (high,a,b,wide) = corner(r.toFloat(),inset.toFloat(),screen)
            assertTrue(a>0 && b>0 && a<=high && b<wide && wide>=r)
            assertEquals(2*(1-.5523f)/(3*.5523f*.5523f*r),2*(high-a)/(3*b*b),1e-4f/r)
            if(inset+r<screen) {
                assertEquals(screen-inset,high,1e-3f)
                assertTrue("$screen $inset $r",wide<=meet(inset.toFloat(),screen)+r+3)
            } else assertEquals(r.toFloat(),high)
        }
    }

    // From 4 px; nearer the screen's edge (only mid-slide) it may stray a little more.
    @Test fun staysInsideTheScreensCorner() {
        for(screen in radii) for(inset in 4 until screen.toInt()) for(r in 1..screen.toInt())
            assertTrue("$screen $inset $r",outside(r.toFloat(),inset.toFloat(),screen)<=.5f)
    }

    // How far the curve p strays from the curve q: its points' largest distance from q's polyline.
    private fun apart(p:List<Pair<Float,Float>>, q:List<Pair<Float,Float>>) = p.maxOf { (x,y) ->
        q.zipWithNext().minOf { (s,e) ->
            val dx = e.first-s.first; val dy = e.second-s.second
            val t = if(dx==0f && dy==0f) 0f else (((x-s.first)*dx+(y-s.second)*dy)/(dx*dx+dy*dy)).coerceIn(0f,1f)
            hypot(x-s.first-t*dx,y-s.second-t*dy)
        }
    }

    // A quarter px more radius or inset moves the shape by less than a px, so a slide or the slider never jumps. From 1 px:
    // Square draws nothing, and the smallest radii hug the screen's corner as closely.
    @Test fun movesSmoothlyWithRadiusAndInset() {
        for(screen in radii) {
            // From 8 px: nearer the screen's edge, where its corner flattens out, the end where they meet runs fast along the
            // bar (by the square root of the inset); only a slide passes there.
            for(inset in 8 until screen.toInt() step 2) for(r in 1..screen.toInt() step 2) {
                val here = points(r.toFloat(),inset.toFloat(),screen)
                for(next in listOf(points(r+.25f,inset.toFloat(),screen),points(r.toFloat(),inset+.25f,screen)))
                    assertTrue("$screen $inset $r",max(apart(here,next),apart(next,here))<=1f)
            }
        }
    }

    @Test fun matchesTheQuarterCircleWhereItTakesOver() {
        for(screen in radii) for(inset in 1 until screen.toInt()) {
            val r = screen-inset
            points(r-.001f,inset.toFloat(),screen).zip(points(r,inset.toFloat(),screen)).forEach { (p,q) ->
                assertTrue(hypot(p.first-q.first,p.second-q.second)<=.5f)
            }
        }
    }
}
