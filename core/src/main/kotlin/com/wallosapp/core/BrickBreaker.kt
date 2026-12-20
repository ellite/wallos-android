package com.wallosapp.core

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * The game behind the version number: one wall of bricks, a ball and a bat. The
 * field is [WIDTH] units wide and as tall as the screen makes it, y running down.
 */
class BrickBreaker(val height: Float) {

    enum class Phase { READY, PLAYING, WON, LOST }

    data class Brick(val left: Float, val top: Float, val row: Int)

    var phase = Phase.READY
        private set
    var score = 0
        private set
    var lives = LIVES
        private set
    val bricks = mutableListOf<Brick>()

    /** The middle of the bat. */
    var bat = WIDTH / 2
        private set
    val batTop = height - 12f

    var x = 0f
    var y = 0f
    var speedX = 0f
    var speedY = 0f

    /** How fast the ball goes: faster the longer it stays in play. */
    var speed = SPEED
        private set

    init {
        restart()
    }

    fun restart() {
        phase = Phase.READY
        score = 0
        lives = LIVES
        bricks.clear()
        for (row in 0 until ROWS) {
            for (column in 0 until COLUMNS) {
                bricks += Brick(MARGIN + column * (BRICK_WIDTH + GAP), WALL_TOP + row * (BRICK_HEIGHT + GAP), row)
            }
        }
        bat = WIDTH / 2
        hold()
    }

    /** Moves the bat by [distance]; a ball not yet served goes with it. */
    fun steer(distance: Float) {
        if (phase == Phase.WON || phase == Phase.LOST) return
        bat = (bat + distance).coerceIn(BAT_WIDTH / 2, WIDTH - BAT_WIDTH / 2)
        if (phase == Phase.READY) hold()
    }

    /** Serves, or starts over once the game has ended. */
    fun tap() {
        when (phase) {
            Phase.READY -> {
                phase = Phase.PLAYING
                aim(0.4f)
            }
            Phase.WON, Phase.LOST -> restart()
            Phase.PLAYING -> Unit
        }
    }

    fun advance(seconds: Float) {
        if (phase != Phase.PLAYING) return
        quicken(seconds)
        // In steps shorter than the ball, so it passes through nothing.
        val steps = ceil(speed * seconds).toInt().coerceAtLeast(1)
        repeat(steps) { if (phase == Phase.PLAYING) move(seconds / steps) }
    }

    private fun quicken(seconds: Float) {
        val faster = (speed + GAIN * seconds).coerceAtMost(TOP_SPEED)
        speedX *= faster / speed
        speedY *= faster / speed
        speed = faster
    }

    private fun hold() {
        speed = SPEED
        x = bat
        y = batTop - RADIUS
        speedX = 0f
        speedY = 0f
    }

    /** Upwards, [lean] running from -1 (far left) to 1 (far right). */
    private fun aim(lean: Float) {
        val angle = lean.coerceIn(-1f, 1f) * MAX_ANGLE
        speedX = speed * sin(angle)
        speedY = -speed * cos(angle)
    }

    private fun move(seconds: Float) {
        x += speedX * seconds
        y += speedY * seconds

        if (x < RADIUS) speedX = abs(speedX)
        if (x > WIDTH - RADIUS) speedX = -abs(speedX)
        if (y < RADIUS) speedY = abs(speedY)

        // Where the ball meets the bat decides where it goes.
        if (speedY > 0 && y + RADIUS >= batTop && y <= batTop + BAT_HEIGHT && abs(x - bat) <= BAT_WIDTH / 2 + RADIUS) {
            y = batTop - RADIUS
            aim((x - bat) / (BAT_WIDTH / 2))
        }

        hit()

        if (y - RADIUS > height) {
            lives--
            if (lives == 0) {
                phase = Phase.LOST
            } else {
                phase = Phase.READY
                hold()
            }
        }
    }

    private fun hit() {
        val index = bricks.indexOfFirst {
            val dx = x - x.coerceIn(it.left, it.left + BRICK_WIDTH)
            val dy = y - y.coerceIn(it.top, it.top + BRICK_HEIGHT)
            sqrt(dx * dx + dy * dy) < RADIUS
        }
        if (index < 0) return
        val brick = bricks.removeAt(index)
        score += (ROWS - brick.row) * 10
        // Off the side it came in by: the one it has gone least far past.
        val acrossX = BRICK_WIDTH / 2 + RADIUS - abs(x - (brick.left + BRICK_WIDTH / 2))
        val acrossY = BRICK_HEIGHT / 2 + RADIUS - abs(y - (brick.top + BRICK_HEIGHT / 2))
        if (acrossX < acrossY) {
            speedX = if (x < brick.left + BRICK_WIDTH / 2) -abs(speedX) else abs(speedX)
        } else {
            speedY = if (y < brick.top + BRICK_HEIGHT / 2) -abs(speedY) else abs(speedY)
        }
        if (bricks.isEmpty()) phase = Phase.WON
    }

    companion object {
        const val WIDTH = 100f
        const val RADIUS = 1.6f
        const val BAT_WIDTH = 20f
        const val BAT_HEIGHT = 2.8f
        const val ROWS = 5
        const val COLUMNS = 7
        const val GAP = 1f
        const val MARGIN = 2f
        const val BRICK_WIDTH = (WIDTH - 2 * MARGIN - (COLUMNS - 1) * GAP) / COLUMNS
        const val BRICK_HEIGHT = 5f
        const val WALL_TOP = 14f
        const val LIVES = 3
        const val SPEED = 80f
        const val TOP_SPEED = 140f
        /** Units per second, gained each second. */
        private const val GAIN = 1f
        private const val MAX_ANGLE = 1.05f
    }
}
