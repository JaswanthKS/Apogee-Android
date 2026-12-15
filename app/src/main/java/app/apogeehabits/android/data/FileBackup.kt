package app.apogeehabits.android.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.LocalDate

/** "Export to file" / "Import from file": the same JSON as the Drive backup, or a CSV for spreadsheets. */
object FileBackup {
    fun fileName(ext: String): String = "apogee-backup-${LocalDate.now()}.$ext"

    suspend fun write(context: Context, uri: Uri, text: String) = withContext(Dispatchers.IO) {
        (context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("Can't open that file"))
            .use { it.write(text.toByteArray(Charsets.UTF_8)) }
    }

    suspend fun read(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("Can't open that file")
        input.use { s ->
            val bytes = s.readBytes()
            if (bytes.size > 50 * 1024 * 1024) throw IOException("That file is too large")
            String(bytes, Charsets.UTF_8)
        }
    }
}
