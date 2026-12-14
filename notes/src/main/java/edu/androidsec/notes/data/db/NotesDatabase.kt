package edu.androidsec.notes.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import edu.androidsec.notes.security.NotesCryptoManager

@Database(
    entities = [NoteEntity::class],
    version = 4,
    exportSchema = false
)
abstract class NotesDatabase : RoomDatabase() {

    abstract fun noteDao(): NoteDao

    companion object {
        private const val NAME = "notes.db"

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE notes ADD COLUMN tags TEXT NOT NULL DEFAULT ''"
                )
                db.execSQL(
                    "ALTER TABLE notes ADD COLUMN is_secret INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE notes ADD COLUMN is_pending_delete INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        internal fun migration3To4(crypto: NotesCryptoManager) = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE notes ADD COLUMN title_cipher TEXT"
                )
                db.execSQL(
                    "ALTER TABLE notes ADD COLUMN title_iv TEXT"
                )
                db.execSQL(
                    "ALTER TABLE notes ADD COLUMN body_cipher TEXT"
                )
                db.execSQL(
                    "ALTER TABLE notes ADD COLUMN body_iv TEXT"
                )
                db.execSQL(
                    "ALTER TABLE notes ADD COLUMN tags_cipher TEXT"
                )
                db.execSQL(
                    "ALTER TABLE notes ADD COLUMN tags_iv TEXT"
                )

                val cursor = db.query(
                    """
            SELECT id, title, body, tags
            FROM notes
            WHERE is_secret = 1
            """.trimIndent()
                )

                cursor.use {
                    while (it.moveToNext()) {
                        val id = it.getLong(0)
                        val title = it.getString(1)
                        val body = it.getString(2)
                        val tags = it.getString(3)

                        val encryptedTitle = crypto.encrypt(title)
                        val encryptedBody = crypto.encrypt(body)
                        val encryptedTags = crypto.encrypt(tags)

                        db.execSQL(
                            """
                    UPDATE notes
                    SET
                        title = '',
                        body = '',
                        tags = '',
                        title_cipher = ?,
                        title_iv = ?,
                        body_cipher = ?,
                        body_iv = ?,
                        tags_cipher = ?,
                        tags_iv = ?
                    WHERE id = ?
                    """.trimIndent(),
                            arrayOf<Any>(
                                encryptedTitle.cipherText,
                                encryptedTitle.iv,
                                encryptedBody.cipherText,
                                encryptedBody.iv,
                                encryptedTags.cipherText,
                                encryptedTags.iv,
                                id
                            )
                        )
                    }
                }
            }
        }

        fun create(context: Context): NotesDatabase {
            val crypto = NotesCryptoManager()
            return Room.databaseBuilder(
                context.applicationContext,
                NotesDatabase::class.java,
                NAME
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, migration3To4(crypto))
                .addCallback(SeedCallback)
                .build()
        }
    }

    private object SeedCallback : Callback() {
        override fun onCreate(db: SupportSQLiteDatabase) {
            val now = System.currentTimeMillis()
            db.execSQL(
                "INSERT INTO notes (id, title, body, photo_path, updated_at) VALUES " +
                    "(1, 'Подготовиться к защите ЛР2', " +
                    "'Проверить каждую точку входа через adb: am start, am broadcast, content query.', NULL, ${now - 2000}), " +
                    "(2, 'Прочитать лекцию 6', " +
                    "'Явные и неявные интенты, android:exported, PendingIntent и FLAG_IMMUTABLE.', NULL, ${now - 1000}), " +
                    "(3, 'Список покупок', " +
                    "'Молоко, хлеб, кофе.', NULL, $now)"
            )
        }
    }
}
