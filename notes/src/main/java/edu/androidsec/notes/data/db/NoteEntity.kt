package edu.androidsec.notes.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import edu.androidsec.notes.domain.Note
import edu.androidsec.notes.security.EncryptedValue
import edu.androidsec.notes.security.NotesCryptoManager

@Entity(tableName = "notes")
data class NoteEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val title: String,
    val body: String,
    @ColumnInfo(name = "photo_path")
    val photoPath: String?,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
    @ColumnInfo(defaultValue = "''")
    val tags: String = "",
    @ColumnInfo(name = "is_secret", defaultValue = "0")
    val isSecret: Boolean = false,
    @ColumnInfo(name = "is_pending_delete", defaultValue = "0")
    val isPendingDelete: Boolean = false,
    @ColumnInfo(name = "title_cipher")
    val titleCipher: String? = null,
    @ColumnInfo(name = "title_iv")
    val titleIv: String? = null,
    @ColumnInfo(name = "body_cipher")
    val bodyCipher: String? = null,
    @ColumnInfo(name = "body_iv")
    val bodyIv: String? = null,
    @ColumnInfo(name = "tags_cipher")
    val tagsCipher: String? = null,
    @ColumnInfo(name = "tags_iv")
    val tagsIv: String? = null
)

fun NoteEntity.toDomain(crypto: NotesCryptoManager): Note {
    if (!isSecret) {
        return Note(
            id = id,
            title = title,
            body = body,
            photoPath = photoPath,
            updatedAt = updatedAt,
            tags = tags,
            isSecret = false
        )
    }

    return Note(
        id = id,
        title = crypto.decrypt(
            EncryptedValue(
                cipherText = requireNotNull(titleCipher),
                iv = requireNotNull(titleIv)
            )
        ),
        body = crypto.decrypt(
            EncryptedValue(
                cipherText = requireNotNull(bodyCipher),
                iv = requireNotNull(bodyIv)
            )
        ),
        photoPath = photoPath,
        updatedAt = updatedAt,
        tags = crypto.decrypt(
            EncryptedValue(
                cipherText = requireNotNull(tagsCipher),
                iv = requireNotNull(tagsIv)
            )
        ),
        isSecret = true
    )
}

fun Note.toEntity(
    crypto: NotesCryptoManager
): NoteEntity {
    if (!isSecret) {
        return NoteEntity(
            id = id,
            title = title,
            body = body,
            photoPath = photoPath,
            updatedAt = updatedAt,
            tags = tags,
            isSecret = false
        )
    }

    val encryptedTitle = crypto.encrypt(title)
    val encryptedBody = crypto.encrypt(body)
    val encryptedTags = crypto.encrypt(tags)

    return NoteEntity(
        id = id,
        title = "",
        body = "",
        photoPath = photoPath,
        updatedAt = updatedAt,
        tags = "",
        isSecret = true,
        titleCipher = encryptedTitle.cipherText,
        titleIv = encryptedTitle.iv,
        bodyCipher = encryptedBody.cipherText,
        bodyIv = encryptedBody.iv,
        tagsCipher = encryptedTags.cipherText,
        tagsIv = encryptedTags.iv
    )
}
