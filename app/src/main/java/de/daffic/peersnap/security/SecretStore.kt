package de.daffic.peersnap.security

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.SecureRandom

/** Speichert benannte Zufallsgeheimnisse, verpackt über [wrapper], je eine Datei in [dir]. */
class SecretStore(private val dir: File, private val wrapper: SecretWrapper) {
    private val random = SecureRandom()

    @Synchronized
    fun getOrCreate(name: String, size: Int): ByteArray {
        require(NAME_REGEX.matches(name)) { "Ungültiger Name: '$name'" }
        require(size > 0) { "size muss > 0 sein" }
        dir.mkdirs()
        val file = File(dir, "$name.secret")
        return if (file.exists()) read(file, name, size) else create(file, size)
    }

    private fun read(file: File, name: String, size: Int): ByteArray {
        val blob = file.readBytes()
        if (blob.isEmpty()) throw SecretCorruptedException("Secret '$name' ist leer")
        val plain = try {
            wrapper.unwrap(blob)
        } catch (e: AuthRequiredException) {
            throw e
        } catch (e: KeyInvalidatedException) {
            throw e
        } catch (e: DeviceNotSecureException) {
            throw e
        } catch (e: Exception) {
            throw SecretCorruptedException("Secret '$name' nicht entschlüsselbar", e)
        }
        if (plain.size != size) {
            throw SecretCorruptedException("Secret '$name' hat Länge ${plain.size}, erwartet $size")
        }
        return plain
    }

    private fun create(file: File, size: Int): ByteArray {
        val plain = ByteArray(size).also(random::nextBytes)
        val tmp = File(dir, "${file.name}.tmp")
        tmp.writeBytes(wrapper.wrap(plain))
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE)
        return plain
    }

    private companion object {
        val NAME_REGEX = Regex("[a-z0-9_-]+")
    }
}
