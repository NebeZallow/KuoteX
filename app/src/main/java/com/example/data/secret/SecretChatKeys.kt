package com.example.data.secret

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.core.util.AtomicFile
import com.google.crypto.tink.subtle.AesGcmJce
import com.google.crypto.tink.subtle.Base64
import com.google.crypto.tink.subtle.EllipticCurves
import com.google.crypto.tink.subtle.Hex
import com.google.crypto.tink.subtle.Hkdf
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.spec.ECGenParameterSpec
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val PROTOCOL = "KuoteX/secret/v1"
private const val WRAPPING_ALIAS = "kuotex.secret.wrap.v1"
private const val KEYSTORE = "AndroidKeyStore"
private const val IV_SIZE = 12

/** A length prefix keeps e.g. two different UID pairs from sharing the same transcript. */
private fun frame(vararg parts: String): ByteArray {
    val bytes = ByteArrayOutputStream()
    DataOutputStream(bytes).use { out ->
        for (part in parts) {
            val utf8 = part.toByteArray()
            out.writeInt(utf8.size)
            out.write(utf8)
        }
    }
    return bytes.toByteArray()
}

private fun digest(vararg parts: String): ByteArray =
    MessageDigest.getInstance("SHA-256").digest(frame(*parts))

private fun decode(value: String): ByteArray = Base64.decode(value).also {
    require(Base64.encode(it) == value) { "Non-canonical Base64" }
}

private fun wrappingKey(create: Boolean): SecretKey {
    val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
    (store.getKey(WRAPPING_ALIAS, null) as? SecretKey)?.let { return it }
    check(create && !store.containsAlias(WRAPPING_ALIAS)) { "Missing device key" }
    val spec = KeyGenParameterSpec.Builder(
        WRAPPING_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
    ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(256)
        .build()
    return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).run {
        init(spec)
        generateKey()
    }
}

