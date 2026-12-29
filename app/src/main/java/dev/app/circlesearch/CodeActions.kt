package dev.app.circlesearch

import android.content.Intent
import android.net.wifi.WifiNetworkSuggestion
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.Settings
import com.google.mlkit.vision.barcode.common.Barcode
import java.util.Calendar
import java.util.TimeZone

// System action for structured QR content
fun codeAction(code: Barcode): Pair<String, Intent>? {
    code.wifi?.let { wifi ->
        val password = wifi.password.orEmpty()
        // WPA2 passphrases need 8..63 characters, WEP is not supported
        if (wifi.encryptionType == Barcode.WiFi.TYPE_WEP) return null
        if (password.isNotEmpty() && password.length !in 8..63) return null
        val ssid = wifi.ssid?.takeIf { it.isNotEmpty() } ?: return null
        val network = WifiNetworkSuggestion.Builder().setSsid(ssid)
        if (password.isNotEmpty()) network.setWpa2Passphrase(password)
        return "Add Wi-Fi" to Intent(Settings.ACTION_WIFI_ADD_NETWORKS)
            .putParcelableArrayListExtra(Settings.EXTRA_WIFI_NETWORK_LIST, arrayListOf(network.build()))
    }
    code.contactInfo?.let { contact ->
        return "Add contact" to Intent(ContactsContract.Intents.Insert.ACTION)
            .setType(ContactsContract.RawContacts.CONTENT_TYPE)
            .putExtra(ContactsContract.Intents.Insert.NAME, contact.name?.formattedName)
            .putExtra(ContactsContract.Intents.Insert.PHONE, contact.phones.firstOrNull()?.number)
            .putExtra(ContactsContract.Intents.Insert.EMAIL, contact.emails.firstOrNull()?.address)
    }
    code.calendarEvent?.let { event ->
        val intent = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.Events.TITLE, event.summary)
            .putExtra(CalendarContract.Events.EVENT_LOCATION, event.location)
        fun millis(time: Barcode.CalendarDateTime) = Calendar.getInstance(
            if (time.isUtc) TimeZone.getTimeZone("UTC") else TimeZone.getDefault()
        ).apply {
            clear()
            set(time.year, time.month - 1, time.day, maxOf(0, time.hours), maxOf(0, time.minutes))
        }.timeInMillis
        event.start?.let { intent.putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, millis(it)) }
        event.end?.let { intent.putExtra(CalendarContract.EXTRA_EVENT_END_TIME, millis(it)) }
        return "Add event" to intent
    }
    return null
}
