package com.max.assistant

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email as EmailKind
import android.provider.ContactsContract.CommonDataKinds.Phone as PhoneKind
import android.telecom.TelecomManager
import android.telephony.SmsManager

/** Calls, SMS, WhatsApp, Telegram, email and contact lookup. */
class PhoneTools(private val ctx: Context, private val prefs: Prefs) {
    class Contact(val name: String, val number: String)

    private val waMime = "vnd.android.cursor.item/vnd.com.whatsapp.profile"

    private fun granted(p: String) = ctx.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    /** Best contact match: exact name, then prefix, then first partial. Plain digits are accepted as a number. */
    fun findContact(t: String): Contact? {
        val q = t.trim()
        if (Regex("[+\\d][\\d\\s\\-()]{4,}").matches(q)) return Contact(q, q.filter { it.isDigit() || it == '+' })
        if (!granted(Manifest.permission.READ_CONTACTS)) return null
        val tries = listOf(q) + q.split(' ').filter { it.length > 2 }
        for (term in tries) {
            val rows = ArrayList<Contact>()
            ctx.contentResolver.query(
                PhoneKind.CONTENT_URI,
                arrayOf(PhoneKind.DISPLAY_NAME, PhoneKind.NUMBER),
                "${PhoneKind.DISPLAY_NAME} LIKE ?", arrayOf("%$term%"),
                "${PhoneKind.DISPLAY_NAME} ASC"
            )?.use { c ->
                while (c.moveToNext() && rows.size < 30) rows.add(Contact(c.getString(0) ?: "", c.getString(1) ?: ""))
            }
            if (rows.isNotEmpty()) {
                val lq = q.lowercase()
                return rows.firstOrNull { it.name.lowercase() == lq }
                    ?: rows.firstOrNull { it.name.lowercase().startsWith(lq) }
                    ?: rows[0]
            }
        }
        return null
    }

    private fun findEmail(name: String): String? {
        if (!granted(Manifest.permission.READ_CONTACTS)) return null
        ctx.contentResolver.query(
            EmailKind.CONTENT_URI, arrayOf(EmailKind.ADDRESS),
            "${EmailKind.DISPLAY_NAME} LIKE ?", arrayOf("%$name%"), null
        )?.use { c -> if (c.moveToFirst()) return c.getString(0) }
        return null
    }

    /** WhatsApp wants digits with country code and no plus. Local numbers get the default country code. */
    private fun waNumber(raw: String): String {
        var d = raw.filter { it.isDigit() || it == '+' }
        if (d.startsWith("+")) return d.drop(1)
        if (d.startsWith("00")) return d.drop(2)
        d = d.trimStart('0')
        return if (d.length <= 10) prefs.countryCode.filter { it.isDigit() } + d else d
    }

    fun lookup(name: String): String {
        val c = findContact(name) ?: return "I couldn't find $name in your contacts."
        return "${c.name}: ${c.number}"
    }

