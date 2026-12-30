package app.dozeoff.system

import androidx.core.util.AtomicFile
import app.dozeoff.core.HOUR
import app.dozeoff.core.Saved
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import kotlinx.serialization.json.Json

/** Everything saved, in one JSON file that is replaced whole: a power cut leaves the previous one. */
internal class SavedStore(private val file: File) {
    private val atomic = AtomicFile(file)

    /** Where the last file that could not be read is kept for a week. */
    val broken = File(file.path + ".broken")

    /** `onBroken`: there was a file, but it could not be understood. */
    fun load(onBroken: (Exception) -> Unit = {}): Saved {
        if (broken.lastModified() < System.currentTimeMillis() - KEPT) broken.delete()
        val bytes = try {
            atomic.readFully()
        } catch (_: FileNotFoundException) {
            return Saved()
        } catch (error: IOException) {
            // A damaged storage: better with the factory profiles than an app that never opens.
            onBroken(error)
            return Saved()
        }
        return try {
            json.decodeFromString<Saved>(bytes.decodeToString())
        } catch (error: Exception) {
            try {
                broken.writeBytes(bytes)
            } catch (full: IOException) {
                error.addSuppressed(full)
            }
            onBroken(error)
            Saved()
        }
    }

    fun save(saved: Saved) {
        val bytes = json.encodeToString(saved).encodeToByteArray()
        val out = atomic.startWrite()
        try {
            out.write(bytes)
            atomic.finishWrite(out)
        } catch (error: Exception) {
            atomic.failWrite(out)
            throw error
        }
    }

    private companion object {
        /** It has names of apps in it. Enough to recover something from it, and no more. */
        const val KEPT = 7 * 24 * HOUR

        val json = Json {
            ignoreUnknownKeys = true
            // A choice of a newer version that this one does not know falls back to the usual value.
            coerceInputValues = true
            // A new factory value in an update must not change the profiles of the person.
            encodeDefaults = true
        }
    }
}
