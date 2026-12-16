package tr.cevre

import android.app.Activity
import android.app.AlertDialog
import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.widget.Toast
import androidx.core.app.NotificationManagerCompat

internal object MapContext {
    private const val ENABLED = "mapStepHints"
    private val window = MapStepWindow()
    private var connected = false

    private fun prefs(context: Context) = context.getSharedPreferences("journey", Context.MODE_PRIVATE)
    private fun component(context: Context) = ComponentName(context, MapContextListener::class.java)
    private fun granted(context: Context): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= 27) {
            context.getSystemService(NotificationManager::class.java)
                .isNotificationListenerAccessGranted(component(context))
        } else {
            context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)
        }
    }.getOrDefault(false)

    fun status(context: Context): String = when {
        !prefs(context).getBoolean(ENABLED, false) -> "Kapalı"
        !granted(context) -> "Bildirim erişimi gerekiyor"
        !connected -> "Bağlantı bekleniyor"
        else -> "Açık"
    }

    fun settings(activity: Activity) {
        val enabled = prefs(activity).getBoolean(ENABLED, false)
        val hasAccess = granted(activity)
        val dialog = AlertDialog.Builder(activity)
            .setTitle("Haritalar adımları · " + status(activity))
            .setMessage("Android’in bildirim erişimi tüm uygulamaları kapsar. Çevre Asistanı yalnızca " +
                "aktif yolculuk sırasında Google Haritalar’ın devam eden yönlendirme bildirimini inceler. " +
                "Algılanırsa “sağa dönüş” gibi genel bir adım bulut modeline ve test kaydına eklenir. " +
                "Bildirim metni ve adresler yalnızca telefonda işlenir. " +
                "Adım okunamazsa kamera analizi normal biçimde sürer.")
            .setNegativeButton("Vazgeç", null)
        if (enabled) {
            dialog.setPositiveButton("Kapat") { _, _ ->
                prefs(activity).edit().putBoolean(ENABLED, false).apply()
                reset()
                if (hasAccess) openPermission(activity)
            }
            dialog.setNeutralButton("Erişimi yönet") { _, _ -> openPermission(activity) }
        } else {
            dialog.setPositiveButton(if (hasAccess) "Aç" else "Aç ve ayarlara git") { _, _ ->
                prefs(activity).edit().putBoolean(ENABLED, true).apply()
                if (!hasAccess) openPermission(activity)
            }
        }
        dialog.show()
    }

    private fun openPermission(activity: Activity) {
        if (Build.VERSION.SDK_INT >= 30) {
            val details = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component(activity).flattenToString())
            if (runCatching { activity.startActivity(details) }.isSuccess) return
        }
        runCatching { activity.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
            .onFailure { Toast.makeText(activity, "Android ayarlarından Bildirim erişimi bölümünü açın.", Toast.LENGTH_LONG).show() }
    }

    fun reset() = window.clear(clock())

    fun connectionChanged(on: Boolean) {
        connected = on
        reset()
    }

    private fun canUse(context: Context): Boolean {
        val state = JourneyService.state.value
        if (connected && state.active && !state.freeWalk && !state.paused && prefs(context).getBoolean(ENABLED, false) && granted(context)) {
            return true
        }
        reset()
        return false
    }

    fun snapshot(context: Context): String? =
        if (canUse(context)) window.current(clock())?.label else null

    fun posted(context: Context, notice: StatusBarNotification) {
        if (notice.packageName != MAPS_PACKAGE || !canUse(context)) return
        val source = notice.key.hashCode()
        if (!isMapGuidance(notice.isOngoing, notice.notification.category)) {
            window.remove(source, clock())
            return
        }
        val step = runCatching {
            val extras = notice.notification.extras
            MapStep.parse(listOf(
                extras.getCharSequence(Notification.EXTRA_TITLE),
                extras.getCharSequence(Notification.EXTRA_TEXT),
                extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ))
        }.getOrNull()
        window.update(source, clock(), System.currentTimeMillis() - notice.postTime, step)
    }

    fun removed(notice: StatusBarNotification) {
        if (notice.packageName == MAPS_PACKAGE) window.remove(notice.key.hashCode(), clock())
    }
}

class MapContextListener : NotificationListenerService() {
    override fun onListenerConnected() = MapContext.connectionChanged(true)
    override fun onListenerDisconnected() = MapContext.connectionChanged(false)
    override fun onNotificationPosted(sbn: StatusBarNotification) = MapContext.posted(this, sbn)
    override fun onNotificationRemoved(sbn: StatusBarNotification) = MapContext.removed(sbn)
    override fun onDestroy() {
        MapContext.connectionChanged(false)
        super.onDestroy()
    }
}
