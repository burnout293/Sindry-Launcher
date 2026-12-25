package io.github.burnout293.launcher.search

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Phone as PhoneTable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import io.github.burnout293.launcher.apps.plain
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class Contact(val id: Long, val name: String, val number: String, val starred: Boolean, val photo: String?) {
    val search: String = plain(name)
}

object Contacts {
    fun allowed(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    /** Everyone with a phone number, favourites first. */
    suspend fun read(context: Context): List<Contact> = withContext(Dispatchers.IO) {
        if (!allowed(context)) return@withContext emptyList()
        val columns = arrayOf(
            PhoneTable.CONTACT_ID, PhoneTable.DISPLAY_NAME, PhoneTable.NUMBER, PhoneTable.STARRED, PhoneTable.PHOTO_THUMBNAIL_URI, PhoneTable.IS_SUPER_PRIMARY,
        )
        val order = "${PhoneTable.STARRED} DESC, ${PhoneTable.SORT_KEY_PRIMARY}, ${PhoneTable.IS_SUPER_PRIMARY} DESC"
        val seen = HashSet<Pair<Long, String>>()
        val list = ArrayList<Contact>()
        context.contentResolver.query(PhoneTable.CONTENT_URI, columns, null, null, order)?.use { rows ->
            while (rows.moveToNext()) {
                val number = rows.getString(2) ?: continue
                val id = rows.getLong(0)
                // Accounts often hold the same number twice, written differently.
                if (!seen.add(id to number.filter(Char::isDigit).takeLast(9))) continue
                list += Contact(id, rows.getString(1) ?: number, number, rows.getInt(3) == 1, rows.getString(4))
            }
        }
        list
    }

    suspend fun photo(context: Context, uri: String): ImageBitmap? = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.openInputStream(Uri.parse(uri))?.use(BitmapFactory::decodeStream)?.asImageBitmap()
        } catch (_: Exception) {
            null // The contact lost its picture in the meantime: its initial will do.
        }
    }

    fun call(context: Context, contact: Contact, direct: Boolean): Intent {
        val uri = Uri.fromParts("tel", contact.number, null)
        val may = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        return Intent(if (direct && may) Intent.ACTION_CALL else Intent.ACTION_DIAL, uri)
    }

    fun write(contact: Contact): Intent = Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", contact.number, null))
}
