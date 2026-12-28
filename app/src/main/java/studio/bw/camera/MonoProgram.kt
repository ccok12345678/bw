package studio.bw.camera

import android.content.res.Resources
import android.opengl.GLES20.*

class MonoProgram(resources: Resources) {
    private val program = glCreateProgram()
    private val uniforms = mutableMapOf<String, Int>()
    private fun location(name: String) = uniforms.getOrPut(name) { glGetUniformLocation(program, name) }

    init {
        fun attach(type: Int, res: Int) {
            val shader = glCreateShader(type)
            val code = resources.openRawResource(res).bufferedReader().use { it.readText() }
            glShaderSource(shader, code)
            glCompileShader(shader)
            val status = IntArray(1)
            glGetShaderiv(shader, GL_COMPILE_STATUS, status, 0)
            check(status[0] != 0) { glGetShaderInfoLog(shader) }
            glAttachShader(program, shader)
            glDeleteShader(shader)
        }
        attach(GL_VERTEX_SHADER, R.raw.quad)
        attach(GL_FRAGMENT_SHADER, R.raw.mono)
        glLinkProgram(program)
        val status = IntArray(1)
        glGetProgramiv(program, GL_LINK_STATUS, status, 0)
        check(status[0] != 0) { glGetProgramInfoLog(program) }
        glUseProgram(program)
        glDisable(GL_DITHER)
        val texture = IntArray(1)
        glGenTextures(1, texture, 0)
        glBindTexture(GL_TEXTURE_2D, texture[0])
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
    }

    fun draw(
        width: Int, height: Int, frame: Frame, recipe: Recipe, screen: Boolean,
        left: Float = 0f, top: Float = 0f, spanX: Float = 1f, spanY: Float = 1f
    ) {
        val start = frame.at(0f, 0f)
        val endX = frame.at(1f, 0f)
        val endY = frame.at(0f, 1f)
        glViewport(0, 0, width, height)
        glUniform2f(location("origin"), start.x, start.y)
        glUniform2f(location("axisX"), endX.x - start.x, endX.y - start.y)
        glUniform2f(location("axisY"), endY.x - start.x, endY.y - start.y)
        glUniform4f(location("region"), left, top, spanX, spanY)
        glUniform1i(location("screen"), if (screen) 1 else 0)
        glUniform1i(location("preset"), recipe.preset.ordinal)
        glUniform4f(location("tones"), recipe[Adjust.EXPOSURE], recipe[Adjust.CONTRAST] / 100,
            recipe[Adjust.HIGHLIGHTS] / 100, recipe[Adjust.SHADOWS] / 100)
        glUniform2f(location("ends"), recipe[Adjust.WHITES] / 100, recipe[Adjust.BLACKS] / 100)
        glUniform3f(location("detail"), recipe[Adjust.SHARPNESS] / 100,
            recipe[Adjust.GRAIN] / 100, recipe[Adjust.VIGNETTE] / 100)
        glDrawArrays(GL_TRIANGLES, 0, 3)
    }
}
