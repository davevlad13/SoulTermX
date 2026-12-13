package com.soultechnologies.soultermx.tools

/**
 * Item 98: what an APK declares, read from its manifest without running it.
 *
 * The platform will parse an archive for us, so this reads permissions, exported components, the
 * target SDK and the signing certificate. It does not decompile code and does not claim to: the card
 * says that what it reports is the manifest and the signature, nothing about behaviour.
 */
object ApkInspect {

    data class Summary(
        val pkg: String,
        val versionName: String,
        val targetSdk: Int,
        val permissions: List<String>,
        val exported: List<String>,
        val signerSha256: String,
    )

    /** The lines worth showing, most alarming first, so the card can be read top to bottom. */
    fun highlights(s: Summary): List<String> {
        val out = ArrayList<String>()
        val dangerous = listOf(
            "android.permission.SEND_SMS", "android.permission.READ_SMS",
            "android.permission.CAMERA", "android.permission.RECORD_AUDIO",
            "android.permission.ACCESS_FINE_LOCATION", "android.permission.READ_CONTACTS",
            "android.permission.READ_CALL_LOG", "android.permission.WRITE_EXTERNAL_STORAGE",
            "android.permission.REQUEST_INSTALL_PACKAGES", "android.permission.SYSTEM_ALERT_WINDOW",
        )
        s.permissions.filter { it in dangerous }.forEach { out.add("صلاحية حساسة: " + it.substringAfterLast('.')) }
        s.permissions.filter { it.startsWith("android.permission.") && it.contains("BIND_") }
            .forEach { out.add("بيوفّر خدمة للنظام: " + it.substringAfterLast('.')) }
        s.exported.forEach { out.add("مكوّن مفتوح للغير: $it") }
        if (s.targetSdk < 28) out.add("targetSdk ${s.targetSdk} — قديم، وأندرويد بيرفضه في المتاجر")
        if (out.isEmpty()) out.add("مفيش حاجة لافتة في البيان")
        return out
    }

    fun count(s: Summary): String =
        "${s.pkg} ${s.versionName} · ${s.permissions.size} صلاحية · ${s.exported.size} مكوّن مفتوح"
}
