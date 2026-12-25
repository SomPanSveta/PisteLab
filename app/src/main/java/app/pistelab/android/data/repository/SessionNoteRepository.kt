package app.pistelab.android.data.repository

import android.content.Context
import app.pistelab.android.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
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
    private data class CachedNote(val value: String?)

    private val noteCache = ConcurrentHashMap<String, CachedNote>()

    private val notesDir: File by lazy {
        File(context.filesDir, NOTES_DIR_NAME).apply { mkdirs() }
    }

    suspend fun getNoteForSession(sessionId: String): String? {
        if (sessionId.isBlank()) return null
        noteCache[sessionId]?.let { return it.value }
        return withContext(ioDispatcher) {
            noteCache[sessionId]?.let { return@withContext it.value }
            val file = sidecarFile(sessionId)
            val loaded = if (!file.isFile || file.length() == 0L) {
                null
            } else {
                runCatching {
                    file.readText(Charsets.UTF_8)
                        .trim()
                        .take(MAX_NOTE_LENGTH)
                        .takeIf { it.isNotEmpty() }
                }.getOrNull()
            }
            noteCache[sessionId] = CachedNote(loaded)
            loaded
        }
    }

    suspend fun saveNoteForSession(sessionId: String, rawNote: String?): String? = withContext(ioDispatcher) {
        if (sessionId.isBlank()) return@withContext null
        val normalized = normalizeNote(rawNote)
        noteCache[sessionId] = CachedNote(normalized)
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
        noteCache.remove(sessionId)
        runCatching { sidecarFile(sessionId).delete() }
    }

    private fun sidecarFile(sessionId: String): File {
        val safeName = sessionId.replace(SAFE_FILE_NAME_REGEX, "_")
        return File(notesDir, "$safeName.txt")
    }

    companion object {
        const val MAX_NOTE_LENGTH = 120
        private const val NOTES_DIR_NAME = "session_notes"
        private val SAFE_FILE_NAME_REGEX = Regex("[^A-Za-z0-9_-]")
        private val WHITESPACE_COLLAPSE_REGEX = Regex("\\s+")

        fun normalizeNote(rawNote: String?): String? {
            val cleaned = rawNote
                ?.replace(WHITESPACE_COLLAPSE_REGEX, " ")
                ?.trim()
                ?.take(MAX_NOTE_LENGTH)
                ?.trim()
            return cleaned?.takeIf { it.isNotEmpty() }
        }
    }
}
