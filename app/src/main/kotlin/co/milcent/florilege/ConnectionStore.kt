package co.milcent.florilege

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.core.content.edit
import co.milcent.florilege.immich.Connection
import co.milcent.florilege.immich.ConnectionFailure
import co.milcent.florilege.immich.ConnectionProblem
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import java.util.Base64
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Where the connection stays between two starts. */
interface Connections {
    /** Tells the keys of two phones apart in the Immich settings. */
    val installation: String

    /** Filled in for the person who has to sign in again. */
    val address: String?

    /** Whose photos were sorted, still known after [expire]. */
    val userId: String?

    /** The key was refused: only it is forgotten. */
    val isExpired: Boolean

    fun load(): Connection?

    fun save(connection: Connection)

    fun expire()

    fun clear()
}

/** Keeps the server address and the Immich key, encrypted by a key that never leaves the phone's secure chip. */
class ConnectionStore(
    context: Context,
) : Connections {
    private val preferences = context.getSharedPreferences("connection", Context.MODE_PRIVATE)

    override val installation: String
        get() =
            preferences.getString(INSTALLATION, null)
                ?: UUID
                    .randomUUID()
                    .toString()
                    .take(6)
                    .also { preferences.edit { putString(INSTALLATION, it) } }

    override val address: String? get() = preferences.getString(ORIGIN, null)

    override val userId: String? get() = preferences.getString(USER, null)

    override val isExpired: Boolean get() = userId != null && !preferences.contains(SECRET)

    override fun load(): Connection? {
        val origin = address ?: return null
        val userId = userId ?: return null
        val sealed = preferences.getString(SECRET, null) ?: return null
        val secret =
            try {
                open(sealed)
            } catch (_: GeneralSecurityException) {
                // The system key is gone (restored phone): sign in again.
                return null
            } catch (_: ProviderException) {
                // The secure chip does not answer.
                return null
            }
        return Connection(
            origin,
            secret,
            userId,
            preferences.getString(NAME, null).orEmpty(),
            preferences.getBoolean(TRASH, false),
        )
    }

    override fun save(connection: Connection) {
        val sealed =
            try {
                seal(connection.apiKey)
            } catch (e: GeneralSecurityException) {
                throw ConnectionFailure(ConnectionProblem.REFUSED, e)
            } catch (e: ProviderException) {
                throw ConnectionFailure(ConnectionProblem.REFUSED, e)
            }
        preferences.edit {
            putString(ORIGIN, connection.origin)
            putString(SECRET, sealed)
            putString(USER, connection.userId)
            putString(NAME, connection.userName)
            putBoolean(TRASH, connection.canTrash)
        }
    }

    override fun expire() = preferences.edit { remove(SECRET) }

    override fun clear() {
        preferences.edit {
            remove(ORIGIN)
            remove(SECRET)
            remove(USER)
            remove(NAME)
            remove(TRASH)
        }
    }

    private fun seal(text: String): String {
        val cipher = Cipher.getInstance(CIPHER)
        cipher.init(Cipher.ENCRYPT_MODE, systemKey())
        return Base64.getEncoder().encodeToString(cipher.iv + cipher.doFinal(text.encodeToByteArray()))
    }

    private fun open(sealed: String): String {
        val bytes = Base64.getDecoder().decode(sealed)
        val cipher = Cipher.getInstance(CIPHER)
        cipher.init(Cipher.DECRYPT_MODE, systemKey(), GCMParameterSpec(128, bytes, 0, IV_SIZE))
        return cipher.doFinal(bytes, IV_SIZE, bytes.size - IV_SIZE).decodeToString()
    }

    private fun systemKey(): SecretKey {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec
                .Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "connection"
        const val CIPHER = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
        const val INSTALLATION = "installation"
        const val ORIGIN = "origin"
        const val SECRET = "secret"
        const val USER = "user"
        const val NAME = "name"
        const val TRASH = "trash"
    }
}
