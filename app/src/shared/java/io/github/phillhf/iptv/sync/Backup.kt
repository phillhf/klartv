package io.github.phillhf.iptv.sync

import io.github.phillhf.iptv.data.readLimited
import io.github.phillhf.iptv.platform.AppContext
import io.github.phillhf.iptv.t
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Sicherung als Datei: derselbe Stand wie beim Abgleich, gepackt und mit einem Passwort verschlüsselt, weil die
 * Zugangsdaten der Anbieter darin stehen. Aufbau: Kennung, 16 Byte Salz, dann AES-GCM wie in [SyncCrypto].
 */
object Backup {
    const val MIN_PASSWORD = 8
    const val EXTENSION = "klartv"
    private val MAGIC = "KLARTV-SICHERUNG-1\n".toByteArray()
    private const val SALT = 16

    // Bremst das Durchprobieren von Passwörtern; gehört zur Kennung oben und darf sich nur mit ihr ändern
    private const val ROUNDS = 200_000

    /** Geöffnete Sicherung: von welchem Gerät, von wann, und der Stand für [SyncData.import]. */
    class Content(val device: String, val time: Long, val data: ByteArray)

    fun create(context: AppContext, device: String, password: String): ByteArray = seal(SyncData.export(context, device), password)

    internal fun seal(data: ByteArray, password: String): ByteArray {
        require(password.length >= MIN_PASSWORD)
        val salt = ByteArray(SALT).also { SecureRandom().nextBytes(it) }
        val packed = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(data) } }.toByteArray()
        return MAGIC + salt + SyncCrypto.encrypt(key(password, salt), packed)
    }

    fun open(file: ByteArray, password: String): Content {
        if (!isBackup(file)) throw IOException(t("Das ist keine Sicherung von Klar TV."))
        val salt = file.copyOfRange(MAGIC.size, MAGIC.size + SALT)
        val packed = try {
            SyncCrypto.decrypt(key(password, salt), file.copyOfRange(MAGIC.size + SALT, file.size))
        } catch (e: IOException) {
            throw IOException(t("Das Passwort passt nicht, oder die Datei ist beschädigt."))
        }
        val data = GZIPInputStream(packed.inputStream()).use { it.readLimited(MAX_DATA) }
        val root = JSONObject(String(data))
        return Content(root.optString("device"), root.optLong("time"), data)
    }

    fun isBackup(file: ByteArray): Boolean =
        file.size > MAGIC.size + SALT && MAGIC.indices.all { file[it] == MAGIC[it] }

    private fun key(password: String, salt: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(password.toCharArray(), salt, ROUNDS, 256)).encoded
}
