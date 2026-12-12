package com.soultechnologies.soultermx.tools

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.security.KeyFactory
import java.security.KeyStore
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec

/**
 * The CA the app generates once, kept in its own storage, and the public half handed to the user.
 *
 * Export goes through MediaStore into Downloads, which on Android 10 needs no storage permission.
 * Removal cannot be done for him: a user-installed CA lives in the system trust store, and only
 * the settings screen can take it out, so the card opens that screen and says so.
 */
object CaStore {

    private const val DIR = "ca"
    private const val CERT = "soultermx-ca.pem"
    private const val KEY = "soultermx-ca.key"

    fun certFile(ctx: Context) = File(File(ctx.filesDir, DIR), CERT)
    private fun keyFile(ctx: Context) = File(File(ctx.filesDir, DIR), KEY)

    fun exists(ctx: Context) = certFile(ctx).isFile && keyFile(ctx).isFile

    fun load(ctx: Context): Ca.Material? = runCatching {
        val cert = Ca.parsePem(certFile(ctx).readText()) ?: return null
        val der = keyFile(ctx).readBytes()
        val key = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(der))
        val pair = java.security.KeyPair(cert.publicKey, key)
        Ca.Material(pair, cert)
    }.getOrNull()

    /** Create the CA once; later calls return the one already on disk. */
    fun ensure(ctx: Context, commonName: String = "SoulTermX CA"): Ca.Material? {
        load(ctx)?.let { return it }
        val made = Ca.makeCa(commonName)
        val dir = File(ctx.filesDir, DIR).apply { mkdirs() }
        certFile(ctx).writeText(Ca.pem(made.cert))
        File(dir, KEY).writeBytes(made.keyPair.private.encoded)
        return load(ctx)
    }

    /** True when this exact CA is present in the user trust store, which is what clients read. */
    fun installedInTrustStore(ctx: Context): Boolean = runCatching {
        val ours = load(ctx)?.cert ?: return false
        val ks = KeyStore.getInstance("AndroidCAStore")
        ks.load(null, null)
        ks.aliases().toList().any { alias ->
            (runCatching { ks.getCertificate(alias) as? X509Certificate }.getOrNull())?.encoded?.contentEquals(ours.encoded) == true
        }
    }.getOrDefault(false)

    /** Write the public certificate into Downloads so the settings screen can find it. */
    fun exportToDownloads(ctx: Context): String? = runCatching {
        val pem = Ca.pem(load(ctx)?.cert ?: ensure(ctx)?.cert ?: return null)
        val name = "soultermx-ca.crt"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/x-x509-ca-cert")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
        }
        val resolver = ctx.contentResolver
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
        resolver.openOutputStream(uri)?.use { it.write(pem.toByteArray()) } ?: return null
        "Download/$name"
    }.getOrNull()

    /** Where a user-installed CA is removed, and the sentence that says we cannot do it for him. */
    fun removalNote(): String =
        "الشهادة بتتشال من إعدادات الأمان ← التشفير وبيانات الاعتماد ← شهادات المستخدم ← SoulTermX CA ← مسح. التطبيق مينفعش يمسحها بدالك، لأنها في مخزن النظام."
}
