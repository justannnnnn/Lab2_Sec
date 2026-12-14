import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import edu.androidsec.notes.data.db.NotesDatabase
import edu.androidsec.notes.data.db.toDomain
import edu.androidsec.notes.security.NotesCryptoManager
import junit.framework.TestCase.assertEquals
import junit.framework.TestCase.assertFalse
import junit.framework.TestCase.assertNotNull
import junit.framework.TestCase.assertNull
import junit.framework.TestCase.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NotesMigrationTest34 {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun migration3To4_encryptsSecretNotesAndPreservesNormalNotes() {
        val dbName = "migration_test.db"
        context.deleteDatabase(dbName)

        val normalUpdatedAt = 1000L
        val secretUpdatedAt = 2000L

        // Создаём исходную базу версии 3.
        val helper = androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration
            .builder(context)
            .name(dbName)
            .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(3) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS notes (
                            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            title TEXT NOT NULL,
                            body TEXT NOT NULL,
                            photo_path TEXT,
                            updated_at INTEGER NOT NULL,
                            tags TEXT NOT NULL DEFAULT '',
                            is_secret INTEGER NOT NULL DEFAULT 0,
                            is_pending_delete INTEGER NOT NULL DEFAULT 0
                        )
                        """.trimIndent()
                    )

                    db.execSQL(
                        """
                        INSERT INTO notes (
                            id, title, body, photo_path, updated_at,
                            tags, is_secret, is_pending_delete
                        ) VALUES (
                            1, 'Normal title', 'Normal body', NULL,
                            $normalUpdatedAt, 'normal_tag', 0, 0
                        )
                        """.trimIndent()
                    )

                    db.execSQL(
                        """
                        INSERT INTO notes (
                            id, title, body, photo_path, updated_at,
                            tags, is_secret, is_pending_delete
                        ) VALUES (
                            2, 'Secret title', 'Secret body', NULL,
                            $secretUpdatedAt, 'secret_tag', 1, 0
                        )
                        """.trimIndent()
                    )
                }

                override fun onUpgrade(
                    db: SupportSQLiteDatabase,
                    oldVersion: Int,
                    newVersion: Int
                ) = Unit
            })
            .build()

        val openHelper = FrameworkSQLiteOpenHelperFactory().create(helper)
        openHelper.writableDatabase.close()

        // Открываем базу через Room: должна выполниться миграция 3 -> 4.
        val roomDb = Room.databaseBuilder(
            context,
            NotesDatabase::class.java,
            dbName
        )
            .addMigrations(
                NotesDatabase.migration3To4(NotesCryptoManager())
            )
            .allowMainThreadQueries()
            .build()

        try {
            val db = roomDb.openHelper.writableDatabase

            // Проверяем обычную заметку.
            db.query(
                "SELECT title, body, tags, is_secret, updated_at, title_cipher " +
                    "FROM notes WHERE id = 1"
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("Normal title", cursor.getString(0))
                assertEquals("Normal body", cursor.getString(1))
                assertEquals("normal_tag", cursor.getString(2))
                assertEquals(0, cursor.getInt(3))
                assertEquals(normalUpdatedAt, cursor.getLong(4))
                assertNull(cursor.getString(5))
            }

            // Проверяем секретную заметку.
            db.query(
                """
                SELECT title, body, tags, is_secret, updated_at,
                       title_cipher, title_iv,
                       body_cipher, body_iv,
                       tags_cipher, tags_iv
                FROM notes WHERE id = 2
                """.trimIndent()
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())

                assertEquals("", cursor.getString(0))
                assertEquals("", cursor.getString(1))
                assertEquals("", cursor.getString(2))
                assertEquals(1, cursor.getInt(3))
                assertEquals(secretUpdatedAt, cursor.getLong(4))

                for (column in 5..10) {
                    assertNotNull(cursor.getString(column))
                    assertFalse(cursor.getString(column).isNullOrEmpty())
                }
            }

            // Проверяем, что зашифрованные данные можно расшифровать.
            val crypto = NotesCryptoManager()

            val entity = runBlocking { roomDb.noteDao().getById(2) }

            assertNotNull(entity)

            val decrypted = requireNotNull(entity).toDomain(crypto)

            assertEquals("Secret title", decrypted.title)
            assertEquals("Secret body", decrypted.body)
            assertEquals("secret_tag", decrypted.tags)
            assertTrue(decrypted.isSecret)

        } finally {
            roomDb.close()
            context.deleteDatabase(dbName)
        }
    }
}
