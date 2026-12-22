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
 * Supported GPU Anime4K quality modes for Viaura's Xe video engine.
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

internal data class XeGlOutputConfig(
    val mode: Anime4kMode = Anime4kMode.OFF,
    val flipVertical: Boolean = false,
    val mirrorHorizontal: Boolean = false,
    val colorMatrix: ColorMatrix? = null,
    val sharpness: Int = 0,
    val denoise: Int = 0,
    val deband: Boolean = false,
    val hdrKind: HdrTransferKind = HdrTransferKind.SDR,
    val toneMapCurve: HdrToneMapCurve = HdrToneMapCurve.OFF,
    val isBt2020: Boolean = false,
    val hdrPeakNits: Float = 1000f,
    val deinterlace: Boolean = false,
    val smoothMotion: Boolean = false,
    val weakDevice: Boolean = false
)

/**
 * OpenGL ES 2.0 multi-pass FBO GLSurfaceView rendering ExoPlayer video frames through Viaura's
 * Xe GPU pipeline: OES->RGBA, edge-adaptive deinterlacing, Anime4K restoration, HDR->SDR
 * tone mapping (BT.2390 / Mobius / Hable), CAS sharpen, multi-tap deband, ColorMatrix,
 * and VSync Smooth Motion frame blending.
 * Feature: Media3 Xe Engine Anime4K & Output Shaders. Entry point: VideoPlayerEngineView (player/xe/XeVideoEngineView.kt).
 * Documented in: brain/categories/player-xe-engine.md.
 */
