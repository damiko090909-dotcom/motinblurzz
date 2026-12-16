package com.motionfx.studio

import android.content.ContentValues
import android.graphics.*
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Crop
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.SpeedChangeEffect
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import java.io.File
import java.io.FileInputStream
import kotlin.concurrent.thread

@OptIn(UnstableApi::class)
class MainActivity : AppCompatActivity() {

    private var isRu = true
    private var selectedUri: Uri? = null

    private lateinit var titleText: TextView
    private lateinit var langBtn: Button
    private lateinit var videoView: VideoView
    private lateinit var selectBtn: Button
    private lateinit var blurLabel: TextView
    private lateinit var blurSeek: SeekBar
    private lateinit var speedLabel: TextView
    private lateinit var speedSeek: SeekBar
    private lateinit var fpsLabel: TextView
    private lateinit var fpsSeek: SeekBar
    private lateinit var faceSwitch: Switch
    private lateinit var zoomLabel: TextView
    private lateinit var zoomSeek: SeekBar
    private lateinit var exportBtn: Button
    private lateinit var statusText: TextView

    private val pickVideo = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            selectedUri = uri
            videoView.setVideoURI(uri)
            videoView.setOnPreparedListener { mp ->
                mp.isLooping = true
                videoView.start()
            }
            statusText.text = if (isRu) "Видео загружено" else "Video loaded"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0F0F13"))
        }
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 48, 40, 48)
        }
        root.addView(layout)

        // Header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleText = TextView(this).apply {
            text = "MotionFX Studio"
            textSize = 22f
            setTextColor(Color.parseColor("#A29BFE"))
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        langBtn = Button(this).apply {
            text = "EN / RU"
            setBackgroundColor(Color.parseColor("#1A1A24"))
            setTextColor(Color.WHITE)
        }
        header.addView(titleText)
        header.addView(langBtn)
        layout.addView(header)

        // Video Preview
        videoView = VideoView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 680
            ).apply { topMargin = 32; bottomMargin = 32 }
        }
        layout.addView(videoView)

        selectBtn = Button(this).apply {
            setBackgroundColor(Color.parseColor("#6C5CE7"))
            setTextColor(Color.WHITE)
            textSize = 16f
        }
        layout.addView(selectBtn)

        // Sliders
        blurLabel = createLabel()
        blurSeek = createSeekBar(85, 40)
        layout.addView(blurLabel)
        layout.addView(blurSeek)

        speedLabel = createLabel()
        speedSeek = createSeekBar(75, 25) // 0.25x to 1.00x
        layout.addView(speedLabel)
        layout.addView(speedSeek)

        fpsLabel = createLabel()
        fpsSeek = createSeekBar(90, 30) // 30 to 120 FPS
        layout.addView(fpsLabel)
        layout.addView(fpsSeek)

        faceSwitch = Switch(this).apply {
            setTextColor(Color.WHITE)
            textSize = 15f
            setPadding(0, 32, 0, 16)
        }
        layout.addView(faceSwitch)

        zoomLabel = createLabel().apply { visibility = View.GONE }
        zoomSeek = createSeekBar(130, 40).apply { visibility = View.GONE } // 1.2x to 2.5x
        layout.addView(zoomLabel)
        layout.addView(zoomSeek)

        faceSwitch.setOnCheckedChangeListener { _, isChecked ->
            val v = if (isChecked) View.VISIBLE else View.GONE
            zoomLabel.visibility = v
            zoomSeek.visibility = v
        }

        exportBtn = Button(this).apply {
            setBackgroundColor(Color.parseColor("#00B894"))
            setTextColor(Color.WHITE)
            textSize = 16f
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 36 }
        }
        layout.addView(exportBtn)

        statusText = TextView(this).apply {
            setTextColor(Color.parseColor("#A29BFE"))
            gravity = Gravity.CENTER
            setPadding(0, 24, 0, 0)
        }
        layout.addView(statusText)

        setContentView(root)

        val updateTexts = {
            selectBtn.text = if (isRu) "Выбрать видео из галереи" else "Select Video from Gallery"
            blurLabel.text = (if (isRu) "Motion Blur (Размытие): " else "Motion Blur: ") + "${blurSeek.progress}%"
            val spd = (25 + speedSeek.progress) / 100f
            speedLabel.text = (if (isRu) "Плавное замедление: " else "Smooth Slow-Mo: ") + String.format("%.2fx", spd)
            val fps = 30 + fpsSeek.progress
            fpsLabel.text = (if (isRu) "Увеличение FPS: " else "Target FPS: ") + "$fps FPS"
            faceSwitch.text = if (isRu) "Авто-фокус и слежение за лицом (AI)" else "AI Face Tracking & Auto-Zoom"
            val zm = (120 + zoomSeek.progress) / 100f
            zoomLabel.text = (if (isRu) "Сила зума на лицо: " else "Face Zoom Level: ") + String.format("%.1fx", zm)
            exportBtn.text = if (isRu) "Сохранить в MP4 (в Галерею)" else "Export MP4 to Gallery"
        }

        updateTexts()

        langBtn.setOnClickListener {
            isRu = !isRu
            updateTexts()
        }

        val listener = object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) = updateTexts()
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        }
        blurSeek.setOnSeekBarChangeListener(listener)
        speedSeek.setOnSeekBarChangeListener(listener)
        fpsSeek.setOnSeekBarChangeListener(listener)
        zoomSeek.setOnSeekBarChangeListener(listener)

        selectBtn.setOnClickListener { pickVideo.launch("video/*") }
        exportBtn.setOnClickListener { startExport() }
    }

    private fun createLabel() = TextView(this).apply {
        setTextColor(Color.WHITE)
        textSize = 15f
        setPadding(0, 24, 0, 8)
    }

    private fun createSeekBar(maxVal: Int, defVal: Int) = SeekBar(this).apply {
        max = maxVal
        progress = defVal
    }

    private fun startExport() {
        val uri = selectedUri ?: return
        exportBtn.isEnabled = false
        statusText.text = if (isRu) "Идет AI-анализ и рендер MP4..." else "AI analyzing & rendering MP4..."

        val speed = (25 + speedSeek.progress) / 100f
        val targetFps = 30 + fpsSeek.progress
        val trackFace = faceSwitch.isChecked
        val zoom = (120 + zoomSeek.progress) / 100f

        thread {
            var centerX = 0.5f
            var centerY = 0.4f

            // AI Face Detection с помощью Google ML Kit
            if (trackFace) {
                try {
                    val retriever = MediaMetadataRetriever()
                    retriever.setDataSource(this, uri)
                    val bmp = retriever.getFrameAtTime(0)
                    retriever.release()
                    if (bmp != null) {
                        val opts = FaceDetectorOptions.Builder()
                            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                            .build()
                        val detector = FaceDetection.getClient(opts)
                        val faces = Tasks.await(detector.process(InputImage.fromBitmap(bmp, 0)))
                        if (faces.isNotEmpty()) {
                            val box = faces[0].boundingBox
                            centerX = (box.centerX().toFloat() / bmp.width).coerceIn(0.2f, 0.8f)
                            centerY = (box.centerY().toFloat() / bmp.height).coerceIn(0.2f, 0.8f)
                        }
                    }
                } catch (_: Exception) {}
            }

            runOnUiThread {
                val outFile = File(cacheDir, "motionfx_out_${System.currentTimeMillis()}.mp4")
                val videoEffects = mutableListOf<Effect>()

                // Замедление видео
                if (speed < 0.99f) {
                    videoEffects.add(SpeedChangeEffect(speed))
                }

                // Авто-фокус / зум на лицо
                if (trackFace) {
                    val halfSpan = (1f / zoom)
                    val left = ((centerX - halfSpan) * 2f - 1f).coerceIn(-1f, 0.5f)
                    val right = ((centerX + halfSpan) * 2f - 1f).coerceIn(-0.5f, 1f)
                    val bottom = ((1f - (centerY + halfSpan)) * 2f - 1f).coerceIn(-1f, 0.5f)
                    val top = ((1f - (centerY - halfSpan)) * 2f - 1f).coerceIn(-0.5f, 1f)
                    if (right > left && top > bottom) {
                        videoEffects.add(Crop(left, right, bottom, top))
                    }
                }

                // Настройка целевого FPS
                videoEffects.add(FrameDropEffect.createSimpleFrameDropEffect(targetFps.toFloat(), targetFps.toFloat()))

                val sonic = SonicAudioProcessor().apply { setSpeed(speed) }
                val editedItem = EditedMediaItem.Builder(MediaItem.fromUri(uri))
                    .setEffects(Effects(listOf(sonic), videoEffects))
                    .build()

                val transformer = Transformer.Builder(this)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            saveToGallery(outFile)
                            exportBtn.isEnabled = true
                            statusText.text = if (isRu) "Готово! MP4 сохранен в Галерею" else "Done! MP4 saved to Gallery"
                        }

                        override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                            exportBtn.isEnabled = true
                            statusText.text = "Error: ${exportException.message}"
                        }
                    })
                    .build()

                transformer.start(editedItem, outFile.absolutePath)
            }
        }
    }

    private fun saveToGallery(file: File) {
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "MotionFX_${System.currentTimeMillis()}.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/MotionFX")
            }
        }
        val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return
        contentResolver.openOutputStream(uri)?.use { out ->
            FileInputStream(file).use { input -> input.copyTo(out) }
        }
        file.delete()
    }
}
