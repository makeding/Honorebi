package moe.huggy.honorebi.data.honolink

import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.generators.HKDFBytesGenerator
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import org.bouncycastle.crypto.params.HKDFParameters
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters
import org.bouncycastle.crypto.params.X25519PublicKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import org.bouncycastle.math.ec.rfc7748.X25519
import java.io.IOException
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

private fun sha256(data: ByteArray) = MessageDigest.getInstance("SHA-256").digest(data)

// 中継の接続 ID を再利用されても、毎回新しい端末側の一時鍵で確認する。
internal class HonoLinkHandshake(
    connection: String, pairing: Boolean, tv: String, host: String,
    private val identity: Ed25519PrivateKeyParameters,
    private val peer: Ed25519PublicKeyParameters,
    application: String,
) {
    private val mode = if (pairing) "pair" else "resume"
    private val prefix = "HonoLink/e2e/1\n$application-honorebi\nhonorebi\n$application\n$mode\n$connection\n$tv\n$host\n".toByteArray()
    private val ephemeral = X25519PrivateKeyParameters(SecureRandom())
    private val public = ephemeral.generatePublicKey().encoded
    val commitment = sha256(prefix + public)

    init {
        if (!connection.matches(Regex("[A-Za-z0-9_-]{1,128}"))) throw IOException("identity")
    }

    fun finish(response: ByteArray): Pair<ByteArray, HonoLinkCipher> {
        if (response.size != 96) throw IOException("identity")
        val remote = response.copyOfRange(0, 32)
        val signed = prefix + "host".toByteArray() + commitment + remote
        val valid = Ed25519Signer().run {
            init(false, peer)
            update(signed, 0, signed.size)
            verifySignature(response.copyOfRange(32, 96))
        }
        if (!valid) throw IOException("identity")

        val transcript = commitment + remote + public
        val proof = prefix + "tv".toByteArray() + transcript
        val signature = Ed25519Signer().run {
            init(true, identity)
            update(proof, 0, proof.size)
            generateSignature()
        }
        val context = sha256(prefix + transcript)
        val shared = ByteArray(X25519.POINT_SIZE)
        ephemeral.generateSecret(X25519PublicKeyParameters(remote, 0), shared, 0)
        val material = ByteArray(69)
        HKDFBytesGenerator(SHA256Digest()).apply {
            init(HKDFParameters(shared, context, "HonoLink/e2e/1/keys".toByteArray()))
            generateBytes(material, 0, material.size)
        }
        shared.fill(0)
        return (public + signature) to HonoLinkCipher(material, context)
    }
}

// 各方向で次の連番だけを受け入れる。中継から nonce を指定させない。
internal class HonoLinkCipher(material: ByteArray, val context: ByteArray) {
    private val outgoing = SecretKeySpec(material, 0, 32, "AES")
    private val incoming = SecretKeySpec(material, 32, 32, "AES")
    private var writeIndex = 0L
    private var readIndex = 0L
    val verification = material.copyOfRange(64, 69).joinToString("") { "%02X".format(it.toInt() and 255) }

    init { material.fill(0) }

    fun seal(message: ByteArray): ByteArray = crypt(Cipher.ENCRYPT_MODE, outgoing, writeIndex++, message)

    fun open(ciphertext: ByteArray): ByteArray = crypt(Cipher.DECRYPT_MODE, incoming, readIndex++, ciphertext)

    private fun crypt(mode: Int, key: SecretKeySpec, index: Long, input: ByteArray): ByteArray {
        val nonce = ByteBuffer.allocate(12).putInt(0).putLong(index).array()
        return Cipher.getInstance("AES/GCM/NoPadding").run {
            init(mode, key, GCMParameterSpec(128, nonce))
            updateAAD(context)
            doFinal(input)
        }
    }
}
