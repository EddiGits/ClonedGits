package com.usage.claudewidget.update

import okhttp3.Credentials

/** How GitHub wants the user's read-only key. It goes to github.com and api.github.com, nowhere else. */
internal object GitHubKey {
    /** For the list of branches, which git itself serves. */
    fun forGit(key: String): String = Credentials.basic("x-access-token", key)

    /** For a file itself rather than a description of it. */
    fun forFile(key: String): Map<String, String> =
        mapOf("Authorization" to "Bearer $key", "Accept" to "application/vnd.github.raw+json")

    /** What the user can do about an answer, in words; null when all is well or it's only for now. */
    fun problem(code: Int): String? = when (code) {
        401, 403 -> "GitHub refused the key. It may have expired; make a new one."
        404 -> "This key can't open the repository. Check that it was made for that one."
        else -> null
    }
}
