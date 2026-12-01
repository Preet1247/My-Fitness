package org.openband.companion.core.security

import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.macs.HMac
import org.bouncycastle.crypto.params.KeyParameter

/** HMAC-SHA256 (RFC 2104) on the BouncyCastle lightweight API. */
object Hmac {
    const val SIZE = 32

    /** HMAC over the concatenation of [parts]. */
    fun sha256(key: ByteArray, vararg parts: ByteArray): ByteArray {
        val mac = HMac(SHA256Digest())
        mac.init(KeyParameter(key))
        for (p in parts) mac.update(p, 0, p.size)
        return ByteArray(mac.macSize).also { mac.doFinal(it, 0) }
    }
}
