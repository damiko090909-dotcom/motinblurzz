package com.motionfx.studio

import android.content.ContentValues
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.Matrix
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.Surface
import android.widget.Button
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.max
import kotlin.math.min

class MainActivity : AppCompatActivity() {

    private var selectedVideoUri: Uri? = null
    private var isRussian = true
    private var isProcessing = false

    private lateinit var tvTitle: TextView
    private lateinit var btnLang: Button
    private lateinit var videoPreview: VideoView
    private lateinit var btnSelect: Button
    private lateinit var tvBlurLabel: TextView
    private lateinit var tvBlurVal: TextView
    private lateinit var seekBlur: SeekBar
    private lateinit var tvSpeedLabel: TextView
    private lateinit var tvSpeedVal: TextView
    private lateinit var seekSpeed: SeekBar
    private lateinit var tvFpsLabel: TextView
    private lateinit var tvFpsVal: TextView
    private lateinit var seekFps: SeekBar
    private lateinit var switchFace: Switch
    private lateinit var tvZoomLabel: TextView
    private lateinit var tvZoomVal: TextView
    private lateinit var seekZoom: SeekBar
    private lateinit var btnRender: Button
    private lateinit var progressBar: ProgressBar
    private lateinit var tvStatus: TextView

    private val pickVideoLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            selectedVideoUri = uri
            videoPreview.setVideoURI(uri)
            videoPreview.setOnPreparedListener { mp ->
                mp.isLooping = true
                videoPreview.start()
            }
            tvStatus.text = if (isRussian) "Видео загружено. Настройте эффекты." else "Video loaded. Adjust effects."
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupUI()
    }

    private fun setupUI() {
        val root = android.widget.ScrollView(this).apply {
            setBackgroundColor(0xFF0F0F13.toInt())
        }
        val container = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(40, 40, 40, 60)
        }

        val header = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        tvTitle = TextView(this).apply {
            text = "MotionFX Studio Pro"
            textSize = 22f
            setTextColor(0xFFA29BFE.toInt())
            layoutParams = android.widget.LinearLayout.LayoutParams(0, -2, 1f)
        }
        btnLang = Button(this).apply {
            text = "EN / RU"
            setBackgroundColor(0xFF1A1A24.toInt())
            setTextColor(0xFFFFFFFF.toInt())
            setOnClickListener {
                isRussian = !isRussian
                updateTexts()
            }
        }
        header.addView(tvTitle)
        header.addView(btnLang)
        container.addView(header)

        videoPreview = VideoView(this).apply {
            layoutParams = android.widget.LinearLayout.LayoutParams(-1, 550).apply {
                topMargin = 24
                bottomMargin = 24
            }
        }
        container.addView(videoPreview)

        btnSelect = Button(this).apply {
            setBackgroundColor(0xFF6C5CE7.toInt())
            setTextColor(0xFFFFFFFF.toInt())
            setOnClickListener {
                if (!isProcessing) pickVideoLauncher.launch("video/*")
            }
        }
        container.addView(btnSelect)

        // Motion Blur
        tvBlurLabel = makeLabel()
        tvBlurVal = makeValue("50%")
        seekBlur = SeekBar(this).apply {
            max = 90
            progress = 50
            setOnSeekBarChangeListener(simpleSeek { tvBlurVal.text = "$it%" })
        }
        container.addView(makeRow(tvBlurLabel, tvBlurVal))
        container.addView(seekBlur)

        // Slow-Mo
        tvSpeedLabel = makeLabel()
        tvSpeedVal = makeValue("0.5x")
        seekSpeed = SeekBar(this).apply {
            max = 75
            progress = 25 // 0.25 + 0.25 = 0.50x
            setOnSeekBarChangeListener(simpleSeek {
                val spd = 0.25f + (it / 100f)
                tvSpeedVal.text = String.format("%.2fx", spd)
            })
        }
        container.addView(makeRow(tvSpeedLabel, tvSpeedVal))
        container.addView(seekSpeed)

        // FPS Boost
        tvFpsLabel = makeLabel()
        tvFpsVal = makeValue("60 FPS")
        seekFps = SeekBar(this).apply {
            max = 2
            progress = 1 // 0=30, 1=60, 2=120
            setOnSeekBarChangeListener(simpleSeek {
                val fps = when (it) { 0 -> 30; 1 -> 60; else -> 120 }
                tvFpsVal.text = "$fps FPS"
            })
        }
        container.addView(makeRow(tvFpsLabel, tvFpsVal))
        container.addView(seekFps)

        // Face Tracking
        switchFace = Switch(this).apply {
            setTextColor(0xFFFFFFFF.toInt())
            textSize = 16f
            setPadding(0, 30, 0, 15)
            isChecked = true
        }
        container.addView(switchFace)

        // Zoom
        tvZoomLabel = makeLabel()
        tvZoomVal = makeValue("1.6x")
        seekZoom = SeekBar(this).apply {
            max = 15
            progress = 6 // 1.0 + 0.6 = 1.6x
            setOnSeekBarChangeListener(simpleSeek {
                val z = 1.0f + (it / 10f)
                tvZoomVal.text = String.format("%.1fx", z)
            })
        }
        container.addView(makeRow(tvZoomLabel, tvZoomVal))
        container.addView(seekZoom)

        // Render Button
        btnRender = Button(this).apply {
            setBackgroundColor(0xFF00B894.toInt())
            setTextColor(0xFFFFFFFF.toInt())
            layoutParams = android.widget.LinearLayout.LayoutParams(-1, -2).apply { topMargin = 35 }
            setOnClickListener { startExport() }
        }
        container.addView(btnRender)

        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            layoutParams = android.widget.LinearLayout.LayoutParams(-1, -2).apply { topMargin = 20 }
        }
        container.addView(progressBar)

        tvStatus = TextView(this).apply {
            setTextColor(0xFFA29BFE.toInt())
            textSize = 14f
            setPadding(0, 16, 0, 0)
        }
        container.addView(tvStatus)

        root.addView(container)
        setContentView(root)
        updateTexts()
    }

    private fun makeLabel() = TextView(this).apply {
        setTextColor(0xFFFFFFFF.toInt())
        textSize = 15f
    }

    private fun makeValue(init: String) = TextView(this).apply {
        text = init
        setTextColor(0xFFA29BFE.toInt())
        textSize = 15f
    }

    private fun makeRow(left: TextView, right: TextView) = android.widget.LinearLayout(this).apply {
        orientation = android.widget.LinearLayout.HORIZONTAL
        setPadding(0, 24, 0, 8)
        left.layoutParams = android.widget.LinearLayout.LayoutParams(0, -2, 1f)
        addView(left)
        addView(right)
    }

    private fun simpleSeek(onChange: (Int) -> Unit) = object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) = onChange(p)
        override fun onStartTrackingTouch(s: SeekBar?) {}
        override fun onStopTrackingTouch(s: SeekBar?) {}
    }

    private fun updateTexts() {
        btnSelect.text = if (isRussian) "Выбрать видео из галереи" else "Select Video from Gallery"
        tvBlurLabel.text = if (isRussian) "Motion Blur (Размытие)" else "Motion Blur Strength"
        tvSpeedLabel.text = if (isRussian) "Плавное замедление" else "Smooth Slow-Mo"
        tvFpsLabel.text = if (isRussian) "Увеличение FPS" else "FPS Boost"
        switchFace.text = if (isRussian) "Авто-фокус и слежение за лицом" else "Auto-Focus & Face Tracking"
        tvZoomLabel.text = if (isRussian) "Приближение лица (Зум)" else "Face Zoom Level"
        btnRender.text = if (isRussian) "Обработать и сохранить MP4" else "Render & Save MP4"
    }

    private fun startExport() {
        val uri = selectedVideoUri
        if (uri == null) {
            Toast.makeText(this, if (isRussian) "Сначала выберите видео" else "Select a video first", Toast.LENGTH_SHORT).show()
            return
        }
        if (isProcessing) return
        isProcessing = true
        btnRender.isEnabled = false
        progressBar.progress = 0

        val blurStrength = seekBlur.progress / 100f
        val speed = 0.25f + (seekSpeed.progress / 100f)
        val targetFps = when (seekFps.progress) { 0 -> 30; 1 -> 60; else -> 120 }
        val trackFace = switchFace.isChecked
        val zoomFactor = if (trackFace) (1.0f + seekZoom.progress / 10f) else 1.0f

        Thread {
            try {
                val outFile = File(cacheDir, "motionfx_out_${System.currentTimeMillis()}.mp4")
                processVideoPipeline(uri, outFile, blurStrength, speed, targetFps, trackFace, zoomFactor)
                saveToGallery(outFile)
                outFile.delete()

                runOnUiThread {
                    progressBar.progress = 100
                    tvStatus.text = if (isRussian) "Готово! Видео со звуком и эффектами сохранено в Галерею." else "Done! Video with audio & FX saved to Gallery."
                    btnRender.isEnabled = true
                    isProcessing = false
                }
            } catch (e: Exception) {
                e.printStackTrace()
                runOnUiThread {
                    tvStatus.text = "Error: ${e.localizedMessage}"
                    btnRender.isEnabled = true
                    isProcessing = false
                }
            }
        }.start()
    }

    private fun processVideoPipeline(
        inputUri: Uri,
        outputFile: File,
        blurStrength: Float,
        speed: Float,
        targetFps: Int,
        trackFace: Boolean,
        zoomFactor: Float
    ) {
        updateStatus(if (isRussian) "Анализ видео и поиск лица..." else "Analyzing video & detecting face...", 5)

        val retriever = MediaMetadataRetriever()
        retriever.setDataSource(this, inputUri)
        val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 3000L
        val rawW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 720
        val rawH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 1280
        val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0

        val width = if (rotation == 90 || rotation == 270) rawH else rawW
        val height = if (rotation == 90 || rotation == 270) rawW else rawH
        // Ensure even dimensions for H.264 encoder
        val outW = (width / 2) * 2
        val outH = (height / 2) * 2

        // 1. Pre-scan face positions using ML Kit
        val facePoints = mutableListOf<Pair<Float, Float>>()
        val sampleStepMs = 250L
        val steps = max(1, (durationMs / sampleStepMs).toInt())

        if (trackFace) {
            val opts = FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .build()
            val detector = FaceDetection.getClient(opts)

            var lastX = 0.5f
            var lastY = 0.4f
            for (i in 0..steps) {
                val timeUs = min(durationMs * 1000L, i * sampleStepMs * 1000L)
                val bmp = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                if (bmp != null) {
                    try {
                        val img = InputImage.fromBitmap(bmp, 0)
                        val faces = Tasks.await(detector.process(img))
                        if (faces.isNotEmpty()) {
                            val box = faces[0].boundingBox
                            lastX = box.centerX().toFloat() / bmp.width.toFloat()
                            lastY = box.centerY().toFloat() / bmp.height.toFloat()
                        }
                    } catch (_: Exception) {}
                    bmp.recycle()
                }
                facePoints.add(Pair(lastX, lastY))
                val pct = 5 + ((i.toFloat() / steps) * 20).toInt()
                updateStatus(if (isRussian) "Трекинг лица: $pct%" else "Face tracking: $pct%", pct)
            }
            detector.close()
        }

        // 2. Setup MediaExtractor for Video + Audio
        val videoExtractor = MediaExtractor()
        videoExtractor.setDataSource(this, inputUri, null)
        var videoTrackIndex = -1
        var audioTrackIndex = -1
        var inputVideoFormat: MediaFormat? = null
        var inputAudioFormat: MediaFormat? = null

        for (i in 0 until videoExtractor.trackCount) {
            val fmt = videoExtractor.getTrackFormat(i)
            val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
            if (mime.startsWith("video/") && videoTrackIndex == -1) {
                videoTrackIndex = i
                inputVideoFormat = fmt
            } else if (mime.startsWith("audio/") && audioTrackIndex == -1) {
                audioTrackIndex = i
                inputAudioFormat = fmt
            }
        }

        videoExtractor.selectTrack(videoTrackIndex)

        // 3. Setup H.264 Video Encoder
        val encodeFps = min(60, targetFps)
        val outFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, outW, outH).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, 8_000_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, encodeFps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }

        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        encoder.configure(outFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val inputSurface = encoder.createInputSurface()
        encoder.start()

        val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var muxerVideoTrack = -1
        var muxerAudioTrack = -1
        var muxerStarted = false

        // Keep original audio track (at 1.0x speed, or trimmed/stretched cleanly)
        val audioExtractor = MediaExtractor()
        if (audioTrackIndex != -1 && inputAudioFormat != null) {
            audioExtractor.setDataSource(this, inputUri, null)
            audioExtractor.selectTrack(audioTrackIndex)
        }

        // 4. OpenGL ES Renderer with Motion Blur Accumulation & Smooth Face Camera
        val glRenderer = BlurZoomRenderer(inputSurface, outW, outH)
        val decoder = MediaCodec.createDecoderByType(inputVideoFormat!!.getString(MediaFormat.KEY_MIME)!!)
        decoder.configure(inputVideoFormat, glRenderer.decoderSurface, null, 0)
        decoder.start()

        val bufferInfo = MediaCodec.BufferInfo()
        val encBufferInfo = MediaCodec.BufferInfo()
        var inputDone = false
        var outputDone = false

        var camX = 0.5f
        var camY = 0.4f
        val frameDurationUs = 1_000_000L / encodeFps
        var nextOutPtsUs = 0L
        var lastDecodedPtsUs = -1L

        while (!outputDone) {
            if (!inputDone) {
                val inIdx = decoder.dequeueInputBuffer(10_000)
                if (inIdx >= 0) {
                    val buf = decoder.getInputBuffer(inIdx)!!
                    val sampleSize = videoExtractor.readSampleData(buf, 0)
                    if (sampleSize < 0) {
                        decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        val pts = videoExtractor.sampleTime
                        decoder.queueInputBuffer(inIdx, 0, sampleSize, pts, 0)
                        videoExtractor.advance()
                    }
                }
            }

            val outIdx = decoder.dequeueOutputBuffer(bufferInfo, 10_000)
            if (outIdx >= 0) {
                val doRender = bufferInfo.size != 0
                val srcPtsUs = bufferInfo.presentationTimeUs
                decoder.releaseOutputBuffer(outIdx, doRender)

                if (doRender) {
                    glRenderer.awaitNewImage()
                    val scaledPtsUs = (srcPtsUs / speed).toLong()

                    // Interpolate / duplicate frames for Slow-Mo & FPS boost with Motion Blur blending
                    if (lastDecodedPtsUs < 0) lastDecodedPtsUs = scaledPtsUs
                    val stepsToRender = max(1, ((scaledPtsUs - nextOutPtsUs) / frameDurationUs).toInt() + 1)
                    val clampedSteps = min(stepsToRender, 8)

                    for (s in 0 until clampedSteps) {
                        val progressRatio = min(1f, srcPtsUs.toFloat() / max(1L, durationMs * 1000L))
                        val pct = 25 + (progressRatio * 70).toInt()
                        updateStatus(if (isRussian) "Рендеринг эффектов: $pct%" else "Rendering FX: $pct%", pct)

                        if (trackFace && facePoints.isNotEmpty()) {
                            val idx = min(facePoints.size - 1, ((srcPtsUs / 1000L) / sampleStepMs).toInt())
                            val target = facePoints[idx]
                            camX += (target.first - camX) * 0.12f
                            camY += (target.second - camY) * 0.12f
                        } else {
                            camX = 0.5f
                            camY = 0.5f
                        }

                        glRenderer.drawFrame(blurStrength, camX, camY, zoomFactor)
                        glRenderer.setPresentationTime(nextOutPtsUs * 1000L)
                        glRenderer.swapBuffers()
                        nextOutPtsUs += frameDurationUs

                        drainEncoder(encoder, encBufferInfo, muxer, { vt ->
                            muxerVideoTrack = vt
                            if (audioTrackIndex != -1 && inputAudioFormat != null && muxerAudioTrack == -1) {
                                muxerAudioTrack = muxer.addTrack(inputAudioFormat)
                            }
                            if (!muxerStarted) {
                                muxer.start()
                                muxerStarted = true
                            }
                        }, { muxerVideoTrack }, false)
                    }
                    lastDecodedPtsUs = scaled
