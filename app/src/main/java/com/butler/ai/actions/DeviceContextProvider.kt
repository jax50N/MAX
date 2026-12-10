package com.butler.ai.actions

import android.content.Context
import android.content.Intent
import android.provider.ContactsContract.CommonDataKinds.Phone
import com.butler.ai.security.PrivacyGuard

data class Contact(val name: String, val number: String)
data class App(val appName: String, val packageName: String)

class DeviceContextProvider(private val context: Context) {
    fun contacts(): List<Contact> = try {
        val out = mutableListOf<Contact>()
        context.contentResolver.query(Phone.CONTENT_URI, arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER), null, null, null)?.use {
            while (it.moveToNext()) {
                val name = it.getString(0) ?: continue
                val number = it.getString(1)?.filter { c -> c.isDigit() || c == '+' } ?: continue
                if (!PrivacyGuard.isSensitive(name)) out += Contact(name, number)
            }
        }
        out.distinctBy { it.name to it.number.takeLast(10) }
    } catch (e: SecurityException) { emptyList() }

    fun apps(): List<App> {
        val pm = context.packageManager
        return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { App(it.loadLabel(pm).toString(), it.activityInfo.packageName) }
            .filterNot { PrivacyGuard.isBlockedApp(it.packageName, it.appName) }
    }
}
