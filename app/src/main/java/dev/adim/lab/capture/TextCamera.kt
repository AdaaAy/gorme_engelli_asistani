package dev.adim.lab.capture

import android.content.Context
import android.graphics.Bitmap
import android.util.Size
import android.view.OrientationEventListener
import androidx.camera.core.*
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import dev.adim.core.TextBlock
import java.io.Closeable

/** [dark] only explains why nothing was found. */
data class PhotoText(val blocks:List<TextBlock>,val dark:Boolean=false)

/** Takes one photo and reads it. The answers come on the main thread. */
interface TextCamera:Closeable {
    fun read(found:(PhotoText)->Unit,failed:(Throwable)->Unit)
}

/** CameraX photo and the ML Kit model inside the app. The photo stays in memory and is never saved. */
class LiveTextCamera(ctx:Context,owner:LifecycleOwner,view:PreviewView,broken:(Throwable)->Unit):TextCamera {
    private val main=ContextCompat.getMainExecutor(ctx)
    private var closed=false
    private var provider:ProcessCameraProvider?=null
    private val recognizer=TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private val preview=Preview.Builder().build().apply { surfaceProvider=view.surfaceProvider }
    // Small print needs far more detail than the 640 x 480 stream of the walk.
    private val photo=ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
        .setFlashMode(ImageCapture.FLASH_MODE_AUTO)
        .setResolutionSelector(ResolutionSelector.Builder().setResolutionStrategy(
            ResolutionStrategy(Size(3264,2448),ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)).build()).build()
    // The screen is locked upright, but the tablet may be held sideways. Sideways text is not recognised.
    private val turn=object:OrientationEventListener(ctx) {
        override fun onOrientationChanged(angle:Int) { uprightRotation(angle)?.let { photo.targetRotation=it } }
    }
    init {
        turn.enable()
        val future=ProcessCameraProvider.getInstance(ctx)
        future.addListener({
            if(!closed) try {
                provider=future.get().also { it.bindToLifecycle(owner,CameraSelector.DEFAULT_BACK_CAMERA,preview,photo) }
            } catch(e:Exception) { broken(e) }
        },main)
    }

    override fun read(found:(PhotoText)->Unit,failed:(Throwable)->Unit) {
        photo.takePicture(main,object:ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image:ImageProxy) {
                if(closed) { image.close(); return }
                try {
                    val turned=image.imageInfo.rotationDegrees
                    val picture=image.use { it.toBitmap() }
                    recognise(picture,turned,found,failed)
                } catch(e:Exception) { failed(e) }
            }
            override fun onError(e:ImageCaptureException) { if(!closed) failed(e) }
        })
    }

    private fun recognise(picture:Bitmap,turned:Int,found:(PhotoText)->Unit,failed:(Throwable)->Unit) {
        val side=turned%180!=0
        val w=(if(side) picture.height else picture.width).toFloat()
        val h=(if(side) picture.width else picture.height).toFloat()
        recognizer.process(InputImage.fromBitmap(picture,turned)).addOnCompleteListener(main) { task ->
            if(closed) return@addOnCompleteListener
            val error=task.exception
            if(!task.isSuccessful) failed(error ?: IllegalStateException("text"))
            else found(PhotoText(task.result.textBlocks.mapNotNull { b ->
                b.boundingBox?.let { r -> TextBlock(b.lines.map { it.text },r.left/w,r.top/h,r.right/w,r.bottom/h,b.recognizedLanguage=="en") }
            },picture.quality().dark))
        }
    }

    override fun close() {
        closed=true
        turn.disable()
        provider?.unbind(preview,photo)
        recognizer.close()
    }
}
