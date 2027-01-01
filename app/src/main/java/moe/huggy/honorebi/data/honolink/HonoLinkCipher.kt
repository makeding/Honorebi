package moe.huggy.honorebi.data.honolink

import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.generators.HKDFBytesGenerator
import org.bouncycastle.crypto.params.HKDFParameters
import org.bouncycastle.crypto.params.ParametersWithRandom
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters
import org.bouncycastle.crypto.params.X25519PublicKeyParameters
import org.bouncycastle.math.ec.rfc7748.X25519
import org.bouncycastle.pqc.crypto.mldsa.MLDSAKeyGenerationParameters
import org.bouncycastle.pqc.crypto.mldsa.MLDSAKeyPairGenerator
import org.bouncycastle.pqc.crypto.mldsa.MLDSAParameters
import org.bouncycastle.pqc.crypto.mldsa.MLDSAPrivateKeyParameters
import org.bouncycastle.pqc.crypto.mldsa.MLDSAPublicKeyParameters
import org.bouncycastle.pqc.crypto.mldsa.MLDSASigner
import org.bouncycastle.pqc.crypto.mlkem.MLKEMExtractor
import org.bouncycastle.pqc.crypto.mlkem.MLKEMKeyGenerationParameters
import org.bouncycastle.pqc.crypto.mlkem.MLKEMKeyPairGenerator
import org.bouncycastle.pqc.crypto.mlkem.MLKEMParameters
import org.bouncycastle.pqc.crypto.mlkem.MLKEMPrivateKeyParameters
import org.bouncycastle.pqc.crypto.mlkem.MLKEMPublicKeyParameters
import java.io.IOException
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

internal const val HONOLINK_KEY_ALG = "ml-dsa-65"
internal const val HONOLINK_E2E_SUITE = "ml-dsa-65+x25519-ml-kem-768"
internal const val ML_DSA_65_PUBLIC_KEY_SIZE = 1952
private const val ML_KEM_768_CIPHERTEXT_SIZE = 1088

private fun sha256(data: ByteArray) = MessageDigest.getInstance("SHA-256").digest(data)

private fun withU16(data: ByteArray): ByteArray =
    byteArrayOf(((data.size ushr 8) and 0xff).toByte(), (data.size and 0xff).toByte()) + data

private fun splitU16(data: ByteArray): Pair<ByteArray, ByteArray> {
    if (data.size < 2) throw IOException("identity")
    val length = ((data[0].toInt() and 0xff) shl 8) or (data[1].toInt() and 0xff)
    if (data.size < 2 + length) throw IOException("identity")
    return data.copyOfRange(2, 2 + length) to data.copyOfRange(2 + length, data.size)
}

internal fun generateMlDsa65Key(): MLDSAPrivateKeyParameters {
    val generator = MLDSAKeyPairGenerator()
    generator.init(MLDSAKeyGenerationParameters(SecureRandom(), MLDSAParameters.ml_dsa_65))
    return generator.generateKeyPair().private as MLDSAPrivateKeyParameters
}

internal fun loadMlDsa65Key(seedOrEncoded: ByteArray): MLDSAPrivateKeyParameters =
    MLDSAPrivateKeyParameters(MLDSAParameters.ml_dsa_65, seedOrEncoded)

internal fun signMlDsa65(key: MLDSAPrivateKeyParameters, data: ByteArray): ByteArray =
    MLDSASigner().run {
        init(true, ParametersWithRandom(key, SecureRandom()))
        update(data, 0, data.size)
        generateSignature()
    }

internal fun verifyMlDsa65(peer: MLDSAPublicKeyParameters, data: ByteArray, signature: ByteArray): Boolean =
    MLDSASigner().run {
        init(false, peer)
        update(data, 0, data.size)
        verifySignature(signature)
    }

// 中継の接続 ID を再利用されても、毎回新しい端末側の一時鍵で確認する。
internal class HonoLinkHandshake(
    connection: String, pairing: Boolean, tv: String, host: String,
    private val identity: MLDSAPrivateKeyParameters,
    private val peer: MLDSAPublicKeyParameters,
    application: String,
) {
    private val mode = if (pairing) "pair" else "resume"
    private val prefix = "HonoLink/e2e/1\n$HONOLINK_E2E_SUITE\n$application-honorebi\nhonorebi\n$application\n$mode\n$connection\n$tv\n$host\n".toByteArray()
    private val ephemeral = X25519PrivateKeyParameters(SecureRandom())
    private val public = ephemeral.generatePublicKey().encoded
    private val kemPair = MLKEMKeyPairGenerator().run {
        init(MLKEMKeyGenerationParameters(SecureRandom(), MLKEMParameters.ml_kem_768))
        generateKeyPair()
    }
    private val kemPrivate = kemPair.private as MLKEMPrivateKeyParameters
    private val ek = (kemPair.public as MLKEMPublicKeyParameters).encoded
    private val commitment = sha256(prefix + public)
    val initial: ByteArray

    init {
        if (!connection.matches(Regex("[A-Za-z0-9_-]{1,128}"))) throw IOException("identity")
        val suite = HONOLINK_E2E_SUITE.toByteArray()
        initial = byteArrayOf(suite.size.toByte()) + suite + commitment + withU16(ek)
    }

    fun finish(response: ByteArray): Pair<ByteArray, HonoLinkCipher> {
        val (hostEph, sigHost) = splitU16(response)
        if (hostEph.size != X25519.POINT_SIZE + ML_KEM_768_CIPHERTEXT_SIZE) throw IOException("identity")
        val signed = prefix + "host".toByteArray() + commitment + ek + hostEph
        if (!verifyMlDsa65(peer, signed, sigHost)) throw IOException("identity")

        val remoteX = hostEph.copyOfRange(0, X25519.POINT_SIZE)
        val ct = hostEph.copyOfRange(X25519.POINT_SIZE, hostEph.size)
        val ssKem = MLKEMExtractor(kemPrivate).extractSecret(ct)

        val transcript = commitment + ek + hostEph + public
        val proof = prefix + "tv".toByteArray() + transcript
        val signature = signMlDsa65(identity, proof)
        val context = sha256(prefix + transcript)
        val ssX = ByteArray(X25519.POINT_SIZE)
        ephemeral.generateSecret(X25519PublicKeyParameters(remoteX, 0), ssX, 0)
        val ikm = ssKem + ssX
        val material = ByteArray(69)
        HKDFBytesGenerator(SHA256Digest()).apply {
            init(HKDFParameters(ikm, context, "HonoLink/e2e/1/keys".toByteArray()))
            generateBytes(material, 0, material.size)
        }
        ssKem.fill(0)
        ssX.fill(0)
        ikm.fill(0)
        return (withU16(public) + signature) to HonoLinkCipher(material, context)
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
