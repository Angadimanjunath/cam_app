package com.cameraapp.cam_app

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.SurfaceTexture
import android.hardware.camera2.*
import android.hardware.camera2.params.MeteringRectangle
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Range
import android.util.Size
import android.view.Surface
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import io.flutter.view.TextureRegistry
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : FlutterActivity(), MethodChannel.MethodCallHandler {
    private lateinit var channel: MethodChannel
    private var textureEntry: TextureRegistry.SurfaceTextureEntry? = null
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var mediaRecorder: MediaRecorder? = null
    private var isRecording = false
    private var videoUri: Uri? = null
    private var videoPath: String? = null

    // Camera settings
    private var lensFacing = CameraCharacteristics.LENS_FACING_BACK
    private var videoWidth = 1920
    private var videoHeight = 1080
    private var currentIso = 400
    private var currentShutterSpeed = 8000 // microseconds
    private var currentZoom = 1.0f
    private var flashMode = "off"
    private var focusMode = "auto"
    private var whiteBalance = "auto"
    private var manualMode = false

    private val mainHandler = Handler(Looper.getMainLooper())
    private val PERMISSION_REQUEST_CODE = 1001

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        channel = MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "pro_camera")
        channel.setMethodCallHandler(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestPermissions()
    }

    private fun requestPermissions() {
        val permissions = mutableListOf(
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO
        )
        
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            permissions.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }

        val notGranted = permissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }

        if (notGranted.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, notGranted.toTypedArray(), PERMISSION_REQUEST_CODE)
        }
    }

    override fun onMethodCall(call: MethodCall, result: MethodChannel.Result) {
        when (call.method) {
            "initPreview" -> initPreview(result)
            "getCapabilities" -> getCapabilities(call, result)
            "applySettings" -> applySettings(call, result)
            "startRecording" -> startRecording(result)
            "stopRecording" -> stopRecording(result)
            "playVideo" -> playVideo(call, result)
            else -> result.notImplemented()
        }
    }

    private fun initPreview(result: MethodChannel.Result) {
        try {
            if (textureEntry == null) {
                textureEntry = flutterEngine?.renderer?.createSurfaceTexture()
            }
            result.success(textureEntry?.id()?.toInt())
        } catch (e: Exception) {
            result.error("INIT_ERROR", e.message, null)
        }
    }

    private fun getCapabilities(call: MethodCall, result: MethodChannel.Result) {
        try {
            val facing = when (call.argument<String>("lensFacing")) {
                "front" -> CameraCharacteristics.LENS_FACING_FRONT
                else -> CameraCharacteristics.LENS_FACING_BACK
            }

            val manager = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = getCameraId(manager, facing) ?: run {
                result.error("NO_CAMERA", "Camera not found", null)
                return
            }

            val characteristics = manager.getCameraCharacteristics(cameraId)
            val map = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)

            val sizes = map?.getOutputSizes(MediaRecorder::class.java)?.map {
                "${it.width}x${it.height}"
            }?.distinct() ?: listOf("1920x1080", "1280x720", "640x480")

            val isoRange = characteristics.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
            val exposureRange = characteristics.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
            val zoomRange = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                characteristics.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
            } else {
                null
            }

            val maxZoom = zoomRange?.upper ?: run {
                val maxDigitalZoom = characteristics.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 1.0f
                maxDigitalZoom
            }

            result.success(mapOf(
                "resolutions" to sizes,
                "minIso" to (isoRange?.lower ?: 100),
                "maxIso" to (isoRange?.upper ?: 3200),
                "minShutterSpeed" to ((exposureRange?.lower ?: 100000L) / 1000).toInt(),
                "maxShutterSpeed" to ((exposureRange?.upper ?: 33000000L) / 1000).toInt(),
                "minZoom" to 1.0,
                "maxZoom" to maxZoom.toDouble()
            ))
        } catch (e: Exception) {
            result.error("CAPABILITY_ERROR", e.message, null)
        }
    }

    private fun applySettings(call: MethodCall, result: MethodChannel.Result) {
        try {
            val newLensFacing = when (call.argument<String>("lensFacing")) {
                "front" -> CameraCharacteristics.LENS_FACING_FRONT
                else -> CameraCharacteristics.LENS_FACING_BACK
            }
            
            val needsCameraSwitch = newLensFacing != lensFacing
            
            // Update all settings
            lensFacing = newLensFacing
            videoWidth = call.argument<Int>("width") ?: 1920
            videoHeight = call.argument<Int>("height") ?: 1080
            currentIso = call.argument<Int>("iso") ?: 400
            currentShutterSpeed = call.argument<Int>("shutterSpeed") ?: 8000
            currentZoom = (call.argument<Double>("zoom") ?: 1.0).toFloat()
            flashMode = call.argument<String>("flashMode") ?: "off"
            focusMode = call.argument<String>("focusMode") ?: "auto"
            whiteBalance = call.argument<String>("whiteBalance") ?: "auto"
            manualMode = call.argument<Boolean>("manualMode") ?: false

            android.util.Log.d("ProCamera", "applySettings - needsCameraSwitch: $needsCameraSwitch, lensFacing: $lensFacing, manualMode: $manualMode")

            if (needsCameraSwitch) {
                // Camera switch required
                android.util.Log.d("ProCamera", "Switching camera from ${if (lensFacing == CameraCharacteristics.LENS_FACING_BACK) "front" else "back"} to ${if (lensFacing == CameraCharacteristics.LENS_FACING_BACK) "back" else "front"}")
                stopPreview()
                cameraDevice?.close()
                cameraDevice = null
                // Small delay to ensure cleanup
                mainHandler.postDelayed({
                    startPreview()
                    result.success(true)
                }, 100)
            } else if (cameraDevice == null) {
                // Camera not initialized yet, start it
                android.util.Log.d("ProCamera", "Camera not initialized, starting preview")
                startPreview()
                result.success(true)
            } else {
                // Just update the preview with new settings
                android.util.Log.d("ProCamera", "Updating preview with new settings")
                updatePreviewSettings()
                result.success(true)
            }
        } catch (e: Exception) {
            android.util.Log.e("ProCamera", "applySettings error", e)
            result.error("APPLY_ERROR", e.message, null)
        }
    }

    private fun updatePreviewSettings() {
        val session = captureSession ?: return
        val camera = cameraDevice ?: return
        val entry = textureEntry ?: return

        try {
            val surfaceTexture = entry.surfaceTexture()
            val surface = Surface(surfaceTexture)

            val requestBuilder = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
            requestBuilder.addTarget(surface)
            
            applyControlsToRequest(requestBuilder)

            session.setRepeatingRequest(requestBuilder.build(), null, mainHandler)
            android.util.Log.d("ProCamera", "Preview settings updated successfully")
        } catch (e: Exception) {
            android.util.Log.e("ProCamera", "Error updating preview settings", e)
            e.printStackTrace()
        }
    }

    private fun startPreview() {
        val entry = textureEntry ?: run {
            android.util.Log.e("ProCamera", "TextureEntry is null")
            return
        }
        
        val manager = getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val cameraId = getCameraId(manager, lensFacing) ?: run {
            android.util.Log.e("ProCamera", "Camera ID not found for facing: $lensFacing")
            return
        }

        android.util.Log.d("ProCamera", "Opening camera: $cameraId (facing: $lensFacing)")

        try {
            manager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    android.util.Log.d("ProCamera", "Camera opened successfully: $cameraId")
                    cameraDevice = camera
                    createPreviewSession()
                }

                override fun onDisconnected(camera: CameraDevice) {
                    android.util.Log.w("ProCamera", "Camera disconnected: $cameraId")
                    camera.close()
                    cameraDevice = null
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    android.util.Log.e("ProCamera", "Camera error: $error for camera: $cameraId")
                    camera.close()
                    cameraDevice = null
                }
            }, mainHandler)
        } catch (e: SecurityException) {
            android.util.Log.e("ProCamera", "Security exception opening camera", e)
            e.printStackTrace()
        } catch (e: Exception) {
            android.util.Log.e("ProCamera", "Exception opening camera", e)
            e.printStackTrace()
        }
    }

    private fun createPreviewSession() {
        val camera = cameraDevice ?: return
        val entry = textureEntry ?: return

        try {
            val surfaceTexture = entry.surfaceTexture()
            surfaceTexture.setDefaultBufferSize(videoWidth, videoHeight)
            val surface = Surface(surfaceTexture)

            val requestBuilder = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
            requestBuilder.addTarget(surface)
            
            applyControlsToRequest(requestBuilder)

            camera.createCaptureSession(
                listOf(surface),
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        captureSession = session
                        try {
                            session.setRepeatingRequest(requestBuilder.build(), null, mainHandler)
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        // Handle error
                    }
                },
                mainHandler
            )
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun applyControlsToRequest(requestBuilder: CaptureRequest.Builder) {
        val manager = getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val cameraId = getCameraId(manager, lensFacing) ?: return
        val characteristics = manager.getCameraCharacteristics(cameraId)

        // Flash mode
        when (flashMode) {
            "on" -> {
                requestBuilder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON_ALWAYS_FLASH)
                requestBuilder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_SINGLE)
            }
            "torch" -> {
                requestBuilder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                requestBuilder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_TORCH)
            }
            "auto" -> {
                requestBuilder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON_AUTO_FLASH)
            }
            else -> {
                requestBuilder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                requestBuilder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF)
            }
        }

        // Manual mode
        if (manualMode) {
            requestBuilder.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_OFF)
            requestBuilder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
            requestBuilder.set(CaptureRequest.SENSOR_SENSITIVITY, currentIso)
            requestBuilder.set(CaptureRequest.SENSOR_EXPOSURE_TIME, (currentShutterSpeed * 1000L))
        } else {
            requestBuilder.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
            requestBuilder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
        }

        // Focus mode
        when (focusMode) {
            "manual" -> {
                requestBuilder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
            }
            else -> {
                requestBuilder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
            }
        }

        // White balance
        when (whiteBalance) {
            "daylight" -> {
                requestBuilder.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_DAYLIGHT)
            }
            "cloudy" -> {
                requestBuilder.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT)
            }
            "tungsten" -> {
                requestBuilder.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_INCANDESCENT)
            }
            "fluorescent" -> {
                requestBuilder.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_FLUORESCENT)
            }
            else -> {
                requestBuilder.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_AUTO)
            }
        }

        // Zoom
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            requestBuilder.set(CaptureRequest.CONTROL_ZOOM_RATIO, currentZoom)
        } else {
            val maxZoom = characteristics.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 1.0f
            val rect = characteristics.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
            if (rect != null) {
                val ratio = 1.0f / currentZoom.coerceIn(1.0f, maxZoom)
                val croppedWidth = (rect.width() * ratio).toInt()
                val croppedHeight = (rect.height() * ratio).toInt()
                val cropX = (rect.width() - croppedWidth) / 2
                val cropY = (rect.height() - croppedHeight) / 2
                val cropRect = android.graphics.Rect(cropX, cropY, cropX + croppedWidth, cropY + croppedHeight)
                requestBuilder.set(CaptureRequest.SCALER_CROP_REGION, cropRect)
            }
        }
    }

    private fun startRecording(result: MethodChannel.Result) {
        if (isRecording) {
            result.error("ALREADY_RECORDING", "Already recording", null)
            return
        }

        try {
            val camera = cameraDevice ?: run {
                result.error("NO_CAMERA", "Camera not initialized", null)
                return
            }

            stopPreview()

            val outputFile = createVideoFile()
            videoPath = outputFile.absolutePath
            videoUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                createMediaStoreUri()
            } else {
                Uri.fromFile(outputFile)
            }

            mediaRecorder = createMediaRecorder(outputFile)
            val recorderSurface = mediaRecorder?.surface ?: run {
                result.error("NO_SURFACE", "Recorder surface unavailable", null)
                return
            }

            val entry = textureEntry ?: run {
                result.error("NO_TEXTURE", "Texture unavailable", null)
                return
            }

            val surfaceTexture = entry.surfaceTexture()
            surfaceTexture.setDefaultBufferSize(videoWidth, videoHeight)
            val previewSurface = Surface(surfaceTexture)

            val requestBuilder = camera.createCaptureRequest(CameraDevice.TEMPLATE_RECORD)
            requestBuilder.addTarget(recorderSurface)
            requestBuilder.addTarget(previewSurface)
            
            applyControlsToRequest(requestBuilder)

            camera.createCaptureSession(
                listOf(recorderSurface, previewSurface),
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        captureSession = session
                        try {
                            session.setRepeatingRequest(requestBuilder.build(), null, mainHandler)
                            mediaRecorder?.start()
                            isRecording = true
                            result.success(true)
                        } catch (e: Exception) {
                            result.error("START_ERROR", e.message, null)
                        }
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        result.error("SESSION_ERROR", "Session configuration failed", null)
                    }
                },
                mainHandler
            )
        } catch (e: Exception) {
            result.error("RECORDING_ERROR", e.message, null)
        }
    }

    private fun stopRecording(result: MethodChannel.Result) {
        if (!isRecording) {
            result.error("NOT_RECORDING", "Not recording", null)
            return
        }

        try {
            mediaRecorder?.stop()
            mediaRecorder?.release()
            mediaRecorder = null
            isRecording = false

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && videoUri != null) {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                }
                contentResolver.update(videoUri!!, values, null, null)
            }

            stopPreview()
            startPreview()

            result.success(mapOf(
                "videoPath" to videoPath,
                "videoUri" to videoUri.toString()
            ))
        } catch (e: Exception) {
            result.error("STOP_ERROR", e.message, null)
        }
    }

    private fun playVideo(call: MethodCall, result: MethodChannel.Result) {
        val path = call.argument<String>("path")
        if (path == null) {
            result.error("NO_PATH", "Video path required", null)
            return
        }

        try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(Uri.parse(path), "video/*")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(intent)
            result.success(true)
        } catch (e: Exception) {
            result.error("PLAY_ERROR", e.message, null)
        }
    }

    private fun createMediaRecorder(outputFile: File): MediaRecorder {
        val recorder = MediaRecorder()
        
        recorder.setVideoSource(MediaRecorder.VideoSource.SURFACE)
        recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
        recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        recorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
        recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        recorder.setVideoSize(videoWidth, videoHeight)
        recorder.setVideoFrameRate(30)
        recorder.setVideoEncodingBitRate(10000000)
        recorder.setAudioEncodingBitRate(128000)
        recorder.setAudioSamplingRate(44100)
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && videoUri != null) {
            val pfd = contentResolver.openFileDescriptor(videoUri!!, "w")
            recorder.setOutputFile(pfd?.fileDescriptor)
        } else {
            recorder.setOutputFile(outputFile.absolutePath)
        }

        recorder.prepare()
        return recorder
    }

    private fun createVideoFile(): File {
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "VID_$timestamp.mp4"
        val dir = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            getExternalFilesDir(Environment.DIRECTORY_MOVIES)
        } else {
            File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "ProCamera")
        }
        dir?.mkdirs()
        return File(dir, fileName)
    }

    private fun createMediaStoreUri(): Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null

        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "VID_$timestamp.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/ProCamera")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }

        return contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
    }

    private fun getCameraId(manager: CameraManager, facing: Int): String? {
        try {
            for (id in manager.cameraIdList) {
                val characteristics = manager.getCameraCharacteristics(id)
                val cameraFacing = characteristics.get(CameraCharacteristics.LENS_FACING)
                android.util.Log.d("ProCamera", "Camera $id has facing: $cameraFacing (looking for: $facing)")
                if (cameraFacing == facing) {
                    return id
                }
            }
            android.util.Log.w("ProCamera", "No camera found with facing: $facing")
        } catch (e: Exception) {
            android.util.Log.e("ProCamera", "Error getting camera ID", e)
        }
        return null
    }

    private fun stopPreview() {
        try {
            captureSession?.stopRepeating()
            captureSession?.close()
            captureSession = null
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun onDestroy() {
        stopPreview()
        cameraDevice?.close()
        cameraDevice = null
        textureEntry?.release()
        textureEntry = null
        mediaRecorder?.release()
        mediaRecorder = null
        super.onDestroy()
    }
}
