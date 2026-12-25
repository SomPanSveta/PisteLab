package app.pistelab.android.data.repository

import android.content.Context
import app.pistelab.android.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * Persists a short user-authored day note / caption (e.g. "Knee-deep powder") per session as a
 * lightweight UTF-8 sidecar file under `filesDir/session_notes/` (zero Room schema migration).
 */
@Singleton
class SessionNoteRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    private val notesDir: File by lazy {
        File(context.filesDir, NOTES_DIR_NAME).apply { mkdirs() }
    }

    suspend fun getNoteForSession(sessionId: String): String? = withContext(ioDispatcher) {
        if (sessionId.isBlank()) return@withContext null
        val file = sidecarFile(sessionId)
        if (!file.isFile || file.length() == 0L) return@withContext null
        runCatching {
            file.readText(Charsets.UTF_8)
                .trim()
                .take(MAX_NOTE_LENGTH)
                .takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    suspend fun saveNoteForSession(sessionId: String, rawNote: String?): String? = withContext(ioDispatcher) {
        if (sessionId.isBlank()) return@withContext null
        val normalized = normalizeNote(rawNote)
        val target = sidecarFile(sessionId)
        if (normalized == null) {
            runCatching { target.delete() }
            return@withContext null
        }
        runCatching {
            val tmp = File(notesDir, "${target.name}.tmp")
            tmp.writeText(normalized, Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                target.writeText(normalized, Charsets.UTF_8)
                tmp.delete()
            }
        }
        normalized
    }

    suspend fun deleteNoteForSession(sessionId: String) = withContext(ioDispatcher) {
        if (sessionId.isBlank()) return@withContext
        runCatching { sidecarFile(sessionId).delete() }
    }

    private fun sidecarFile(sessionId: String): File {
        val safeName = sessionId.replace(Regex("[^A-Za-z0-9_-]"), "_")
        return File(notesDir, "$safeName.txt")
    }

    companion object {
        const val MAX_NOTE_LENGTH = 120
        private const val NOTES_DIR_NAME = "session_notes"

        fun normalizeNote(rawNote: String?): String? {
            val cleaned = rawNote
                ?.replace(Regex("\\s+"), " ")
                ?.trim()
                ?.take(MAX_NOTE_LENGTH)
                ?.trim()
            return cleaned?.takeIf { it.isNotEmpty() }
        }
    }
}
