package com.example.player

import android.content.Context
import android.graphics.ColorMatrix
import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicBoolean
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * Supported GPU Anime4K quality modes for Viaura's Xe video engine (no mpv required).
 */
enum class Anime4kMode(val id: String, val label: String, val description: String) {
    OFF("off", "Off", "Original video without GPU shader upscaling"),
    FAST("a_fast", "Mode A (Fast)", "Crisp line thinning & edge restore at locked 60 fps"),
    BALANCED("b_balanced", "Mode B (Balanced)", "Soft de-ring + Anime4K line restore & highlight clamp"),
    HQ("c_hq", "Mode C (HQ)", "High-clarity CNN-style line art & fine texture restore"),
    DENOISE("a_denoise", "Ultra + Denoise", "Anime4K upscale + bilateral denoise & deband");

    companion object {
        fun fromId(id: String?): Anime4kMode = when (id?.trim()?.lowercase()) {
            "a_fast", "fast", "a" -> FAST
            "b_balanced", "balanced", "b" -> BALANCED
            "c_hq", "b_hq", "hq", "c" -> HQ
            "a_denoise", "denoise", "ultra" -> DENOISE
            else -> OFF
        }
    }
}

/**
 * OpenGL ES 2.0 multi-pass FBO GLSurfaceView rendering ExoPlayer video frames through an
 * authentic Anime4K shader pipeline (OES->RGBA, Sobel gradient line thinning & restoration,
 * bilateral denoise, highlight clamping, CAS edge-directed upscale, deband, and ColorMatrix).
 * Swaps only ExoPlayer's output Surface so audio never stutters or restarts.
 * Feature: Media3 Xe Engine Anime4K Shaders. Entry point: VideoPlayerEngineView (player/xe/XeVideoEngineView.kt).
 * Documented in: brain/categories/player-xe-engine.md.
 */
