package edu.androidsec.notes.data

import edu.androidsec.notes.data.db.NoteDao
import edu.androidsec.notes.data.db.toDomain
import edu.androidsec.notes.data.db.toEntity
import edu.androidsec.notes.domain.Note
import edu.androidsec.notes.domain.NoteSortOrder
import edu.androidsec.notes.domain.NoteValidationRules
import edu.androidsec.notes.security.NotesCryptoManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Порт доступа к заметкам. ViewModel-и зависят только от него. */
interface NotesRepository {
    fun observeAll(): Flow<List<Note>>

    fun search(
        query: String,
        sortOrder: NoteSortOrder = NoteSortOrder.UPDATED_NEWEST
    ): Flow<List<Note>>

    suspend fun get(id: Long): Note?
    suspend fun save(note: Note): Long

    suspend fun markPendingDelete(id: Long)
    suspend fun restore(id: Long)
    suspend fun finalizeDelete(id: Long)
    suspend fun finalizeAllPendingDeletes()
}

class RoomNotesRepository(
    private val dao: NoteDao,
    private val crypto: NotesCryptoManager
) : NotesRepository {

    override fun observeAll(): Flow<List<Note>> =
        dao.observeAll().map { list ->
            list.map { it.toDomain(crypto) }
        }

    override fun search(
        query: String,
        sortOrder: NoteSortOrder
    ): Flow<List<Note>> {
        val normalizedQuery = query.trim()

        return dao.observeAll().map { entities ->
            val notes = entities.map { entity ->
                entity.toDomain(crypto)
            }

            val filteredNotes = if (normalizedQuery.isBlank()) {
                notes
            } else {
                notes.filter { note ->
                    !note.isSecret && (
                        note.title.contains(normalizedQuery, ignoreCase = true) ||
                            note.body.contains(normalizedQuery, ignoreCase = true) ||
                            note.tags.contains(normalizedQuery, ignoreCase = true)
                        )
                }
            }

            when (sortOrder) {
                NoteSortOrder.UPDATED_NEWEST ->
                    filteredNotes.sortedByDescending { it.updatedAt }

                NoteSortOrder.UPDATED_OLDEST ->
                    filteredNotes.sortedBy { it.updatedAt }

                NoteSortOrder.TITLE_ASC ->
                    filteredNotes.sortedBy { it.title.lowercase() }
            }
        }
    }

    override suspend fun get(id: Long): Note? =
        dao.getById(id)?.toDomain(crypto)

    override suspend fun save(note: Note): Long {
        require(NoteValidationRules.validateNote(note)) {
            "Note contains invalid data"
        }

        val stamped = note.copy(
            updatedAt = System.currentTimeMillis()
        )

        val rowId = dao.upsert(stamped.toEntity(crypto))

        return if (note.isNew) rowId else note.id
    }

    override suspend fun markPendingDelete(id: Long) {
        dao.markPendingDelete(id)
    }

    override suspend fun restore(id: Long) {
        dao.restore(id)
    }

    override suspend fun finalizeDelete(id: Long) {
        dao.deleteById(id)
    }

    override suspend fun finalizeAllPendingDeletes() {
        dao.deleteAllPending()
    }
}
