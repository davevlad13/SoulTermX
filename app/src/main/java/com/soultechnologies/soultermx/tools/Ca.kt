package com.soultechnologies.soultermx.tools

import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x509.BasicConstraints
import org.bouncycastle.asn1.x509.Extension
import org.bouncycastle.asn1.x509.GeneralName
import org.bouncycastle.asn1.x509.GeneralNames
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.ByteArrayInputStream
import java.math.BigInteger
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Base64
import java.util.Date

/**
 * Item 100, the certificate half: one CA generated on the phone, and a leaf per host signed by it.
 *
 * Nothing here needs the network or a server. The CA key never leaves the app's own storage; the
 * certificate the user installs is the public half only. On Android 7 and later most apps ignore a
 * user-installed CA, so the card says plainly that apps which do not trust it, or that pin, will
 * stay encrypted.
 */
object Ca {

    data class Material(val keyPair: KeyPair, val cert: X509Certificate)

    private const val ALG = "SHA256withRSA"

    fun rsa(bits: Int = 2048): KeyPair {
        val g = KeyPairGenerator.getInstance("RSA")
        g.initialize(bits)
        return g.generateKeyPair()
    }

    /** A self-signed CA valid for [years]. */
    fun makeCa(commonName: String = "SoulTermX CA", years: Int = 5): Material {
        val kp = rsa()
        val now = System.currentTimeMillis()
        val subject = X500Name("CN=$commonName, O=SoulTermX, C=EG")
        val builder = JcaX509v3CertificateBuilder(
            subject,
            BigInteger.valueOf(now),
            Date(now - 24L * 60 * 60 * 1000),
            Date(now + years * 365L * 24 * 60 * 60 * 1000),
            subject,
            kp.public,
        )
        builder.addExtension(Extension.basicConstraints, true, BasicConstraints(true))
        val signer = JcaContentSignerBuilder(ALG).build(kp.private)
        val cert = JcaX509CertificateConverter().getCertificate(builder.build(signer))
        return Material(kp, cert)
    }

    /** A leaf for [host], signed by [ca]. The host goes in the SAN, which is what clients check. */
    fun makeLeaf(ca: Material, host: String, days: Int = 365): Material {
        val kp = rsa()
        val now = System.currentTimeMillis()
        val subject = X500Name("CN=$host")
        val builder = JcaX509v3CertificateBuilder(
            // The issuer must be the CA's own subject as it is encoded, not re-typed from a string:
            // a re-typed DN can differ in RDN order, and a PKCS12 chain then refuses to load.
            X500Name.getInstance(ca.cert.subjectX500Principal.encoded),
            BigInteger.valueOf(now + host.hashCode()),
            Date(now - 24L * 60 * 60 * 1000),
            Date(now + days * 24L * 60 * 60 * 1000),
            subject,
            kp.public,
        )
        builder.addExtension(Extension.basicConstraints, true, BasicConstraints(false))
        builder.addExtension(
            Extension.subjectAlternativeName,
            false,
            GeneralNames(GeneralName(GeneralName.dNSName, host)),
        )
        val signer = JcaContentSignerBuilder(ALG).build(ca.keyPair.private)
        val cert = JcaX509CertificateConverter().getCertificate(builder.build(signer))
        return Material(kp, cert)
    }

    fun pem(cert: X509Certificate): String =
        "-----BEGIN CERTIFICATE-----\n" +
            Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(cert.encoded) +
            "\n-----END CERTIFICATE-----\n"

    fun parsePem(text: String): X509Certificate? = runCatching {
        val body = text.replace("-----BEGIN CERTIFICATE-----", "").replace("-----END CERTIFICATE-----", "")
        val der = Base64.getMimeDecoder().decode(body)
        CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(der)) as X509Certificate
    }.getOrNull()

    /** True when [leaf] really is signed by [ca] and carries [host] in its subject alternative names. */
    fun leafIsValid(ca: X509Certificate, leaf: X509Certificate, host: String): Boolean = runCatching {
        leaf.verify(ca.publicKey)
        val sans = leaf.subjectAlternativeNames?.mapNotNull { it.getOrNull(1) as? String } ?: emptyList()
        sans.any { it.equals(host, ignoreCase = true) }
    }.getOrDefault(false)
}
