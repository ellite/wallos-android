package com.wallosapp.core

import com.wallosapp.core.BrickBreaker.Phase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrickBreakerTest {

    private fun served() = BrickBreaker(160f).apply { tap() }

    private fun BrickBreaker.put(atX: Float, atY: Float, vx: Float, vy: Float) {
        x = atX
        y = atY
        speedX = vx
        speedY = vy
    }

    @Test
    fun theBallWaitsOnTheBatUntilATap() {
        val game = BrickBreaker(160f)
        game.steer(1000f)
        assertEquals(90f, game.bat, 0.01f)
        assertEquals(90f, game.x, 0.01f)
        game.advance(1f)
        assertEquals(game.batTop - BrickBreaker.RADIUS, game.y, 0.01f)
        game.tap()
        game.advance(0.1f)
        assertTrue(game.y < game.batTop - 5)
    }

    @Test
    fun aBrickTurnsTheBallAndScores() {
        val game = served()
        val bottom = BrickBreaker.WALL_TOP + 5 * BrickBreaker.BRICK_HEIGHT + 4 * BrickBreaker.GAP
        game.put(8f, bottom + 3f, 0f, -80f)
        game.advance(0.05f)
        assertEquals(34, game.bricks.size)
        assertEquals(10, game.score)
        assertTrue(game.speedY > 0)
    }

    @Test
    fun wallsAndBatSendTheBallBack() {
        val game = served()
        game.put(2f, 80f, -80f, 0f)
        game.advance(0.05f)
        assertTrue(game.speedX > 0)
        // Caught right of the middle, it leaves to the right.
        game.put(game.bat + 6f, game.batTop - 3f, 0f, 80f)
        game.advance(0.05f)
        assertTrue(game.speedY < 0 && game.speedX > 0)
    }

    @Test
    fun missingThreeTimesLosesAndATapStartsOver() {
        val game = served()
        repeat(3) {
            game.tap()
            game.put(5f, game.height, 0f, 80f)
            game.advance(0.1f)
        }
        assertEquals(Phase.LOST, game.phase)
        game.tap()
        assertEquals(Phase.READY, game.phase)
        assertEquals(3, game.lives)
    }

    @Test
    fun theBallSpeedsUpInPlayAndALostOneStartsSlowAgain() {
        val game = served()
        // Going round the empty middle of the field, clear of bat and bricks.
        repeat(100) {
            game.put(50f, 80f, game.speed, 0f)
            game.advance(0.1f)
        }
        assertEquals(BrickBreaker.SPEED + 10f, game.speed, 0.1f)
        assertEquals(game.speed, game.speedX, 0.1f)
        repeat(1000) {
            game.put(50f, 80f, game.speed, 0f)
            game.advance(0.1f)
        }
        assertEquals(BrickBreaker.TOP_SPEED, game.speed, 0.01f)
        game.put(5f, game.height, 0f, game.speed)
        game.advance(0.1f)
        assertEquals(BrickBreaker.SPEED, game.speed, 0.01f)
    }

    @Test
    fun theLastBrickWins() {
        val game = served()
        val last = game.bricks.last()
        game.bricks.retainAll(listOf(last))
        game.put(last.left + 5f, last.top + BrickBreaker.BRICK_HEIGHT + 2f, 0f, -80f)
        game.advance(0.05f)
        assertEquals(Phase.WON, game.phase)
    }
}
