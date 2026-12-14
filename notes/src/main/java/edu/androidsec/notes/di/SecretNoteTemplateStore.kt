package edu.androidsec.notes.di

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import edu.androidsec.notes.security.EncryptedValue
import edu.androidsec.notes.security.NotesCryptoManager
import kotlinx.coroutines.flow.first
import org.json.JSONObject

private val Context.secretNoteTemplateDataStore by preferencesDataStore(
    name = "secret_note_template"
)

data class SecretNoteTemplate(
    val title: String = "",
    val body: String = "",
    val tags: String = ""
)

class SecretNoteTemplateStore(
    context: Context,
    private val crypto: NotesCryptoManager
) {
    private val dataStore = context.applicationContext.secretNoteTemplateDataStore

    companion object {
        private val TEMPLATE_CIPHER = stringPreferencesKey("template_cipher")
        private val TEMPLATE_IV = stringPreferencesKey("template_iv")
    }

    suspend fun saveTemplate(template: SecretNoteTemplate) {
        val json = JSONObject()
            .put("title", template.title)
            .put("body", template.body)
            .put("tags", template.tags)
            .toString()

        val encrypted = crypto.encrypt(json)

        dataStore.edit { preferences ->
            preferences[TEMPLATE_CIPHER] = encrypted.cipherText
            preferences[TEMPLATE_IV] = encrypted.iv
        }
    }

    suspend fun getTemplate(): SecretNoteTemplate? {
        val preferences = dataStore.data.first()

        val cipherText = preferences[TEMPLATE_CIPHER] ?: return null
        val iv = preferences[TEMPLATE_IV] ?: return null

        val decrypted = crypto.decrypt(
            EncryptedValue(
                cipherText = cipherText,
                iv = iv
            )
        )

        val json = JSONObject(decrypted)

        return SecretNoteTemplate(
            title = json.optString("title"),
            body = json.optString("body"),
            tags = json.optString("tags")
        )
    }

    suspend fun clearTemplate() {
        dataStore.edit { preferences ->
            preferences.remove(TEMPLATE_CIPHER)
            preferences.remove(TEMPLATE_IV)
        }
    }
}
