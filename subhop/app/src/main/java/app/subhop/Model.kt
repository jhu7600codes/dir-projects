package app.subhop

import kotlinx.serialization.Serializable

/** how sure we are about a creator's tiktok. */
enum class Match {
    /** not looked up yet */
    UNCHECKED,
    /** their youtube channel links to this tiktok */
    LINKED,
    /** a tiktok with their handle or name exists, but they don't link it */
    GUESS,
    /** you typed it in yourself */
    MANUAL,
    /** nothing found */
    NONE,
    /** youtube or tiktok didn't answer, try again later */
    ERROR,
}

@Serializable
data class Creator(
    val id: String,
    val title: String,
    val ytUrl: String,
    val ytHandle: String? = null,
    val ytAvatar: String? = null,
    val tiktok: String? = null,
    val ttName: String? = null,
    val ttAvatar: String? = null,
    val ttFollowers: Long? = null,
    val match: Match = Match.UNCHECKED,
    val followed: Boolean = false,
    /** you don't want them on tiktok */
    val skipped: Boolean = false,
) {
    val hasTiktok get() = tiktok != null && match in setOf(Match.LINKED, Match.GUESS, Match.MANUAL)
    /** still waiting for you to follow */
    val todo get() = hasTiktok && !followed && !skipped
    val sameName get() = ttName != null && Links.norm(ttName) == Links.norm(title)
}

data class TtProfile(val handle: String, val name: String?, val avatar: String?, val followers: Long?)
