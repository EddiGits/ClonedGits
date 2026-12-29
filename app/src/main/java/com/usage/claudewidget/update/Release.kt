package com.usage.claudewidget.update

/**
 * A version that can be downloaded. Each one sits on its own branch of the public repository,
 * apk-ai-usage-<version>, as release/AI-Usage-<version>.apk, so the branch names alone say what is
 * newest. [commit] pins the file to what the branch held when it was found.
 */
data class Release(val version: String, val commit: String) {
    val url: String get() = "https://raw.githubusercontent.com/$REPO/$commit/release/AI-Usage-$version.apk"

    fun isNewerThan(other: String): Boolean = compare(version, other) > 0

    override fun toString(): String = "$version $commit"

    companion object {
        internal const val REPO = "EddiGits/ClonedGits"

        /**
         * What git itself asks for the branches of a public repository. GitHub's API would answer
         * only 60 times an hour for everyone behind the same mobile network address.
         */
        const val LIST = "https://github.com/$REPO.git/info/refs?service=git-upload-pack"
        private val BRANCH = Regex("""^[0-9a-f]{4}([0-9a-f]{40}) refs/heads/apk-ai-usage-(\S+)$""", RegexOption.MULTILINE)
        private val VERSION = Regex("""\d+(\.\d+){1,3}""")
        private val COMMIT = Regex("[0-9a-f]{40}")

        /** The newest version in git's list: a line "<length><commit> refs/heads/<branch>" for each. */
        fun newest(list: String): Release? =
            BRANCH.findAll(list).mapNotNull { of(it.groupValues[2], it.groupValues[1]) }
                .maxWithOrNull { a, b -> compare(a.version, b.version) }

        /** Reads back what [toString] wrote. */
        fun fromText(text: String?): Release? = text?.split(' ')?.takeIf { it.size == 2 }?.let { of(it[0], it[1]) }

        private fun of(version: String, commit: String): Release? =
            if (VERSION.matches(version) && COMMIT.matches(commit)) Release(version, commit) else null

        /** 1.10 comes after 1.9. */
        fun compare(a: String, b: String): Int {
            fun parts(v: String) = v.split('.').map { it.toIntOrNull() ?: 0 }
            val x = parts(a)
            val y = parts(b)
            for (i in 0 until maxOf(x.size, y.size)) {
                val c = (x.getOrElse(i) { 0 }).compareTo(y.getOrElse(i) { 0 })
                if (c != 0) return c
            }
            return 0
        }
    }
}
