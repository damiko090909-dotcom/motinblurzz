package com.motionfx.studio

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.max

class BlurZoomRenderer(outSurface: Surface, private val width: Int, private val height: Int) {
    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var oesTexId = 0
    private var accumTexId = 0
    private var accumFbo = 0
    private var oesProgram = 0
    private var quadProgram = 0
    private val stMatrix = FloatArray(16)
    private val frameSync = Object()
    private var frameAvailable = false
    private var firstFrame = true

    val surfaceTexture: SurfaceTexture
    val decoderSurface: Surface

    private val quadCoords: FloatBuffer = ByteBuffer.allocateDirect(16 * 4)
        .order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(floatArrayOf(-1f, -1f, 0f, 0f, 1f, -1f, 1f, 0f, -1f, 1f, 0f, 1f, 1f, 1f, 1f, 1f))
            position(0)
        }

    init {
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val vers = IntArray(2)
        EGL14.eglInitialize(eglDisplay, vers, 0, vers, 1)

        val attribList = intArrayOf(
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            0x3142, 1, EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        EGL14.eglChooseConfig(eglDisplay, attribList, 0, configs, 0, 1, numConfigs, 0)

        eglContext = EGL14.eglCreateContext(eglDisplay, configs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, configs[0], outSurface, intArrayOf(EGL14.EGL_NONE), 0)
        EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)

        val textures = IntArray(2)
        GLES20.glGenTextures(2, textures, 0)
        oesTexId = textures[0]
        accumTexId = textures[1]

        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTexId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)

        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, accumTexId)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, width, height, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)

        val fbos = IntArray(1)
        GLES20.glGenFramebuffers(1, fbos, 0)
        accumFbo = fbos[0]
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, accumFbo)
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, accumTexId, 0)
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)

        oesProgram = buildProgram(
            "attribute vec4 aPos; attribute vec2 aTex; uniform mat4 uSTMatrix; uniform vec2 uOffset; uniform float uZoom; varying vec2 vTex; void main() { gl_Position = aPos; vec2 c = clamp((aTex - 0.5) / uZoom + uOffset, 0.0, 1.0); vTex = (uSTMatrix * vec4(c, 0.0, 1.0)).xy; }",
            "#extension GL_OES_EGL_image_external : require\nprecision mediump float; varying vec2 vTex; uniform samplerExternalOES sTex; uniform float uAlpha; void main() { gl_FragColor = vec4(texture2D(sTex, vTex).rgb, uAlpha); }"
        )

        quadProgram = buildProgram(
            "attribute vec4 aPos; attribute vec2 aTex; varying vec2 vTex; void main() { gl_Position = aPos; vTex = aTex; }",
            "precision mediump float; varying vec2 vTex; uniform sampler2D sTex; void main() { gl_FragColor = texture2D(sTex, vTex); }"
        )

        surfaceTexture = SurfaceTexture(oesTexId)
        surfaceTexture.setOnFrameAvailableListener {
            synchronized(frameSync) { frameAvailable = true; frameSync.notifyAll() }
        }
        decoderSurface = Surface(surfaceTexture)
    }

    fun awaitNewImage() {
        synchronized(frameSync) {
            while (!frameAvailable) frameSync.wait(2500)
            frameAvailable = false
        }
        surfaceTexture.updateTexImage()
        surfaceTexture.getTransformMatrix(stMatrix)
    }

    fun drawFrame(blurStrength: Float, camX: Float, camY: Float, zoom: Float) {
        GLES20.glViewport(0, 0, width, height)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, accumFbo)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        GLES20.glUseProgram(oesProgram)
        val alpha = if (firstFrame) 1.0f else max(0.18f, 1.0f - blurStrength * 0.85f)
        firstFrame = false

        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(oesProgram, "uSTMatrix"), 1, false, stMatrix, 0)
        GLES20.glUniform2f(GLES20.glGetUniformLocation(oesProgram, "uOffset"), camX, camY)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(oesProgram, "uZoom"), zoom)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(oesProgram, "uAlpha"), alpha)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTexId)
        drawQuad(oesProgram)
        GLES20.glDisable(GLES20.GL_BLEND)

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        GLES20.glUseProgram(quadProgram)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, accumTexId)
        drawQuad(quadProgram)
    }

    private fun drawQuad(prog: Int) {
        val pLoc = GLES20.glGetAttribLocation(prog, "aPos")
        val tLoc = GLES20.glGetAttribLocation(prog, "aTex")
        quadCoords.position(0)
        GLES20.glVertexAttribPointer(pLoc, 2, GLES20.GL_FLOAT, false, 16, quadCoords)
        GLES20.glEnableVertexAttribArray(pLoc)
        quadCoords.position(2)
        GLES20.glVertexAttribPointer(tLoc, 2, GLES20.GL_FLOAT, false, 16, quadCoords)
        GLES20.glEnableVertexAttribArray(tLoc)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }

    fun setPresentationTime(nsecs: Long) = EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, nsecs)
    fun swapBuffers() = EGL14.eglSwapBuffers(eglDisplay, eglSurface)

    fun release() {
        decoderSurface.release()
        surfaceTexture.release()
        EGL14.eglDestroySurface(eglDisplay, eglSurface)
        EGL14.eglDestroyContext(eglDisplay, eglContext)
        EGL14.eglTerminate(eglDisplay)
    }

    private fun buildProgram(vSrc: String, fSrc: String): Int {
        val vs = GLES20.glCreateShader(GLES20.GL_VERTEX_SHADER).also { GLES20.glShaderSource(it, vSrc); GLES20.glCompileShader(it) }
        val fs = GLES20.glCreateShader(GLES20.GL_FRAGMENT_SHADER).also { GLES20.glShaderSource(it, fSrc); GLES20.glCompileShader(it) }
        return GLES20.glCreateProgram().also { GLES20.glAttachShader(it, vs); GLES20.glAttachShader(it, fs); GLES20.glLinkProgram(it) }
    }
}
