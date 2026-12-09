package com.jondude.lifeos.act

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.Settings
import android.view.KeyEvent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The phone's own abilities. Each returns a short plain result; none of them sends or pays for anything. */
object Phone {
    private fun has(ctx: Context, p: String) = ctx.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    private fun launch(ctx: Context, intent: Intent): Boolean = try {
        ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
    } catch (e: Exception) { false }

    private val DOMAIN = Regex("^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+(:\\d+)?([/?#]\\S*)?$", RegexOption.IGNORE_CASE)

    /** A website, a settings screen or an installed app, in that order. */
    fun open(ctx: Context, target: String): Pair<Boolean, String> {
        val t = target.trim()
        if (t.isEmpty()) return false to "nothing named"
        if (t.startsWith("http://", true) || t.startsWith("https://", true) || DOMAIN.matches(t)) {
            val url = if (t.contains("://")) t else "https://$t"
            return launch(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(url))) to url
        }
        val screen = when (t.lowercase().removeSuffix(" settings").trim()) {
            "wifi", "wi-fi" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "battery" -> Intent.ACTION_POWER_USAGE_SUMMARY
            "display", "brightness" -> Settings.ACTION_DISPLAY_SETTINGS
            "sound", "volume" -> Settings.ACTION_SOUND_SETTINGS
            "settings" -> Settings.ACTION_SETTINGS
            "accessibility" -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            "apps" -> Settings.ACTION_APPLICATION_SETTINGS
            else -> null
        }
        if (screen != null) return launch(ctx, Intent(screen)) to "$t settings"
        val pm = ctx.packageManager
        val apps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        val q = t.lowercase().removePrefix("the ").removeSuffix(" app").trim()
        val hit = apps.firstOrNull { it.loadLabel(pm).toString().lowercase() == q }
            ?: apps.firstOrNull { it.loadLabel(pm).toString().lowercase().startsWith(q) }
            ?: apps.firstOrNull { it.loadLabel(pm).toString().lowercase().contains(q) }
            ?: return false to "no app called $t"
        val intent = pm.getLaunchIntentForPackage(hit.activityInfo.packageName) ?: return false to "can't open it"
        return launch(ctx, intent) to hit.loadLabel(pm).toString()
    }

    fun navigate(ctx: Context, destination: String): Boolean =
        launch(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + Uri.encode(destination))))
            || launch(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(destination))))

    fun timer(ctx: Context, minutes: Int, label: String): Boolean = launch(ctx,
        Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, (minutes.coerceIn(1, 24 * 60)) * 60)
            .putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "Atlas" })
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true))

    fun alarm(ctx: Context, hour: Int, minute: Int, label: String): Boolean = launch(ctx,
        Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, hour.coerceIn(0, 23))
            .putExtra(AlarmClock.EXTRA_MINUTES, minute.coerceIn(0, 59))
            .putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "Atlas" })
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true))

    fun media(ctx: Context, action: String): String {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val key = when (action.lowercase()) {
            "play", "resume" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "pause", "stop" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "next", "skip" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous", "back" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "volume_up", "louder" -> { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, 0); return "louder" }
            "volume_down", "quieter" -> { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, 0); return "quieter" }
            else -> return ""
        }
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
        return action.lowercase()
    }

    fun torch(ctx: Context, on: Boolean): Boolean = try {
        val cm = ctx.getSystemService(CameraManager::class.java)
        val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
        if (id == null) false else { cm.setTorchMode(id, on); true }
    } catch (e: Exception) { false }

    /** A spoken name (or a typed number) to (name, number). Needs the contacts permission for names. */
    fun findContact(ctx: Context, who: String): Pair<String, String>? {
        val q = who.trim()
        if (q.count { it.isDigit() } >= 7 && q.all { it.isDigit() || it in "+-() ." }) return q to q
        if (!has(ctx, Manifest.permission.READ_CONTACTS)) return null
        return try {
            ctx.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER,
                    ContactsContract.CommonDataKinds.Phone.TYPE),
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " LIKE ?", arrayOf("%$q%"),
                ContactsContract.CommonDataKinds.Phone.STARRED + " DESC"
            )?.use { c ->
                var best: Pair<String, String>? = null
                while (c.moveToNext()) {
                    val name = c.getString(0) ?: continue
                    val number = c.getString(1) ?: continue
                    val mobile = c.getInt(2) == ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                    val exact = name.equals(q, true) || name.split(' ').first().equals(q, true)
                    if (best == null || (exact && mobile)) best = name to number
                    if (exact && mobile) break
                }
                best
            }
        } catch (e: Exception) { null }
    }

    private fun findEmail(ctx: Context, who: String): String? {
        val q = who.trim()
        if (q.contains("@")) return q
        if (!has(ctx, Manifest.permission.READ_CONTACTS)) return null
        return try {
            ctx.contentResolver.query(ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Email.ADDRESS),
                ContactsContract.Contacts.DISPLAY_NAME_PRIMARY + " LIKE ?", arrayOf("%$q%"), null
            )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        } catch (e: Exception) { null }
    }

    /** Opens Messages with the text filled in. Jon presses Send. */
    fun composeText(ctx: Context, to: String, message: String): String {
        val c = findContact(ctx, to) ?: return "I couldn't find a number for $to" +
            if (!has(ctx, Manifest.permission.READ_CONTACTS)) " (contacts aren't allowed yet; Systems tab)" else ""
        val ok = launch(ctx, Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(c.second))).putExtra("sms_body", message))
        return if (ok) "Messages is open with the text to ${c.first}; press Send" else "Couldn't open Messages"
    }

    /** Opens the dialer with the number. Jon presses Call. */
    fun dial(ctx: Context, to: String): String {
        val c = findContact(ctx, to) ?: return "I couldn't find a number for $to"
        return if (launch(ctx, Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(c.second))))) "Dialer is open for ${c.first}; press Call"
        else "Couldn't open the dialer"
    }

    /** Opens the mail app with the message filled in. Jon presses Send. */
    fun composeEmail(ctx: Context, to: String, subject: String, body: String): String {
        val addr = findEmail(ctx, to) ?: return "I couldn't find an email address for $to"
        val ok = launch(ctx, Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + Uri.encode(addr)))
            .putExtra(Intent.EXTRA_SUBJECT, subject).putExtra(Intent.EXTRA_TEXT, body))
        return if (ok) "Your mail app is open with the message to $addr; press Send" else "Couldn't open a mail app"
    }

    fun battery(ctx: Context): Int =
        (ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)

    fun charging(ctx: Context): Boolean = (ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager).isCharging

    fun network(ctx: Context): String {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return "offline"
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi + tailnet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) && caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cell + tailnet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "tailnet"
            else -> "online"
        }
    }

    fun status(ctx: Context): String {
        val am = ctx.getSystemService(android.app.AlarmManager::class.java)
        val next = am.nextAlarmClock?.triggerTime?.let { SimpleDateFormat("EEE h:mm a", Locale.US).format(Date(it)) }
        return "Battery ${battery(ctx)}%${if (charging(ctx)) " and charging" else ""}. Network: ${network(ctx)}. " +
            "Next alarm: ${next ?: "none"}."
    }
}
