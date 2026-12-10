// SPDX-License-Identifier: GPL-3.0-or-later
package dev.androidpods.core.designsystem

import android.graphics.RuntimeShader
import org.junit.Test

class AirPodsShadersTest {

    // AGSL is compiled on the device, so only a device can catch a broken shader before the pop-up does.
    @Test
    fun shadersCompileAndTakeTheirUniforms() {
        listOf(AIRPOD_SHADER, AIRPODS_CASE_SHADER).forEach { source ->
            val shader = RuntimeShader(source)
            listOf("yaw", "pitch").forEach { shader.setFloatUniform(it, 0f) }
            shader.setFloatUniform("resolution", 1f, 1f)
            shader.setColorUniform("bodyColor", android.graphics.Color.WHITE)
            shader.setColorUniform("meshColor", android.graphics.Color.BLACK)
        }
        RuntimeShader(AIRPOD_SHADER).setFloatUniform("mirror", -1f)
        RuntimeShader(AIRPODS_CASE_SHADER).apply {
            setColorUniform("ledColor", android.graphics.Color.GREEN)
            setFloatUniform("ledAlpha", 1f)
        }
    }
}