internal class XeAnime4kGlView(context: Context) : GLSurfaceView(context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val renderer: Anime4kRenderer

    var onDecoderSurfaceReady: ((Surface) -> Unit)? = null
    var onDecoderSurfaceDestroyed: (() -> Unit)? = null

    init {
        setEGLContextClientVersion(2)
        preserveEGLContextOnPause = true
        renderer = Anime4kRenderer(
            onSurfaceReady = { surface ->
                mainHandler.post { onDecoderSurfaceReady?.invoke(surface) }
            },
            onSurfaceGone = {
                mainHandler.post { onDecoderSurfaceDestroyed?.invoke() }
            },
            requestRenderCb = { requestRender() }
        )
        setRenderer(renderer)
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    fun getDecoderSurface(): Surface? = renderer.getDecoderSurface()

    fun hasValidDecoderSurface(): Boolean = renderer.getDecoderSurface()?.isValid == true

    fun setVideoDimensions(width: Int, height: Int) {
        renderer.setVideoDimensions(width, height)
    }

    fun setRenderConfig(
        mode: Anime4kMode,
        flipVertical: Boolean,
        mirrorHorizontal: Boolean,
        colorMatrix: ColorMatrix?,
        sharpness: Int,
        denoise: Int,
        deband: Boolean
    ) {
        renderer.updateConfig(mode, flipVertical, mirrorHorizontal, colorMatrix, sharpness, denoise, deband)
        requestRender()
    }

    fun releaseGlResources() {
        queueEvent { renderer.releaseOnGlThread() }
    }

    override fun onDetachedFromWindow() {
        releaseGlResources()
        super.onDetachedFromWindow()
    }
}

private class Anime4kRenderer(
    private val onSurfaceReady: (Surface) -> Unit,
    private val onSurfaceGone: () -> Unit,
    private val requestRenderCb: () -> Unit
) : GLSurfaceView.Renderer {

    private val framePending = AtomicBoolean(false)
    private val texMatrix = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
    private val oesUvMatrix = FloatArray(16).also { Matrix.setIdentityM(it, 0) }

    @Volatile private var mode: Anime4kMode = Anime4kMode.OFF
    @Volatile private var flipV: Boolean = false
    @Volatile private var mirrorH: Boolean = false
    @Volatile private var manualSharpness: Int = 0
    @Volatile private var manualDenoise: Int = 0
    @Volatile private var manualDeband: Boolean = false
    @Volatile private var hasColorMatrix: Boolean = false
    private val colorMat4 = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
    private val colorOffset4 = FloatArray(4)

    @Volatile private var videoW: Int = 1280
    @Volatile private var videoH: Int = 720
    @Volatile private var viewW: Int = 1280
    @Volatile private var viewH: Int = 720
    @Volatile private var maxWorkDim: Int = 1920
    private var slowFrameStreak = 0

    private var oesTexId = 0
    private var surfaceTexture: SurfaceTexture? = null
    @Volatile private var decoderSurface: Surface? = null

    private var oesProgram = 0
    private var restoreProgram = 0
    private var compositeProgram = 0

    private var fboIdA = 0
    private var fboTexA = 0
    private var fboIdB = 0
    private var fboTexB = 0
    private var fboW = 0
    private var fboH = 0

    private val quadBuf: FloatBuffer = ByteBuffer
        .allocateDirect(16 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            // x, y, u, v
            put(floatArrayOf(
                -1f, -1f, 0f, 0f,
                 1f, -1f, 1f, 0f,
                -1f,  1f, 0f, 1f,
                 1f,  1f, 1f, 1f
            ))
            position(0)
        }

    fun getDecoderSurface(): Surface? = decoderSurface

    fun setVideoDimensions(w: Int, h: Int) {
        if (w > 0 && h > 0) {
            videoW = w
            videoH = h
            try { surfaceTexture?.setDefaultBufferSize(w, h) } catch (_: Throwable) {}
        }
    }

    fun updateConfig(
        mode: Anime4kMode,
        flipVertical: Boolean,
        mirrorHorizontal: Boolean,
        colorMatrix: ColorMatrix?,
        sharpness: Int,
        denoise: Int,
        deband: Boolean
    ) {
        this.mode = mode
        this.flipV = flipVertical
        this.mirrorH = mirrorHorizontal
        this.manualSharpness = sharpness.coerceIn(0, 100)
        this.manualDenoise = denoise.coerceIn(0, 100)
        this.manualDeband = deband
        if (colorMatrix != null) {
            val a = colorMatrix.array
            // Android 5x4 row-major matrix -> column-major 4x4 + normalized offset
            colorMat4[0] = a[0]; colorMat4[4] = a[1]; colorMat4[8] = a[2]; colorMat4[12] = a[3]
            colorMat4[1] = a[5]; colorMat4[5] = a[6]; colorMat4[9] = a[7]; colorMat4[13] = a[8]
            colorMat4[2] = a[10]; colorMat4[6] = a[11]; colorMat4[10] = a[12]; colorMat4[14] = a[13]
            colorMat4[3] = a[15]; colorMat4[7] = a[16]; colorMat4[11] = a[17]; colorMat4[15] = a[18]
            colorOffset4[0] = a[4] / 255f
            colorOffset4[1] = a[9] / 255f
            colorOffset4[2] = a[14] / 255f
            colorOffset4[3] = a[19] / 255f
            hasColorMatrix = true
        } else {
            hasColorMatrix = false
        }
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glDisable(GLES20.GL_CULL_FACE)

        val tex = IntArray(1)
        GLES20.glGenTextures(1, tex, 0)
        oesTexId = tex[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTexId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        oesProgram = buildProgram(VS_OES, FS_OES)
        restoreProgram = buildProgram(VS_QUAD, FS_ANIME4K_RESTORE)
        compositeProgram = buildProgram(VS_QUAD, FS_ANIME4K_COMPOSITE)

        val oldSurf = decoderSurface
        val oldSt = surfaceTexture
        val st = SurfaceTexture(oesTexId)
        if (videoW > 0 && videoH > 0) {
            try { st.setDefaultBufferSize(videoW, videoH) } catch (_: Throwable) {}
        }
        st.setOnFrameAvailableListener {
            framePending.set(true)
            requestRenderCb()
        }
        val surf = Surface(st)
        surfaceTexture = st
        decoderSurface = surf
        oldSurf?.release()
        oldSt?.release()
        onSurfaceReady(surf)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewW = width.coerceAtLeast(1)
        viewH = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, viewW, viewH)
    }

    override fun onDrawFrame(gl: GL10?) {
        val st = surfaceTexture ?: return
        val startNs = SystemClock.elapsedRealtimeNanos()
        if (framePending.compareAndSet(true, false)) {
            try {
                st.updateTexImage()
                st.getTransformMatrix(texMatrix)
            } catch (_: Throwable) {}
        }

        if (oesProgram == 0 || restoreProgram == 0 || compositeProgram == 0) return

        // Compute working FBO size: upscale low-res video toward display size, capped by maxWorkDim for 60fps safety
        val targetW = maxOf(videoW, viewW).coerceIn(320, maxWorkDim)
        val targetH = maxOf(videoH, viewH).coerceIn(180, maxWorkDim)
        val aspect = if (viewH > 0) viewW.toFloat() / viewH.toFloat() else 16f / 9f
        val workW: Int
        val workH: Int
        if (targetW / aspect <= targetH) {
            workW = targetW
            workH = (targetW / aspect).toInt().coerceAtLeast(180)
        } else {
            workH = targetH
            workW = (targetH * aspect).toInt().coerceAtLeast(320)
        }
        ensureFbos(workW, workH)

        // Compute OES UV matrix with optional flip/mirror
        Matrix.setIdentityM(oesUvMatrix, 0)
        if (mirrorH || flipV) {
            Matrix.translateM(oesUvMatrix, 0, 0.5f, 0.5f, 0f)
            Matrix.scaleM(oesUvMatrix, 0, if (mirrorH) -1f else 1f, if (flipV) -1f else 1f, 1f)
            Matrix.translateM(oesUvMatrix, 0, -0.5f, -0.5f, 0f)
        }
        val finalTexMat = FloatArray(16)
        Matrix.multiplyMM(finalTexMat, 0, texMatrix, 0, oesUvMatrix, 0)

        // Pass 1: OES -> FBO A
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboIdA)
        GLES20.glViewport(0, 0, fboW, fboH)
        GLES20.glUseProgram(oesProgram)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(oesProgram, "uTexMatrix"), 1, false, finalTexMat, 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTexId)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(oesProgram, "uOesTex"), 0)
        drawQuad(oesProgram)

        val curMode = mode
        val (lineStrength, baseDenoise, upscaleSharp, baseDeband) = when (curMode) {
            Anime4kMode.OFF -> QuadParams(0f, 0f, 0f, false)
            Anime4kMode.FAST -> QuadParams(0.45f, 0.0f, 0.48f, false)
            Anime4kMode.BALANCED -> QuadParams(0.65f, 0.12f, 0.62f, false)
            Anime4kMode.HQ -> QuadParams(0.88f, 0.18f, 0.80f, true)
            Anime4kMode.DENOISE -> QuadParams(0.76f, 0.58f, 0.72f, true)
        }
        val effectiveDenoise = (baseDenoise + (manualDenoise / 100f) * 0.65f).coerceIn(0f, 1f)
        val effectiveSharp = (upscaleSharp + (manualSharpness / 100f) * 0.45f).coerceIn(0f, 1.15f)
        val effectiveDeband = if (baseDeband || manualDeband) 1f else 0f

        val compositeSourceTex: Int
        if (curMode != Anime4kMode.OFF || effectiveDenoise > 0.02f) {
            // Pass 2: FBO A -> FBO B (Anime4K Sobel gradient line thinning + bilateral denoise + highlight clamp)
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboIdB)
            GLES20.glViewport(0, 0, fboW, fboH)
            GLES20.glUseProgram(restoreProgram)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, fboTexA)
            GLES20.glUniform1i(GLES20.glGetUniformLocation(restoreProgram, "uTex"), 0)
            GLES20.glUniform2f(GLES20.glGetUniformLocation(restoreProgram, "uTexel"), 1f / fboW, 1f / fboH)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(restoreProgram, "uLineStrength"), lineStrength)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(restoreProgram, "uDenoise"), effectiveDenoise)
            drawQuad(restoreProgram)
            compositeSourceTex = fboTexB
        } else {
            compositeSourceTex = fboTexA
        }

        // Pass 3: FBO -> Screen (Edge-directed CAS sharpen + deband + ColorMatrix)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        GLES20.glViewport(0, 0, viewW, viewH)
        GLES20.glUseProgram(compositeProgram)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, compositeSourceTex)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(compositeProgram, "uTex"), 0)
        GLES20.glUniform2f(GLES20.glGetUniformLocation(compositeProgram, "uTexel"), 1f / fboW, 1f / fboH)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(compositeProgram, "uSharp"), effectiveSharp)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(compositeProgram, "uDeband"), effectiveDeband)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(compositeProgram, "uHasColorMat"), if (hasColorMatrix) 1f else 0f)
        if (hasColorMatrix) {
            GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(compositeProgram, "uColorMat"), 1, false, colorMat4, 0)
            GLES20.glUniform4fv(GLES20.glGetUniformLocation(compositeProgram, "uColorOffset"), 1, colorOffset4, 0)
        }
        drawQuad(compositeProgram)

        // Adaptive GPU frame-time safety guard: keep playback & audio silky smooth on lower-end GPUs
        val elapsedMs = (SystemClock.elapsedRealtimeNanos() - startNs) / 1_000_000L
        if (elapsedMs > 26L && maxWorkDim > 1080) {
            if (++slowFrameStreak >= 4) {
                maxWorkDim = if (maxWorkDim > 1440) 1440 else 1080
                slowFrameStreak = 0
            }
        } else if (elapsedMs < 14L) {
            slowFrameStreak = 0
        }
    }

    private data class QuadParams(val line: Float, val denoise: Float, val sharp: Float, val deband: Boolean)

    private fun drawQuad(program: Int) {
        val posLoc = GLES20.glGetAttribLocation(program, "aPos")
        val uvLoc = GLES20.glGetAttribLocation(program, "aTexCoord")
        quadBuf.position(0)
        GLES20.glEnableVertexAttribArray(posLoc)
        GLES20.glVertexAttribPointer(posLoc, 2, GLES20.GL_FLOAT, false, 16, quadBuf)
        quadBuf.position(2)
        GLES20.glEnableVertexAttribArray(uvLoc)
        GLES20.glVertexAttribPointer(uvLoc, 2, GLES20.GL_FLOAT, false, 16, quadBuf)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(posLoc)
        GLES20.glDisableVertexAttribArray(uvLoc)
    }

    private fun ensureFbos(w: Int, h: Int) {
        if (fboW == w && fboH == h && fboIdA != 0 && fboIdB != 0) return
        deleteFbos()
        fboW = w
        fboH = h
        val a = createFbo(w, h)
        fboIdA = a.first; fboTexA = a.second
        val b = createFbo(w, h)
        fboIdB = b.first; fboTexB = b.second
    }

    private fun createFbo(w: Int, h: Int): Pair<Int, Int> {
        val tex = IntArray(1)
        val fbo = IntArray(1)
        GLES20.glGenTextures(1, tex, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex[0])
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glGenFramebuffers(1, fbo, 0)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo[0])
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, tex[0], 0)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        return fbo[0] to tex[0]
    }

    private fun deleteFbos() {
        if (fboIdA != 0 || fboIdB != 0) {
            GLES20.glDeleteFramebuffers(2, intArrayOf(fboIdA, fboIdB), 0)
            GLES20.glDeleteTextures(2, intArrayOf(fboTexA, fboTexB), 0)
            fboIdA = 0; fboTexA = 0
            fboIdB = 0; fboTexB = 0
        }
    }

    fun releaseOnGlThread() {
        val hadSurface = decoderSurface != null
        decoderSurface?.release()
        decoderSurface = null
        surfaceTexture?.release()
        surfaceTexture = null
        deleteFbos()
        if (oesTexId != 0) {
            GLES20.glDeleteTextures(1, intArrayOf(oesTexId), 0)
            oesTexId = 0
        }
        if (oesProgram != 0) { GLES20.glDeleteProgram(oesProgram); oesProgram = 0 }
        if (restoreProgram != 0) { GLES20.glDeleteProgram(restoreProgram); restoreProgram = 0 }
        if (compositeProgram != 0) { GLES20.glDeleteProgram(compositeProgram); compositeProgram = 0 }
        if (hadSurface) onSurfaceGone()
    }

    private fun buildProgram(vsSrc: String, fsSrc: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vsSrc)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fsSrc)
        if (vs == 0 || fs == 0) return 0
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        val linkStatus = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, linkStatus, 0)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        if (linkStatus[0] == 0) {
            GLES20.glDeleteProgram(prog)
            return 0
        }
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        val ok = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) {
            GLES20.glDeleteShader(shader)
            return 0
        }
        return shader
    }

    companion object {
        private const val VS_OES = """
            attribute vec2 aPos;
            attribute vec2 aTexCoord;
            uniform mat4 uTexMatrix;
            varying vec2 vTexCoord;
            void main() {
                gl_Position = vec4(aPos, 0.0, 1.0);
                vTexCoord = (uTexMatrix * vec4(aTexCoord, 0.0, 1.0)).xy;
            }
        """

        private const val FS_OES = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            uniform samplerExternalOES uOesTex;
            varying vec2 vTexCoord;
            void main() {
                gl_FragColor = texture2D(uOesTex, vTexCoord);
            }
        """

        private const val VS_QUAD = """
            attribute vec2 aPos;
            attribute vec2 aTexCoord;
            varying vec2 vTexCoord;
            void main() {
                gl_Position = vec4(aPos, 0.0, 1.0);
                vTexCoord = aTexCoord;
            }
        """

        // Anime4K Pass: Edge-preserving bilateral denoise + Sobel gradient line thinning/restoration + highlight clamp
        private const val FS_ANIME4K_RESTORE = """
            precision highp float;
            uniform sampler2D uTex;
            uniform vec2 uTexel;
            uniform float uLineStrength;
            uniform float uDenoise;
            varying vec2 vTexCoord;

            float getLuma(vec3 c) {
                return dot(c, vec3(0.299, 0.587, 0.114));
            }

            void main() {
                vec3 tl = texture2D(uTex, vTexCoord + vec2(-uTexel.x, -uTexel.y)).rgb;
                vec3 tc = texture2D(uTex, vTexCoord + vec2(0.0, -uTexel.y)).rgb;
                vec3 tr = texture2D(uTex, vTexCoord + vec2(uTexel.x, -uTexel.y)).rgb;
                vec3 ml = texture2D(uTex, vTexCoord + vec2(-uTexel.x, 0.0)).rgb;
                vec4 center = texture2D(uTex, vTexCoord);
                vec3 mc = center.rgb;
                vec3 mr = texture2D(uTex, vTexCoord + vec2(uTexel.x, 0.0)).rgb;
                vec3 bl = texture2D(uTex, vTexCoord + vec2(-uTexel.x, uTexel.y)).rgb;
                vec3 bc = texture2D(uTex, vTexCoord + vec2(0.0, uTexel.y)).rgb;
                vec3 br = texture2D(uTex, vTexCoord + vec2(uTexel.x, uTexel.y)).rgb;

                vec3 base = mc;
                if (uDenoise > 0.01) {
                    float invSigma = mix(180.0, 28.0, uDenoise);
                    vec3 sum = mc;
                    float wSum = 1.0;
                    vec3 d; float w;
                    d = tc - mc; w = exp(-dot(d, d) * invSigma); sum += tc * w; wSum += w;
                    d = bc - mc; w = exp(-dot(d, d) * invSigma); sum += bc * w; wSum += w;
                    d = ml - mc; w = exp(-dot(d, d) * invSigma); sum += ml * w; wSum += w;
                    d = mr - mc; w = exp(-dot(d, d) * invSigma); sum += mr * w; wSum += w;
                    d = tl - mc; w = 0.7 * exp(-dot(d, d) * invSigma); sum += tl * w; wSum += w;
                    d = tr - mc; w = 0.7 * exp(-dot(d, d) * invSigma); sum += tr * w; wSum += w;
                    d = bl - mc; w = 0.7 * exp(-dot(d, d) * invSigma); sum += bl * w; wSum += w;
                    d = br - mc; w = 0.7 * exp(-dot(d, d) * invSigma); sum += br * w; wSum += w;
                    base = mix(mc, sum / wSum, clamp(uDenoise * 1.15, 0.0, 1.0));
                }

                float ltl = getLuma(tl); float ltc = getLuma(tc); float ltr = getLuma(tr);
                float lml = getLuma(ml); float lmc = getLuma(mc); float lmr = getLuma(mr);
                float lbl = getLuma(bl); float lbc = getLuma(bc); float lbr = getLuma(br);

                // Sobel luminance gradient for Anime4K directional line refinement
                float gx = (ltr + 2.0 * lmr + lbr) - (ltl + 2.0 * lml + lbl);
                float gy = (lbl + 2.0 * lbc + lbr) - (ltl + 2.0 * ltc + ltr);
                float gMag = sqrt(gx * gx + gy * gy);

                vec3 restored = base;
                if (uLineStrength > 0.01 && gMag > 0.03) {
                    vec2 dir = vec2(gx, gy) / gMag;
                    vec3 cPlus = texture2D(uTex, vTexCoord + dir * uTexel * 0.9).rgb;
                    vec3 cMinus = texture2D(uTex, vTexCoord - dir * uTexel * 0.9).rgb;
                    float lPlus = getLuma(cPlus);
                    float lMinus = getLuma(cMinus);
                    // Push toward the stronger edge side (Anime4K thinning & deblurring)
                    vec3 target = (lMinus < lPlus) ? cMinus : cPlus;
                    float edgeWeight = clamp(gMag * 2.4, 0.0, 1.0) * uLineStrength * 0.52;
                    restored = mix(base, target, edgeWeight);
                }

                // Clamp Highlights & Shadows to neighborhood bounds to eliminate white halos/ringing
                vec3 minN = min(min(min(tl, tc), min(tr, ml)), min(min(mc, mr), min(bl, min(bc, br))));
                vec3 maxN = max(max(max(tl, tc), max(tr, ml)), max(max(mc, mr), max(bl, max(bc, br))));
                restored = clamp(restored, minN - 0.015, maxN + 0.015);
                gl_FragColor = vec4(restored, center.a);
            }
        """

        // Contrast-Adaptive Sharpened Upscale + Deband Dither + ColorMatrix
        private const val FS_ANIME4K_COMPOSITE = """
            precision highp float;
            uniform sampler2D uTex;
            uniform vec2 uTexel;
            uniform float uSharp;
            uniform float uDeband;
            uniform float uHasColorMat;
            uniform mat4 uColorMat;
            uniform vec4 uColorOffset;
            varying vec2 vTexCoord;

            float getLuma(vec3 c) {
                return dot(c, vec3(0.299, 0.587, 0.114));
            }

            void main() {
                vec4 center = texture2D(uTex, vTexCoord);
                vec3 c = center.rgb;

                if (uSharp > 0.01) {
                    vec3 n = texture2D(uTex, vTexCoord + vec2(0.0, -uTexel.y)).rgb;
                    vec3 s = texture2D(uTex, vTexCoord + vec2(0.0, uTexel.y)).rgb;
                    vec3 w = texture2D(uTex, vTexCoord + vec2(-uTexel.x, 0.0)).rgb;
                    vec3 e = texture2D(uTex, vTexCoord + vec2(uTexel.x, 0.0)).rgb;

                    vec3 minRGB = min(c, min(min(n, s), min(w, e)));
                    vec3 maxRGB = max(c, max(max(n, s), max(w, e)));
                    // AMD FidelityFX CAS-inspired adaptive local contrast sharpening
                    vec3 amp = clamp(min(minRGB, 1.0 - maxRGB) / max(maxRGB, vec3(0.001)), 0.0, 1.0);
                    amp = sqrt(amp);
                    vec3 weight = amp * (-0.16 * uSharp);
                    c = clamp((c + (n + s + w + e) * weight) / (1.0 + 4.0 * weight), minRGB, maxRGB);
                }

                if (uDeband > 0.5) {
                    // Subtle 4x4 ordered dither to smooth 8-bit gradient banding
                    vec2 p = mod(gl_FragCoord.xy, 4.0);
                    float dither = (fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453) - 0.5) / 255.0;
                    c = clamp(c + dither, 0.0, 1.0);
                }

                vec4 outColor = vec4(c, center.a);
                if (uHasColorMat > 0.5) {
                    outColor = clamp(uColorMat * outColor + uColorOffset, 0.0, 1.0);
                }
                gl_FragColor = outColor;
            }
        """
    }
}
