package com.usage.claudewidget.update

/**
 * A version of any other app of the user's. Each sits on its own branch, apk/<package>/<version
 * name>-<version code>, as release/app.apk: in the public repository of this app, or in a private one
 * that only the user's own key opens. A repository's one list of branches covers every app in it, so
 * a new app needs no change here.
 */
data class AppRelease(
    val packageName: String,
    val version: String,
    val code: Long,
    val commit: String,
    val isPrivate: Boolean = false,
) {
    val url: String
        get() = if (isPrivate) "https://api.github.com/repos/$PRIVATE_REPO/contents/release/app.apk?ref=$commit"
        else "https://raw.githubusercontent.com/${Release.REPO}/$commit/release/app.apk"

    override fun toString(): String = "$packageName $version $code $commit" + if (isPrivate) " private" else ""

    companion object {
        /** Holds install files only: no code, and no signing keys. */
        const val PRIVATE_REPO = "EddiGits/app-files"
        const val PRIVATE_LIST = "https://github.com/$PRIVATE_REPO.git/info/refs?service=git-upload-pack"

        private val BRANCH = Regex(
            """^[0-9a-f]{4}([0-9a-f]{40}) refs/heads/apk/([A-Za-z0-9_]+(?:\.[A-Za-z0-9_]+)+)/([A-Za-z0-9._]+)-(\d{1,18})$""",
            RegexOption.MULTILINE,
        )

        /** The newest of each app in git's list, by the version code, as Android itself compares them. */
        fun newest(list: String, isPrivate: Boolean = false): List<AppRelease> = newestOf(
            BRANCH.findAll(list)
                .map { AppRelease(it.groupValues[2], it.groupValues[3], it.groupValues[4].toLong(), it.groupValues[1], isPrivate) }
                .toList()
        )

        fun newestOf(all: List<AppRelease>): List<AppRelease> =
            all.groupBy { it.packageName }.values.map { same -> same.maxBy { it.code } }

        /** One to a line, as [toString] writes them. */
        fun fromText(text: String?): List<AppRelease> = text.orEmpty().lines().mapNotNull { line ->
            val p = line.split(' ')
            val code = p.getOrNull(2)?.toLongOrNull()
            val isPrivate = p.getOrNull(4) == "private"
            if (code != null && p.size == (if (isPrivate) 5 else 4)) AppRelease(p[0], p[1], code, p[3], isPrivate) else null
        }
    }
}

/** An app on this phone that has a newer version waiting. */
data class Offer(
    val packageName: String,
    /** The app's name as this phone shows it. */
    val name: String,
    val version: String,
    val installed: String,
    val url: String,
    /** Its file needs the user's key. */
    val isPrivate: Boolean = false,
    /** What is new in it, a line each; empty where the app doesn't say. */
    val notes: List<String> = emptyList(),
)

/** What the update button says: every app by name where the [width] in dp has the room. */
fun updateText(names: List<String>, width: Float): String {
    val all = "Update " + if (names.size < 2) names.joinToString() else names.dropLast(1).joinToString(", ") + " and " + names.last()
    return if (names.size < 2 || all.length * 7.6f <= width) all else "Update ${names.size} apps"
}