/** Synchronous IO. Each device keeps one wrapped P-256 private key per account and session. */
class SecretChatKeys internal constructor(
    private val directory: File,
    private val deviceKey: (create: Boolean) -> SecretKey
) {
    constructor(context: Context) : this(File(context.noBackupFilesDir, "secret_keys"), ::wrappingKey)

    private companion object {
        // Serializes first-use pinning and Keystore initialization across repository instances.
        val lock = Any()
    }

    /** Retrying the same invitation never replaces an already published public key. */
    fun create(owner: String, sessionId: String): String = synchronized(lock) {
        val slot = slot(owner, sessionId)
        if (slot.file.baseFile.exists()) {
            val existing = slot.load()
            existing.privateKey.fill(0)
            return@synchronized existing.publicKey
        }
        val pair = KeyPairGenerator.getInstance("EC").run {
            initialize(ECGenParameterSpec("secp256r1"))
            generateKeyPair()
        }
        val record = Record(Base64.encode(pair.public.encoded), "", pair.private.encoded)
        try {
            slot.save(record, create = true)
            record.publicKey
        } finally {
            record.privateKey.fill(0)
        }
    }

    fun open(
        owner: String,
        sessionId: String,
        initiator: String,
        recipient: String,
        initiatorKey: String,
        recipientKey: String
    ): SecretCipher = synchronized(lock) {
        require(initiator.isNotBlank() && recipient.isNotBlank() && initiator != recipient)
        require(owner == initiator || owner == recipient)
        require(initiatorKey != recipientKey && initiatorKey.length in 1..256 && recipientKey.length in 1..256)
        val slot = slot(owner, sessionId)
        val binding = digest(PROTOCOL, sessionId, initiator, recipient, initiatorKey, recipientKey)
        val pin = Hex.encode(binding)
        val record = slot.load()
        try {
            val starting = owner == initiator
            check(record.publicKey == if (starting) initiatorKey else recipientKey) { "Local key mismatch" }
            check(record.pin.isEmpty() || record.pin == pin) { "Secret chat keys changed" }
            val peer = EllipticCurves.getEcPublicKey(decode(if (starting) recipientKey else initiatorKey))
            require(peer.w != EllipticCurves.getEcPublicKey(decode(record.publicKey)).w)
            // Tink verifies the curve parameters and the peer point before ECDH.
            val secret = EllipticCurves.computeSharedSecret(EllipticCurves.getEcPrivateKey(record.privateKey), peer)
            val material = try {
                Hkdf.computeHkdf("HmacSHA256", secret, binding, frame(PROTOCOL, "traffic + fingerprint"), 96)
            } finally {
                secret.fill(0)
            }
            try {
                val cipher = SecretCipher(owner, initiator, recipient, material)
                if (record.pin.isEmpty()) slot.save(record.copy(pin = pin), create = false)
                cipher
            } finally {
                material.fill(0)
            }
        } finally {
            record.privateKey.fill(0)
        }
    }

    private fun slot(owner: String, sessionId: String): Slot {
        require(owner.isNotBlank() && sessionId.isNotBlank())
        val aad = digest(PROTOCOL, "storage", owner, sessionId)
        return Slot(AtomicFile(File(directory, Hex.encode(aad))), aad)
    }

    private data class Record(val publicKey: String, val pin: String, val privateKey: ByteArray)

    private inner class Slot(val file: AtomicFile, val aad: ByteArray) {
        fun load(): Record {
            val sealed = file.readFully()
            require(sealed.size > IV_SIZE + 16)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, deviceKey(false), GCMParameterSpec(128, sealed, 0, IV_SIZE))
            cipher.updateAAD(aad)
            val plain = cipher.doFinal(sealed, IV_SIZE, sealed.size - IV_SIZE)
            try {
                val stream = DataInputStream(plain.inputStream())
                return Record(stream.readUTF(), stream.readUTF(), stream.readBytes())
            } finally {
                plain.fill(0)
            }
        }

        fun save(record: Record, create: Boolean) {
            val header = ByteArrayOutputStream()
            DataOutputStream(header).use {
                it.writeUTF(record.publicKey)
                it.writeUTF(record.pin)
            }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, deviceKey(create))
            check(cipher.iv.size == IV_SIZE)
            cipher.updateAAD(aad)
            val plain = header.toByteArray() + record.privateKey
            val sealed = try {
                cipher.iv + cipher.doFinal(plain)
            } finally {
                plain.fill(0)
            }
            val stream = file.startWrite()
            try {
                stream.write(sealed)
                file.finishWrite(stream)
            } catch (e: Exception) {
                file.failWrite(stream)
                throw e
            }
            // AtomicFile reports some commit failures only to Logcat. Never return an unpinned cipher.
            check(file.readFully().contentEquals(sealed)) { "Could not persist secret chat key" }
        }
    }
}

/** Independent AES-256-GCM keys per direction. The last HKDF block is only for manual verification. */
class SecretCipher internal constructor(
    private val owner: String,
    private val initiator: String,
    private val recipient: String,
    material: ByteArray
) {
    private val fromInitiator = AesGcmJce(material.copyOfRange(0, 32))
    private val fromRecipient = AesGcmJce(material.copyOfRange(32, 64))
    private val verification = material.copyOfRange(64, 96)
    val fingerprint: ByteArray get() = verification.copyOf()

    private fun key(senderId: String) = when (senderId) {
        initiator -> fromInitiator
        recipient -> fromRecipient
        else -> throw IllegalArgumentException("Unknown sender")
    }

    fun encrypt(messageId: String, senderId: String, text: String): String {
        require(messageId.isNotBlank() && senderId == owner)
        val bytes = key(senderId).encrypt(text.toByteArray(), frame(PROTOCOL, senderId, messageId))
        return Base64.encode(bytes)
    }

    fun decrypt(messageId: String, senderId: String, ciphertext: String): String {
        require(messageId.isNotBlank())
        val bytes = key(senderId).decrypt(decode(ciphertext), frame(PROTOCOL, senderId, messageId))
        return bytes.toString(Charsets.UTF_8)
    }
}
