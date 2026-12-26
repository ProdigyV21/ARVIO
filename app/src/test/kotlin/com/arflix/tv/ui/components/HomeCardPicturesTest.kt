package com.arflix.tv.ui.components

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.sin
import kotlin.random.Random

class HomeCardPicturesTest {
    /** A smooth made-up scene, so that a shifted crop of it is still recognisable. */
    private fun scene(seed: Int, shiftX: Int = 0, shiftY: Int = 0, gain: Float = 1f, lift: Float = 0f): FloatArray {
        val random = Random(seed)
        val waves = List(6) { FloatArray(4) { random.nextFloat() } }
        return FloatArray(PICTURE_GRID_WIDTH * PICTURE_GRID_HEIGHT) { index ->
            val x = index % PICTURE_GRID_WIDTH + shiftX
            val y = index / PICTURE_GRID_WIDTH + shiftY
            val value = waves.sumOf { (a, b, c, d) -> (sin(x * a * 0.6 + y * b * 0.6 + c * 6.28) * d) }
            (128 + 30 * value).toFloat() * gain + lift
        }
    }

    @Test
    fun theSameArtworkInAnotherCropOrBrightnessIsNoOtherScene() {
        val main = scene(1)
        assertThat(pictureSimilarity(main, main)).isWithin(0.001f).of(1f)
        assertThat(isAnotherScene(main, scene(1, shiftX = 4, shiftY = -2))).isFalse()
        assertThat(isAnotherScene(main, scene(1, gain = 0.6f, lift = 20f))).isFalse()
    }

    @Test
    fun aDifferentPictureIsAnotherScene() {
        val random = Random(7)
        val noise = FloatArray(PICTURE_GRID_WIDTH * PICTURE_GRID_HEIGHT) { random.nextFloat() * 255f }
        assertThat(isAnotherScene(scene(1), noise)).isTrue()
    }

    @Test
    fun anEmptyPictureIsNeverChosen() {
        val black = FloatArray(PICTURE_GRID_WIDTH * PICTURE_GRID_HEIGHT) { 4f }
        assertThat(isAnotherScene(scene(1), black)).isFalse()
    }
}