internal class XeAnime4kGlView(context: Context) : GLSurfaceView(context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val renderer: Anime4kRenderer
    @Volatile private var continuousMode: Boolean = false
    @Volatile private var playbackActive: Boolean = false
    @Volatile private var smoothMotionConfig: Boolean = false

    var onDecoderSurfaceReady: ((Surface) -> Unit)? = null
    var onDecoderSurfaceDestroyed: (() -> Unit)? = null
    var onSmoothMotionActiveChanged: ((Boolean) -> Unit)? = null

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
            requestRenderCb = { requestRender() },
            onSmoothMotionThermalDrop = {
                mainHandler.post {
                    onSmoothMotionActiveChanged?.invoke(false)
                    updateRenderPacingMode()
                }
            }
        )
        setRenderer(renderer)
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    fun getDecoderSurface(): Surface? = renderer.getDecoderSurface()

    fun hasValidDecoderSurface(): Boolean = renderer.getDecoderSurface()?.isValid == true

    fun setVideoDimensions(width: Int, height: Int) {
        renderer.setVideoDimensions(width, height)
    }

    fun setPlaybackActive(playing: Boolean) {
        playbackActive = playing
        renderer.setPlaybackActive(playing)
        updateRenderPacingMode()
    }

    fun resetTemporalHistory() {
        renderer.resetTemporalHistory()
    }

    fun setRenderConfig(config: XeGlOutputConfig) {
        smoothMotionConfig = config.smoothMotion && !config.weakDevice
        renderer.updateConfig(config)
        updateRenderPacingMode()
        requestRender()
    }

    private fun updateRenderPacingMode() {
        val wantContinuous = smoothMotionConfig && playbackActive && !renderer.smoothMotionThrottled
        if (wantContinuous != continuousMode) {
            continuousMode = wantContinuous
            mainHandler.post {
                renderMode = if (wantContinuous) RENDERMODE_CONTINUOUSLY else RENDERMODE_WHEN_DIRTY
                onSmoothMotionActiveChanged?.invoke(wantContinuous)
                if (!wantContinuous) requestRender()
            }
        } else {
            mainHandler.post {
                onSmoothMotionActiveChanged?.invoke(wantContinuous)
            }
        }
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
    private val requestRenderCb: () -> Unit,
    private val onSmoothMotionThermalDrop: () -> Unit
) : GLSurfaceView.Renderer {

    private val framePending = AtomicBoolean(false)
    private val texMatrix = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
    private val oesUvMatrix = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
    private val finalTexMat = FloatArray(16)

    @Volatile private var cfg: XeGlOutputConfig = XeGlOutputConfig()
    @Volatile private var hasColorMatrix: Boolean = false
    private val colorMat4 = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
    private val colorOffset4 = FloatArray(4)

    @Volatile private var videoW: Int = 1280
    @Volatile private var videoH: Int = 720
    @Volatile private var viewW: Int = 1280
    @Volatile private var viewH: Int = 720
    @Volatile private var maxWorkDim: Int = 1920
    @Volatile private var playbackActive: Boolean = false
    @Volatile var smoothMotionThrottled: Boolean = false
        private set
    private var slowFrameStreak = 0
    private var smoothSlowStreak = 0

    private var oesTexId = 0
    private var surfaceTexture: SurfaceTexture? = null
    @Volatile private var decoderSurface: Surface? = null

    private var oesProgram = 0
    private var oesPosLoc = -1; private var oesUvLoc = -1; private var oesMatLoc = -1; private var oesTexLoc = -1

    private var restoreProgram = 0
    private var resPosLoc = -1; private var resUvLoc = -1; private var resTexLoc = -1; private var resTexelLoc = -1
    private var resLineLoc = -1; private var resDenoiseLoc = -1; private var resDeintLoc = -1
    private var resHdrKindLoc = -1; private var resToneLoc = -1; private var resBt2020Loc = -1; private var resPeakLoc = -1

    private var compositeProgram = 0
    private var compPosLoc = -1; private var compUvLoc = -1; private var compTexLoc = -1; private var compTexelLoc = -1
    private var compSharpLoc = -1; private var compDebandLoc = -1; private var compHasCmLoc = -1
    private var compCmLoc = -1; private var compOffLoc = -1

    private var smoothProgram = 0
    private var smPosLoc = -1; private var smUvLoc = -1; private var smPrevLoc = -1; private var smCurrLoc = -1; private var smBlendLoc = -1

    private var fboIdA = 0
    private var fboTexA = 0
    private var fboIdB = 0
    private var fboTexB = 0
    private var fboW = 0
    private var fboH = 0

    // Temporal FBOs allocated only when Smooth Motion is active
    private var fboIdPrev = 0
    private var fboTexPrev = 0
    private var fboIdCurr = 0
    private var fboTexCurr = 0
    private var smFboW = 0
    private var smFboH = 0
    @Volatile private var hasPrevFrame = false
    @Volatile private var hasCurrFrame = false
    private var currArrivalNs = 0L
    private var avgFrameIntervalNs = 41_666_667L // ~24fps default

    private val quadBuf: FloatBuffer = ByteBuffer
        .allocateDirect(16 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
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
            if (w != videoW || h != videoH) {
                resetTemporalHistory()
                smoothMotionThrottled = false
                smoothSlowStreak = 0
            }
            videoW = w
            videoH = h
            try { surfaceTexture?.setDefaultBufferSize(w, h) } catch (_: Throwable) {}
        }
    }

    fun setPlaybackActive(playing: Boolean) {
        playbackActive = playing
        if (!playing) {
            hasPrevFrame = false
        } else {
            currArrivalNs = SystemClock.elapsedRealtimeNanos()
        }
    }

    fun resetTemporalHistory() {
        hasPrevFrame = false
        hasCurrFrame = false
        currArrivalNs = 0L
    }

    fun updateConfig(newCfg: XeGlOutputConfig) {
        val clamped = newCfg.copy(
            sharpness = newCfg.sharpness.coerceIn(0, 100),
            denoise = newCfg.denoise.coerceIn(0, 100),
            hdrPeakNits = newCfg.hdrPeakNits.coerceIn(200f, 10000f)
        )
        if (!clamped.smoothMotion || clamped.weakDevice) {
            smoothMotionThrottled = false
            smoothSlowStreak = 0
            hasPrevFrame = false
        }
        this.cfg = clamped
        val cm = clamped.colorMatrix
        if (cm != null) {
            val a = cm.array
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

        oesProgram = buildProgram(XeGlShaderPrograms.VS_OES, XeGlShaderPrograms.FS_OES)
        if (oesProgram != 0) {
            oesPosLoc = GLES20.glGetAttribLocation(oesProgram, "aPos")
            oesUvLoc = GLES20.glGetAttribLocation(oesProgram, "aTexCoord")
            oesMatLoc = GLES20.glGetUniformLocation(oesProgram, "uTexMatrix")
            oesTexLoc = GLES20.glGetUniformLocation(oesProgram, "uOesTex")
        }
        compositeProgram = buildProgram(XeGlShaderPrograms.VS_QUAD, XeGlShaderPrograms.FS_ANIME4K_COMPOSITE)
        if (compositeProgram != 0) {
            compPosLoc = GLES20.glGetAttribLocation(compositeProgram, "aPos")
            compUvLoc = GLES20.glGetAttribLocation(compositeProgram, "aTexCoord")
            compTexLoc = GLES20.glGetUniformLocation(compositeProgram, "uTex")
            compTexelLoc = GLES20.glGetUniformLocation(compositeProgram, "uTexel")
            compSharpLoc = GLES20.glGetUniformLocation(compositeProgram, "uSharp")
            compDebandLoc = GLES20.glGetUniformLocation(compositeProgram, "uDeband")
            compHasCmLoc = GLES20.glGetUniformLocation(compositeProgram, "uHasColorMat")
            compCmLoc = GLES20.glGetUniformLocation(compositeProgram, "uColorMat")
            compOffLoc = GLES20.glGetUniformLocation(compositeProgram, "uColorOffset")
        }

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
        resetTemporalHistory()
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
        val newFrameArrived = framePending.compareAndSet(true, false)
        if (newFrameArrived) {
            try {
                st.updateTexImage()
                st.getTransformMatrix(texMatrix)
            } catch (_: Throwable) {}
        }

        if (oesProgram == 0 || compositeProgram == 0) return

        val c = cfg
        val wantSmoothNow = c.smoothMotion && !c.weakDevice && !smoothMotionThrottled && playbackActive
        if (wantSmoothNow && smoothProgram == 0) {
            smoothProgram = buildProgram(XeGlShaderPrograms.VS_QUAD, XeGlShaderPrograms.FS_SMOOTH_MOTION)
            if (smoothProgram != 0) {
                smPosLoc = GLES20.glGetAttribLocation(smoothProgram, "aPos")
                smUvLoc = GLES20.glGetAttribLocation(smoothProgram, "aTexCoord")
                smPrevLoc = GLES20.glGetUniformLocation(smoothProgram, "uPrevTex")
                smCurrLoc = GLES20.glGetUniformLocation(smoothProgram, "uCurrTex")
                smBlendLoc = GLES20.glGetUniformLocation(smoothProgram, "uBlend")
            }
        }
        val useSmoothMotion = wantSmoothNow && smoothProgram != 0
        val (workW, workH) = computeWorkingSize()
        ensureFbos(workW, workH)
        if (useSmoothMotion) {
            ensureSmoothFbos(viewW, viewH)
        } else {
            deleteSmoothFbos()
        }

        if (!useSmoothMotion || newFrameArrived || !hasCurrFrame) {
            if (useSmoothMotion && hasCurrFrame && newFrameArrived) {
                val tmpId = fboIdPrev; val tmpTex = fboTexPrev
                fboIdPrev = fboIdCurr; fboTexPrev = fboTexCurr
                fboIdCurr = tmpId; fboTexCurr = tmpTex
                hasPrevFrame = true
                if (currArrivalNs > 0L) {
                    val delta = (startNs - currArrivalNs).coerceIn(14_000_000L, 90_000_000L)
                    avgFrameIntervalNs = ((avgFrameIntervalNs * 3L) + delta) / 4L
                }
            }
            if (newFrameArrived || currArrivalNs == 0L) {
                currArrivalNs = startNs
            }

            renderBasePasses(c)

            val targetFbo = if (useSmoothMotion) fboIdCurr else 0
            val targetW = viewW
            val targetH = viewH
            val compSourceTex = if (needsRestorePass(c)) fboTexB else fboTexA
            renderCompositePass(c, compSourceTex, targetFbo, targetW, targetH)
            if (useSmoothMotion) hasCurrFrame = true
        }

        if (useSmoothMotion && hasCurrFrame) {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            GLES20.glViewport(0, 0, viewW, viewH)
            GLES20.glUseProgram(smoothProgram)
            val prevTex = if (hasPrevFrame) fboTexPrev else fboTexCurr
            val denom = avgFrameIntervalNs.coerceAtLeast(16_000_000L).toFloat()
            val blend = if (hasPrevFrame) ((startNs - currArrivalNs).toFloat() / denom).coerceIn(0f, 1f) else 1f
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, prevTex)
            GLES20.glUniform1i(smPrevLoc, 0)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, fboTexCurr)
            GLES20.glUniform1i(smCurrLoc, 1)
            GLES20.glUniform1f(smBlendLoc, blend)
            drawQuad(smPosLoc, smUvLoc)
        }

        val elapsedMs = (SystemClock.elapsedRealtimeNanos() - startNs) / 1_000_000L
        if (elapsedMs > 26L && maxWorkDim > 1080) {
            if (++slowFrameStreak >= 4) {
                maxWorkDim = if (maxWorkDim > 1440) 1440 else 1080
                slowFrameStreak = 0
            }
        } else if (elapsedMs < 14L) {
            slowFrameStreak = 0
        }

        if (useSmoothMotion && elapsedMs > 24L) {
            if (++smoothSlowStreak >= 10) {
                smoothMotionThrottled = true
                smoothSlowStreak = 0
                onSmoothMotionThermalDrop()
            }
        } else if (elapsedMs < 14L) {
            smoothSlowStreak = 0
        }
    }

    private fun computeWorkingSize(): Pair<Int, Int> {
        val targetW = maxOf(videoW, viewW).coerceIn(320, maxWorkDim)
        val targetH = maxOf(videoH, viewH).coerceIn(180, maxWorkDim)
        val aspect = if (viewH > 0) viewW.toFloat() / viewH.toFloat() else 16f / 9f
        return if (targetW / aspect <= targetH) {
            targetW to (targetW / aspect).toInt().coerceAtLeast(180)
        } else {
            (targetH * aspect).toInt().coerceAtLeast(320) to targetH
        }
    }

    private fun needsRestorePass(c: XeGlOutputConfig): Boolean {
        val (_, baseDenoise, _) = anime4kParams(c.mode)
        val effDenoise = (baseDenoise + (c.denoise / 100f) * 0.65f).coerceIn(0f, 1f)
        val toneActive = c.hdrKind != HdrTransferKind.SDR && c.toneMapCurve != HdrToneMapCurve.OFF
        return c.mode != Anime4kMode.OFF || effDenoise > 0.02f || c.deinterlace || toneActive
    }

    private fun renderBasePasses(c: XeGlOutputConfig) {
        Matrix.setIdentityM(oesUvMatrix, 0)
        if (c.mirrorHorizontal || c.flipVertical) {
            Matrix.translateM(oesUvMatrix, 0, 0.5f, 0.5f, 0f)
            Matrix.scaleM(oesUvMatrix, 0, if (c.mirrorHorizontal) -1f else 1f, if (c.flipVertical) -1f else 1f, 1f)
            Matrix.translateM(oesUvMatrix, 0, -0.5f, -0.5f, 0f)
        }
        Matrix.multiplyMM(finalTexMat, 0, texMatrix, 0, oesUvMatrix, 0)

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboIdA)
        GLES20.glViewport(0, 0, fboW, fboH)
        GLES20.glUseProgram(oesProgram)
        GLES20.glUniformMatrix4fv(oesMatLoc, 1, false, finalTexMat, 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTexId)
        GLES20.glUniform1i(oesTexLoc, 0)
        drawQuad(oesPosLoc, oesUvLoc)

        if (needsRestorePass(c)) {
            if (restoreProgram == 0) {
                restoreProgram = buildProgram(XeGlShaderPrograms.VS_QUAD, XeGlShaderPrograms.FS_ANIME4K_RESTORE)
                if (restoreProgram != 0) {
                    resPosLoc = GLES20.glGetAttribLocation(restoreProgram, "aPos")
                    resUvLoc = GLES20.glGetAttribLocation(restoreProgram, "aTexCoord")
                    resTexLoc = GLES20.glGetUniformLocation(restoreProgram, "uTex")
                    resTexelLoc = GLES20.glGetUniformLocation(restoreProgram, "uTexel")
                    resLineLoc = GLES20.glGetUniformLocation(restoreProgram, "uLineStrength")
                    resDenoiseLoc = GLES20.glGetUniformLocation(restoreProgram, "uDenoise")
                    resDeintLoc = GLES20.glGetUniformLocation(restoreProgram, "uDeinterlace")
                    resHdrKindLoc = GLES20.glGetUniformLocation(restoreProgram, "uHdrKind")
                    resToneLoc = GLES20.glGetUniformLocation(restoreProgram, "uToneMapMode")
                    resBt2020Loc = GLES20.glGetUniformLocation(restoreProgram, "uIsBt2020")
                    resPeakLoc = GLES20.glGetUniformLocation(restoreProgram, "uHdrPeakNits")
                }
            }
            if (restoreProgram == 0) return
            val (lineStrength, baseDenoise, _) = anime4kParams(c.mode)
            val effDenoise = (baseDenoise + (c.denoise / 100f) * 0.65f).coerceIn(0f, 1f)
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboIdB)
            GLES20.glViewport(0, 0, fboW, fboH)
            GLES20.glUseProgram(restoreProgram)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, fboTexA)
            GLES20.glUniform1i(resTexLoc, 0)
            GLES20.glUniform2f(resTexelLoc, 1f / fboW, 1f / fboH)
            GLES20.glUniform1f(resLineLoc, lineStrength)
            GLES20.glUniform1f(resDenoiseLoc, effDenoise)
            GLES20.glUniform1f(resDeintLoc, if (c.deinterlace) 1f else 0f)
            GLES20.glUniform1f(resHdrKindLoc, c.hdrKind.code.toFloat())
            GLES20.glUniform1f(resToneLoc, c.toneMapCurve.shaderCode.toFloat())
            GLES20.glUniform1f(resBt2020Loc, if (c.isBt2020) 1f else 0f)
            GLES20.glUniform1f(resPeakLoc, c.hdrPeakNits)
            drawQuad(resPosLoc, resUvLoc)
        }
    }

    private fun renderCompositePass(c: XeGlOutputConfig, sourceTex: Int, targetFbo: Int, outW: Int, outH: Int) {
        val (_, _, baseSharp, baseDeband) = anime4kParams(c.mode)
        val effSharp = (baseSharp + (c.sharpness / 100f) * 0.45f).coerceIn(0f, 1.15f)
        val effDeband = if (baseDeband || c.deband) 1f else 0f

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, targetFbo)
        GLES20.glViewport(0, 0, outW, outH)
        GLES20.glUseProgram(compositeProgram)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, sourceTex)
        GLES20.glUniform1i(compTexLoc, 0)
        GLES20.glUniform2f(compTexelLoc, 1f / fboW, 1f / fboH)
        GLES20.glUniform1f(compSharpLoc, effSharp)
        GLES20.glUniform1f(compDebandLoc, effDeband)
        GLES20.glUniform1f(compHasCmLoc, if (hasColorMatrix) 1f else 0f)
        if (hasColorMatrix) {
            GLES20.glUniformMatrix4fv(compCmLoc, 1, false, colorMat4, 0)
            GLES20.glUniform4fv(compOffLoc, 1, colorOffset4, 0)
        }
        drawQuad(compPosLoc, compUvLoc)
    }

    private fun anime4kParams(mode: Anime4kMode): QuadParams = when (mode) {
        Anime4kMode.OFF -> QuadParams(0f, 0f, 0f, false)
        Anime4kMode.FAST -> QuadParams(0.45f, 0.0f, 0.48f, false)
        Anime4kMode.BALANCED -> QuadParams(0.65f, 0.12f, 0.62f, false)
        Anime4kMode.HQ -> QuadParams(0.88f, 0.18f, 0.80f, true)
        Anime4kMode.DENOISE -> QuadParams(0.76f, 0.58f, 0.72f, true)
    }

    private data class QuadParams(val line: Float, val denoise: Float, val sharp: Float, val deband: Boolean)

    private fun drawQuad(posLoc: Int, uvLoc: Int) {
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
        fboW = w; fboH = h
        val a = createFbo(w, h); fboIdA = a.first; fboTexA = a.second
        val b = createFbo(w, h); fboIdB = b.first; fboTexB = b.second
    }

    private fun ensureSmoothFbos(w: Int, h: Int) {
        if (smFboW == w && smFboH == h && fboIdPrev != 0 && fboIdCurr != 0) return
        deleteSmoothFbos()
        smFboW = w; smFboH = h
        val p = createFbo(w, h); fboIdPrev = p.first; fboTexPrev = p.second
        val c = createFbo(w, h); fboIdCurr = c.first; fboTexCurr = c.second
        hasPrevFrame = false
        hasCurrFrame = false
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
            fboW = 0; fboH = 0
        }
    }

    private fun deleteSmoothFbos() {
        if (fboIdPrev != 0 || fboIdCurr != 0) {
            GLES20.glDeleteFramebuffers(2, intArrayOf(fboIdPrev, fboIdCurr), 0)
            GLES20.glDeleteTextures(2, intArrayOf(fboTexPrev, fboTexCurr), 0)
            fboIdPrev = 0; fboTexPrev = 0
            fboIdCurr = 0; fboTexCurr = 0
            smFboW = 0; smFboH = 0
            hasPrevFrame = false
            hasCurrFrame = false
        }
    }

    fun releaseOnGlThread() {
        val hadSurface = decoderSurface != null
        decoderSurface?.release()
        decoderSurface = null
        surfaceTexture?.release()
        surfaceTexture = null
        deleteFbos()
        deleteSmoothFbos()
        if (oesTexId != 0) {
            GLES20.glDeleteTextures(1, intArrayOf(oesTexId), 0)
            oesTexId = 0
        }
        if (oesProgram != 0) { GLES20.glDeleteProgram(oesProgram); oesProgram = 0 }
        if (restoreProgram != 0) { GLES20.glDeleteProgram(restoreProgram); restoreProgram = 0 }
        if (compositeProgram != 0) { GLES20.glDeleteProgram(compositeProgram); compositeProgram = 0 }
        if (smoothProgram != 0) { GLES20.glDeleteProgram(smoothProgram); smoothProgram = 0 }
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
}
