package ani.dantotsu.settings

import ani.dantotsu.media.MediaType
import ani.dantotsu.settings.saving.PrefName

/** What a person types or pastes to add an extension repository, and where it is kept. */
object RepositoryAddress {
    fun prefFor(mediaType: MediaType): PrefName = when (mediaType) {
        MediaType.ANIME -> PrefName.AnimeExtensionRepos
        MediaType.MANGA -> PrefName.MangaExtensionRepos
        MediaType.NOVEL -> PrefName.NovelExtensionRepos
    }

    /** What is wrong with [input], or null when it can be added. */
    fun problem(input: String, mediaType: MediaType): String? {
        val trimmed = input.trim()
        if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            if (mediaType == MediaType.NOVEL) {
                if (!trimmed.removeSuffix("/").endsWith(".json", ignoreCase = true)) {
                    return "Link must end in .json"
                }
            } else {
                val clean = trimmed.removeSuffix("/")
                if (!clean.endsWith("index.min.json", ignoreCase = true) &&
                    !clean.endsWith("repo.json", ignoreCase = true) &&
                    !clean.endsWith("index.json", ignoreCase = true) &&
                    !clean.endsWith("index.pb", ignoreCase = true)
                ) {
                    return "Link must end in repo.json, index.json, index.min.json or index.pb"
                }
            }
            return null
        }

        val parts = trimmed.split("/")
        if (parts.size !in 2..3) {
            return "Enter a repository link or user/repo"
        }

        val username = parts[0]
        val repo = parts[1]
        val branch = if (parts.size == 3) parts[2] else "repo"

        if (username.isBlank() || repo.isBlank()) {
            return "Username and repository name cannot be empty"
        }
        if (parts.size == 3 && branch.isBlank()) {
            return "Branch name cannot be empty"
        }
        if (parts.any { p -> p.any { it.isWhitespace() } }) {
            return "Repository path cannot contain spaces"
        }

        return null
    }

    /** The address behind what was typed: a link, or owner/repository/branch on GitHub. */
    fun of(input: String): String {
        val trimmed = input.trim()
        if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            val cleaned = trimmed.removeSuffix("/")
            return if (cleaned.contains("github.com", ignoreCase = true) && cleaned.contains("/blob/")) {
                cleaned.replace(Regex("(?i)github\\.com"), "raw.githubusercontent.com")
                    .replaceFirst("/blob/", "/")
            } else {
                cleaned
            }
        }

        val parts = trimmed.split("/")
        val username = parts[0]
        val repo = parts[1]
        val branch = if (parts.size == 3) parts[2] else "repo"

        return "https://raw.githubusercontent.com/$username/$repo/$branch/repo.json"
    }
}
