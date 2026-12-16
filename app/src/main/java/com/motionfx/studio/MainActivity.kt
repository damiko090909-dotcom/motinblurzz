package com.motionfx.studio

import android.content.ContentValues
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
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
        val root = android.widget.ScrollView(this).apply { setBackgroundColor(0xFF0F0F13.toInt()) }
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
            setOnClickListener { isRussian = !isRussian; updateTexts() }
        }
        header.addView(tvTitle)
        header.addView(btnLang)
        container.addView(header)

        videoPreview = VideoView(this).apply {
            layoutParams = android.widget.LinearLayout.LayoutParams(-1, 520).apply { topMargin = 20; bottomMargin = 20 }
        }
        container.addView(videoPreview)

        btnSelect = Button(this).apply {
            setBackgroundColor(0xFF6C5CE7.toInt())
            setTextColor(0xFFFFFFFF.toInt())
            setOnClickListener { if (!isProcessing) pickVideoLauncher.launch("video/*") }
        }
        container.addView(btnSelect)

        tvBlurLabel = makeLabel()
        tvBlurVal = makeValue("50%")
        seekBlur = SeekBar(this).apply {
            max = 90; progress = 50
            setOnSeekBarChangeListener(simpleSeek { tvBlurVal.text = "$it%" })
        }
        container.addView(makeRow(tvBlurLabel, tvBlurVal))
        container.addView(seekBlur)

        tvSpeedLabel = makeLabel()
        tvSpeedVal = makeValue("0.50x")
        seekSpeed = SeekBar(this).apply {
            max = 75; progress = 25
            setOnSeekBarChangeListener(simpleSeek { tvSpeedVal.text = String.format("%.2fx", 0.25f + it / 100f) })
        }
        container.addView(makeRow(tvSpeedLabel, tvSpeedVal))
        container.addView(seekSpeed)

        tvFpsLabel = makeLabel()
        tvFpsVal = makeValue("60 FPS")
        seekFps = SeekBar(this).apply {
            max = 2; progress = 1
            setOnSeekBarChangeListener(simpleSeek { tvFpsVal.text = "${when (it) { 0 -> 30; 1 -> 60; else -> 120 }} FPS" })
        }
        container.addView(makeRow(tvFpsLabel, tvFpsVal))
        container.addView(seekFps)

        switchFace = Switch(this).apply {
            setTextColor(0xFFFFFFFF.toInt()); textSize = 16f; setPadding(0, 28, 0, 14); isChecked = true
        }
        container.addView(switchFace)

        tvZoomLabel = makeLabel()
        tvZoomVal = makeValue("1.6x")
        seekZoom = SeekBar(this).apply {
            max = 15; progress = 6
            setOnSeekBarChangeListener(simpleSeek { tvZoomVal.text = String.format("%.1fx", 1.0f + it / 10f) })
        }
        container.addView(makeRow(tvZoomLabel, tvZoomVal))
        container.addView(seekZoom)

        btnRender = Button(this).apply {
            setBackgroundColor(0xFF00B894.toInt()); setTextColor(0xFFFFFFFF.toInt())
            layoutParams = android.widget.LinearLayout.LayoutParams(-1, -2).apply { topMargin = 32 }
            setOnClickListener { startExport() }
        }
        container.addView(btnRender)

        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100; progress = 0
            layoutParams = android.widget.LinearLayout.LayoutParams(-1, -2).apply { topMargin = 20 }
        }
        container.addView(progressBar)

        tvStatus = TextView(this).apply { setTextColor(0xFFA29BFE.toInt()); textSize = 14f; setPadding(0, 14, 0, 0) }
        container.addView(tvStatus)

        root.addView(container)
        setContentView(root)
        updateTexts()
    }

    private fun makeLabel() = TextView(this).apply { setTextColor(0xFFFFFFFF.toInt()); textSize = 15f }
    private fun makeValue(init: String) = TextView(this).apply { text = init; setTextColor(0xFFA29BFE.toInt()); textSize = 15f }
    private fun makeRow(l: TextView, r: TextView) = android.widget.LinearLayout(this).apply {
        orientation = android.widget.LinearLayout.HORIZONTAL; setPadding(0, 22, 0, 6)
        l.layoutParams = android.widget.LinearLayout.LayoutParams(0, -2, 1f); addView(l); addView(r)
    }
    private fun simpleSeek(fn: (Int) -> Unit) = object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) = fn(p)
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
        val uri = selectedVideoUri ?: run {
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
                    tvStatus.text = if (isRussian) "Готово! Видео со звуком и эффектами сохранено в Галерею." else "Done! Video saved to Gallery."
                    btnRender.isEnabled = true
                    isProcessing = false
                }
            } catch (e: Exception) {
                runOnUiThread {
                    tvStatus.text = "Error: ${e.localizedMessage}"
                    btnRender.isEnabled = true
                    isProcessing = false
                }
            }
        }.start()
    }

    private fun processVideoPipeline(
        inputUri: Uri, outputFile: File, blurStrength: Float, speed: Float, targetFps: Int, trackFace: Boolean, zoomFactor: Float
    ) {
        updateStatus(if (isRussian) "Поиск лица..." else "Detecting face...", 5)
        val retriever = MediaMetadataRetriever().apply { setDataSource(this@MainActivity, inputUri) }
        val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 3000L
        val rawW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 720
        val rawH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 1280
        val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
        val outW = ((if (rot == 90 || rot == 270) rawH else rawW) / 2) * 2
        val outH = ((if (rot == 90 || rot == 270) rawW else rawH) / 2) * 2

        val facePoints = mutableListOf<Pair<Float, Float>>()
        val sampleStepMs = 250L
        val steps = max(1, (durationMs / sampleStepMs).toInt())

        if (trackFace) {
            val detector = FaceDetection.getClient(FaceDetectorOptions.Builder().setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST).build())
            var lx = 0.5f; var ly = 0.4f
            for (i in 0..steps) {
                val bmp = retriever.getFrameAtTime(min(durationMs * 1000L, i * sampleStepMs * 1000L), MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                if (bmp != null) {
                    try {
                        val faces = Tasks.await(detector.process(InputImage.fromBitmap(bmp, 0)))
                        if (faces.isNotEmpty()) {
                            lx = faces[0].boundingBox.centerX().toFloat() / bmp.width
                            ly = faces[0].boundingBox.centerY().toFloat() / bmp.height
                        }
                    } catch (_: Exception) {}
                    bmp.recycle()
                }
                facePoints.add(Pair(lx, ly))
                updateStatus(if (isRussian) "Трекинг лица: ${5 + (i * 20 / steps)}%" else "Face tracking...", 5 + (i * 20 / steps))
            }
            detector.close()
        }

        val vExt = MediaExtractor().apply { setDataSource(this@MainActivity, inputUri, null) }
        var vTrack = -1; var aTrack = -1; var vFmt: MediaFormat? = null; var aFmt: MediaFormat? = null
        for (i in 0 until vExt.trackCount) {
            val f = vExt.getTrackFormat(i)
            val m = f.getString(MediaFormat.KEY_MIME) ?: ""
            if (m.startsWith("video/") && vTrack == -1) { vTrack = i; vFmt = f }
            else if (m.startsWith("audio/") && aTrack == -1) { aTrack = i; aFmt = f }
        }
        vExt.selectTrack(vTrack)

        val encodeFps = min(60, targetFps)
        val outFmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, outW, outH).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, 8_000_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, encodeFps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).apply {
            configure(outFmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        }
        val glRenderer = BlurZoomRenderer(encoder.createInputSurface(), outW, outH)
        encoder.start()

        val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var muxV = -1; var muxA = -1; var muxStarted = false

        val decoder = MediaCodec.createDecoderByType(vFmt!!.getString(MediaFormat.KEY_MIME)!!).apply {
            configure(vFmt, glRenderer.decoderSurface, null, 0); start()
        }

        val info = MediaCodec.BufferInfo(); val encInfo = MediaCodec.BufferInfo()
        var inDone = false; var outDone = false
        var camX = 0.5f; var camY = 0.4f
        val frameDurUs = 1_000_000L / encodeFps
        var nextPtsUs = 0L

        while (!outDone) {
            if (!inDone) {
                val idx = decoder.dequeueInputBuffer(10_000)
                if (idx >= 0) {
                    val sz = vExt.readSampleData(decoder.getInputBuffer(idx)!!, 0)
                    if (sz < 0) { decoder.queueInputBuffer(idx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true }
                    else { decoder.queueInputBuffer(idx, 0, sz, vExt.sampleTime, 0); vExt.advance() }
                }
            }
            val outIdx = decoder.dequeueOutputBuffer(info, 10_000)
            if (outIdx >= 0) {
                val render = info.size != 0
                val srcPts = info.presentationTimeUs
                decoder.releaseOutputBuffer(outIdx, render)
                if (render) {
                    glRenderer.awaitNewImage()
                    val scaledPts = (srcPts / speed).toLong()
                    val stepsCnt = min(8, max(1, ((scaledPts - nextPtsUs) / frameDurUs).toInt() + 1))
                    for (s in 0 until stepsCnt) {
                        val pct = 25 + (min(1f, srcPts.toFloat() / max(1L, durationMs * 1000L)) * 70).toInt()
                        updateStatus(if (isRussian) "Рендеринг: $pct%" else "Rendering: $pct%", pct)
                        if (trackFace && facePoints.isNotEmpty()) {
                            val t = facePoints[min(facePoints.size - 1, ((srcPts / 1000L) / sampleStepMs).toInt())]
                            camX += (t.first - camX) * 0.12f; camY += (t.second - camY) * 0.12f
                        } else { camX = 0.5f; camY = 0.5f }
                        glRenderer.drawFrame(blurStrength, camX, camY, zoomFactor)
                        glRenderer.setPresentationTime(nextPtsUs * 1000L)
                        glRenderer.swapBuffers()
                        nextPtsUs += frameDurUs
                        drain(encoder, encInfo, muxer, { vt ->
                            muxV = vt
                            if (aTrack != -1 && aFmt != null && muxA == -1) muxA = muxer.addTrack(aFmt)
                            if (!muxStarted) { muxer.start(); muxStarted = true }
                        }, { muxV }, false)
                    }
                }
                if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                    encoder.signalEndOfInputStream()
                    drain(encoder, encInfo, muxer, { vt ->
                        muxV = vt; if (!muxStarted) { muxer.start(); muxStarted = true }
                    }, { muxV }, true)
                    outDone = true
                }
            }
        }

        if (muxStarted && muxA != -1) {
            val aExt = MediaExtractor().apply { setDataSource(this@MainActivity, inputUri, null); selectTrack(aTrack) }
            val aBuf = ByteBuffer.allocate(256 * 1024); val aInfo = MediaCodec.BufferInfo()
            while (true) {
                val sz = aExt.readSampleData(aBuf, 0)
                if (sz < 0) break
                val pts = (aExt.sampleTime / speed).toLong()
                if (pts > nextPtsUs) break
                aInfo.set(0, sz, pts, aExt.sampleFlags)
                muxer.writeSampleData(muxA, aBuf, aInfo)
                aExt.advance()
            }
            aExt.release()
        }

        decoder.stop(); decoder.release(); encoder.stop(); encoder.release()
        glRenderer.release(); vExt.release(); retriever.release()
        if (muxStarted) { muxer.stop(); muxer.release() }
    }

    private fun drain(enc: MediaCodec, info: MediaCodec.BufferInfo, mux: MediaMuxer, onFmt: (Int) -> Unit, getTrack: () -> Int, eos: Boolean) {
        while (true) {
            val st = enc.dequeueOutputBuffer(info, if (eos) 10_000 else 0)
            if (st == MediaCodec.INFO_TRY_AGAIN_LATER) { if (!eos) break }
            else if (st == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) onFmt(mux.addTrack(enc.outputFormat))
            else if (st >= 0) {
                val buf = enc.getOutputBuffer(st)!!
                if ((info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) info.size = 0
                if (info.size != 0 && getTrack() != -1) {
                    buf.position(info.offset); buf.limit(info.offset + info.size)
                    mux.writeSampleData(getTrack(), buf, info)
                }
                enc.releaseOutputBuffer(st, false)
                if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
            }
        }
    }

    private fun saveToGallery(file: File) {
        val v = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "MotionFX_${System.currentTimeMillis()}.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/MotionFX")
        }
        val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v) ?: return
        contentResolver.openOutputStream(uri)?.use { out -> FileInputStream(file).use { it.copyTo(out) } }
    }

    private fun updateStatus(msg: String, pct: Int) = runOnUiThread { tvStatus.text = msg; progressBar.progress = pct }
}
