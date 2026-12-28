package dev.adim.lab

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.google.ar.core.ArCoreApk
import dev.adim.core.Model

class MainActivity : ComponentActivity() {
    internal val lab by lazy { Lab(this) }
    private var pending: (() -> Unit)? = null
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val action = pending
        pending = null
        if (ok) action?.invoke() else lab.message("Kamera izni gerekli. İzinleri uygulama ayarlarından yönetebilirsiniz.")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { Dashboard(lab,::startLive) }
    }

    private fun startLive(model: Model?, ar: Boolean, gpu: Boolean, record: Boolean, options:FieldOptions) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            pending = { startLive(model,ar,gpu,record,options) }
            permission.launch(Manifest.permission.CAMERA)
            return
        }
        if (ar) {
            try {
                val service = ArCoreApk.getInstance()
                if (service.checkAvailability(this) == ArCoreApk.Availability.UNSUPPORTED_DEVICE_NOT_CAPABLE) {
                    lab.message("ARCore desteklenmiyor. Ana sayfadan kamera ile model karşılaştırabilirsin.")
                    return
                }
                if (service.requestInstall(this,true) == ArCoreApk.InstallStatus.INSTALL_REQUESTED) {
                    lab.message("Google Play AR hizmeti hazır olduğunda testi yeniden başlatın.")
                    return
                }
            } catch (e: Exception) {
                lab.message("ARCore açılamadı. Modelleri karşılaştırırken derinlik kaydını kapatabilirsin.")
                return
            }
        }
        lab.start(model,ar,gpu,record,options=options)
    }

    /** Volume down starts a voice command from every screen, also during a walk. Volume up still raises the sound. */
    override fun dispatchKeyEvent(event:android.view.KeyEvent):Boolean {
        if(event.keyCode!=android.view.KeyEvent.KEYCODE_VOLUME_DOWN) return super.dispatchKeyEvent(event)
        if(event.action==android.view.KeyEvent.ACTION_DOWN && event.repeatCount==0) Commands.ask()
        return true
    }

    override fun onStart() {
        super.onStart()
        lab.resume()
    }

    override fun onStop() {
        lab.pause()
        super.onStop()
    }
    override fun onDestroy() {
        lab.destroy()
        super.onDestroy()
    }
}
