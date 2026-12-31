package com.grimsystems.phone

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.telecom.TelecomManager
import android.widget.Toast

data class Person(val name: String, val numbers: List<String>, val photo: Uri?, val starred: Boolean)

fun Context.allowed(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
fun Context.toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
fun Context.launch(i: Intent) { runCatching { startActivity(i) }.onFailure { toast("No app can do that") } }

object Repo {
    fun people(c: Context): List<Person> {
        val out = LinkedHashMap<Long, Person>()
        runCatching {
            c.contentResolver.query(Phone.CONTENT_URI, arrayOf(Phone.CONTACT_ID, Phone.DISPLAY_NAME, Phone.NUMBER,
                Phone.PHOTO_URI, Phone.STARRED), null, null, "${Phone.DISPLAY_NAME} COLLATE LOCALIZED ASC")?.use {
                while (it.moveToNext()) {
                    val id = it.getLong(0); val number = it.getString(2) ?: continue
                    val old = out[id]
                    out[id] = old?.copy(numbers = (old.numbers + number).distinctBy { n -> n.filter(Char::isDigit) })
                        ?: Person(it.getString(1) ?: number, listOf(number), it.getString(3)?.let(Uri::parse), it.getInt(4) == 1)
                }
            }
        }
        return out.values.toList()
    }

    /** Name and photo for a number, or the number itself. */
    fun lookup(c: Context, number: String): Person {
        if (number.isBlank()) return Person("Unknown Caller", emptyList(), null, false)
        var result = Person(number, listOf(number), null, false)
        runCatching {
            val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
            c.contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME,
                ContactsContract.PhoneLookup.PHOTO_URI), null, null, null)?.use {
                if (it.moveToFirst()) result = result.copy(name = it.getString(0) ?: number, photo = it.getString(1)?.let(Uri::parse))
            }
        }
        return result
    }

    fun log(c: Context): List<Entry> {
        val out = ArrayList<Entry>()
        runCatching {
            c.contentResolver.query(CallLog.Calls.CONTENT_URI, arrayOf(CallLog.Calls._ID, CallLog.Calls.NUMBER,
                CallLog.Calls.TYPE, CallLog.Calls.DATE, CallLog.Calls.DURATION), null, null, "${CallLog.Calls.DATE} DESC")?.use {
                while (it.moveToNext() && out.size < 500)
                    out.add(Entry(it.getLong(0), it.getString(1) ?: "", it.getInt(2), it.getLong(3), it.getLong(4)))
            }
        }
        return out
    }

    fun delete(c: Context, ids: List<Long>) {
        runCatching {
            c.contentResolver.delete(CallLog.Calls.CONTENT_URI, "${CallLog.Calls._ID} IN (${ids.joinToString(",")})", null)
        }.onFailure { c.toast("Make Phone your default phone app to delete calls") }
    }

    fun call(c: Context, number: String) {
        if (number.isBlank()) return
        if (!c.allowed(Manifest.permission.CALL_PHONE)) { c.toast("Allow the Phone permission first"); return }
        runCatching { c.getSystemService(TelecomManager::class.java).placeCall(Uri.fromParts("tel", number, null), Bundle()) }
            .onFailure { c.toast("The call could not be placed") }
    }

    fun voicemail(c: Context) {
        if (!c.allowed(Manifest.permission.CALL_PHONE)) { c.toast("Allow the Phone permission first"); return }
        runCatching { c.getSystemService(TelecomManager::class.java).placeCall(Uri.fromParts("voicemail", "", null), Bundle()) }
            .onFailure { c.toast("Voicemail is not set up on this SIM") }
    }

    fun message(c: Context, number: String) {
        val i = Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null))
        runCatching { c.startActivity(Intent(i).setPackage("com.grimsystems.imessage")) }.onFailure { c.launch(i) }
    }
}
