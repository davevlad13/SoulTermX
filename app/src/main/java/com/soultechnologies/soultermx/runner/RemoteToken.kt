package com.soultechnologies.soultermx.runner

import android.content.Context
import com.soultechnologies.soultermx.BuildConfig
import com.soultechnologies.soultermx.Env

/**
 * The GitHub token the off-phone runner needs.
 *
 * Baked in at build time from a repository secret, the same way the signing key is: the build
 * passes -PRUNNER_TOKEN and build.gradle.kts writes it into BuildConfig, so installing the build is
 * the whole setup and he never pastes anything. A value he sets on the control screen wins over it.
 *
 * The override lives in this app's private preferences. That is the same protection the baked token
 * already has, because the APK contains one; a second copy in private storage is not a weaker link.
 * The token is never written to the log, a card or a tool result.
 */
object RemoteToken {

    private const val KEY = "runner_token"

    /** His override first, then the baked one. Empty means no runner until he sets something. */
    fun current(): String {
        val mine = override()
        return if (mine.isNotEmpty()) mine else baked()
    }

    fun baked(): String = runCatching { BuildConfig.RUNNER_TOKEN }.getOrDefault("").trim()

    /**
     * The token the model download uses: his override first, then the narrow token that can only
     * read this one repository's releases, then the runner token as the last resort so a build with
     * no narrow secret still fetches its own weights instead of failing at the first question.
     */
    fun model(): String {
        val mine = override()
        if (mine.isNotEmpty()) return mine
        val narrow = runCatching { BuildConfig.GH_MODEL_TOKEN }.getOrDefault("").trim()
        return if (narrow.isNotEmpty()) narrow else baked()
    }

    fun override(): String = runCatching {
        Env.app.getSharedPreferences("soultermx", Context.MODE_PRIVATE)
            .getString(KEY, "")?.trim() ?: ""
    }.getOrDefault("")

    fun setOverride(token: String) {
        runCatching {
            Env.app.getSharedPreferences("soultermx", Context.MODE_PRIVATE)
                .edit().putString(KEY, token.trim()).apply()
        }
    }

    fun clearOverride() = setOverride("")
}