    fun call(target: String): String {
        val c = findContact(target) ?: return "I couldn't find $target in your contacts."
        val ok = granted(Manifest.permission.CALL_PHONE)
        launchIntent(ctx, Intent(if (ok) Intent.ACTION_CALL else Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(c.number))))
        return if (ok) "Calling ${c.name}." else "I opened the dialer for ${c.name}. Allow the Phone permission in the MAX app so I can call directly."
    }

    fun endCall(): String {
        if (!granted(Manifest.permission.ANSWER_PHONE_CALLS)) return "I need the Phone permission to hang up. You can allow it in the MAX app."
        val tm = ctx.getSystemService(TelecomManager::class.java)
        return if (tm.endCall()) "Call ended." else "There's no call to end."
    }

    fun answerCall(): String {
        if (!granted(Manifest.permission.ANSWER_PHONE_CALLS)) return "I need the Phone permission to answer. You can allow it in the MAX app."
        ctx.getSystemService(TelecomManager::class.java).acceptRingingCall()
        return "Answering."
    }

    fun sms(target: String, message: String): String {
        val c = findContact(target) ?: return "I couldn't find $target in your contacts."
        if (!granted(Manifest.permission.SEND_SMS)) {
            launchIntent(ctx, Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(c.number))).putExtra("sms_body", message))
            return "I don't have the SMS permission, so I opened a draft to ${c.name} instead."
        }
        val sm = ctx.getSystemService(SmsManager::class.java)
        sm.sendMultipartTextMessage(c.number, null, sm.divideMessage(message), null, null)
        return "Message sent to ${c.name}."
    }

    private fun openWa(url: Uri, ok: String): String = try {
        launchIntent(ctx, Intent(Intent.ACTION_VIEW, url).setPackage("com.whatsapp"))
        ok
    } catch (e: ActivityNotFoundException) {
        launchIntent(ctx, Intent(Intent.ACTION_VIEW, url))
        ok
    }

    fun whatsapp(target: String, message: String, autoSend: Boolean): String {
        val c = findContact(target) ?: return "I couldn't find $target in your contacts."
        val url = Uri.parse("https://wa.me/${waNumber(c.number)}?text=${Uri.encode(message)}")
        openWa(url, "")
        if (!autoSend) return "WhatsApp is open to ${c.name} with your message ready. It isn't sent yet."
        val svc = MaxAccessibilityService.instance ?: return "WhatsApp is open with your message, but I need Accessibility to press send."
        Thread.sleep(2500)
        return if (svc.clickText("Send").startsWith("Could not")) "The message is typed in WhatsApp, but I couldn't find the send button." else "Message sent to ${c.name} on WhatsApp."
    }

    /** Opens an existing chat: 1) the contact's WhatsApp profile row, 2) a wa.me link, 3) searching inside WhatsApp. */
    fun whatsappChat(target: String): String {
        if (granted(Manifest.permission.READ_CONTACTS)) {
            ctx.contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(ContactsContract.Data._ID, ContactsContract.Data.DISPLAY_NAME),
                "${ContactsContract.Data.MIMETYPE} = ? AND ${ContactsContract.Data.DISPLAY_NAME} LIKE ?",
                arrayOf(waMime, "%$target%"), null
            )?.use { c ->
                if (c.moveToFirst()) {
                    val id = c.getLong(0)
                    val name = c.getString(1) ?: target
                    try {
                        launchIntent(ctx, Intent(Intent.ACTION_VIEW)
                            .setDataAndType(Uri.parse("content://com.android.contacts/data/$id"), waMime)
                            .setPackage("com.whatsapp"))
                        return "Opening your WhatsApp chat with $name."
                    } catch (e: ActivityNotFoundException) { }
                }
            }
        }
        val ct = findContact(target)
        if (ct != null) {
            openWa(Uri.parse("https://wa.me/${waNumber(ct.number)}"), "")
            return "Opening your WhatsApp chat with ${ct.name}."
        }
        val svc = MaxAccessibilityService.instance ?: return "I couldn't find $target, and I need Accessibility to search inside WhatsApp."
        val app = findApp(ctx, "WhatsApp") ?: return "WhatsApp isn't installed."
        ctx.packageManager.getLaunchIntentForPackage(app.first)?.let { launchIntent(ctx, it) }
        Thread.sleep(1800)
        svc.clickText("Search")
        Thread.sleep(700)
        svc.typeText(target)
        Thread.sleep(1200)
        return if (svc.clickText(target, skipEditable = true).startsWith("Could not")) "I couldn't find a chat named $target." else "Opening the chat with $target."
    }

    fun telegram(message: String, username: String): String {
        if (username.isNotBlank()) {
            launchIntent(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("tg://resolve?domain=$username")))
            return "Opened Telegram chat with $username."
        }
        launchIntent(ctx, Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, message).setPackage("org.telegram.messenger"))
        return "Telegram is open. Pick who to send it to."
    }

    fun email(to: String, subject: String, body: String): String {
        val addr = if (to.isBlank()) "" else if (to.contains("@")) to else findEmail(to) ?: ""
        launchIntent(ctx, Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
            .putExtra(Intent.EXTRA_EMAIL, arrayOf(addr))
            .putExtra(Intent.EXTRA_SUBJECT, subject)
            .putExtra(Intent.EXTRA_TEXT, body))
        return "I opened an email draft. Tap send when you're ready."
    }
}
