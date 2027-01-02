package io.github.theprismsystem.savehalla.core.share

/** What a run does with one game: the [step], over the [saves] seen in the emulators of one family. */
internal class SharePlan(
    val step: ShareStep,
    val saves: Map<String, SeenSave>,
    private val known: SharedSave?,
    /** The player chose the save that [step] copies. */
    val isAnswer: Boolean = false,
) {
    /** The emulator whose save the player chose. */
    val source: String? get() = (step as? ShareStep.Copy)?.from?.takeIf { isAnswer }

    /** The save that all are to have after [copy]. Those the copy is still to reach stay at the version they had. */
    fun sharedAfter(copy: ShareStep.Copy): SharedSave {
        val hash = saves.getValue(copy.from).hash.orEmpty()
        val member = known?.members?.get(copy.from)
        val current = known?.takeIf { hash == it.hash || (member?.hash == hash && member.version == it.version) }
        val next = current ?: SharedSave(hash, (known?.version ?: 0) + 1, known?.members.orEmpty(), playedAt(copy.from))
        val have = saves.filterKeys { it !in copy.to }
        return have.entries.fold(next) { shared, (pkg, save) -> shared.reached(pkg, save) }
    }

    /** What to ask about the saves of [ask], each under the emulator it was played in. */
    fun question(ask: ShareStep.Ask) =
        ShareQuestion(
            ask.choices.associate { pkg ->
                val played = copiesOf(pkg).minWith(compareBy(nullsLast()) { saves.getValue(it).changedAtMs })
                played to ShareChoice(hashes.getValue(played), playedAt(pkg))
            },
        )

    private val hashes = saves.mapNotNull { (pkg, save) -> save.hash?.let { pkg to it } }.toMap()

    /** When the save of [pkg] was played last. The first of its copies has that time, unless that one is open. */
    private fun playedAt(pkg: String): Long? {
        val before = known?.takeIf { it.isHeldBy(pkg, hashes[pkg]) }?.changedAtMs
        return (copiesOf(pkg).map { saves.getValue(it).changedAtMs } + before).filterNotNull().minOrNull()
    }

    /** The emulators with the same save as [pkg]. */
    private fun copiesOf(pkg: String): List<String> {
        val holders = hashes.keys.filter { known.isHeldBy(it, hashes[it]) }
        return if (pkg in holders) holders else hashes.keys.filter { hashes[it] == hashes[pkg] }
    }
}

/**
 * This save once a copy of it is in [pkg], as [save] shows. Its hash can differ from the source's, since sigil
 * writes parts of some saves anew.
 */
internal fun SharedSave.reached(
    pkg: String,
    save: SeenSave,
): SharedSave =
    save.hash?.let { hash ->
        copy(members = members + (pkg to Member(hash, save.files, version, save.place)))
    } ?: this

/** Decides the game at [path] from what each emulator that is [on] has, by package and path. */
internal fun decide(
    path: String,
    seen: Map<String, Map<String, SeenSave>>,
    before: ShareRecords,
    on: Set<String>,
): SharePlan {
    val saves = familyOf(seen.mapNotNull { (pkg, games) -> games[path]?.let { pkg to it } }.toMap())
    val known = before.games[path]
    val answer = before.answers[path]?.takeIf { it.covers(saves, known) }?.pkg
    val unrelated = saves.filter { (pkg, save) -> save.isUnrelatedTo(known?.members?.get(pkg)) }.keys
    val step =
        if (saves.size < 2) {
            ShareStep.Nothing
        } else {
            val related = known?.copy(members = (known.members - unrelated).filterKeys { it in on })
            decideShare(saves.mapValues { it.value.hash }, related, answer).orAsk(saves, unrelated, answer)
        }
    return SharePlan(step, saves, known, answer != null)
}

/** Whether the answer still holds: nothing was played since in an emulator whose save it was to replace. */
private fun ShareAnswer.covers(
    saves: Map<String, SeenSave>,
    known: SharedSave?,
): Boolean =
    saves[pkg]?.hash == hash &&
        saves.all { (other, save) ->
            save.hash == null || save.hash in over + hash || save.hash == known?.members?.get(other)?.hash
        }

/** Another profile's save, one in another folder and one of a new game are no newer state of the [last] one. */
private fun SeenSave.isUnrelatedTo(last: Member?): Boolean =
    last != null && last.hash != hash && (afterGone || last.place.isElsewhere(place))

/** This step, but asks when it would put an [unrelated] save over another one. */
private fun ShareStep.orAsk(
    saves: Map<String, SeenSave>,
    unrelated: Set<String>,
    answer: String?,
): ShareStep {
    val copy = this as? ShareStep.Copy
    val over = copy?.to.orEmpty().filter { saves.getValue(it).hash != null }
    val asks = answer == null && over.isNotEmpty() && copy?.from in unrelated
    return if (copy != null && asks) ShareStep.Ask(listOf(copy.from) + over) else this
}

/** The emulators in [all] that can take one another's saves: the most there are of one family. */
private fun familyOf(all: Map<String, SeenSave>): Map<String, SeenSave> =
    all.entries
        .groupBy { (_, save) -> SaveFamilies.layoutsWith(save.layout, save.platform.orEmpty()) }
        .values
        .sortedByDescending { it.size }
        .take(1)
        .flatten()
        .associate { it.key to it.value }

/**
 * These records before the copies of [plans]. A game seen in one emulator only keeps its question and its answer,
 * as the others can be open. One that isn't kept the same any more loses all that was known of it. An answer that isn't
 * in [before], with which [plans] were made, came in since and stays for the next run.
 */
internal fun ShareRecords.after(
    plans: Map<String, SharePlan>,
    same: SameSaves,
    before: ShareRecords,
): ShareRecords {
    val settled =
        plans.mapNotNull { (path, plan) -> (plan.step as? ShareStep.Copy)?.let { path to plan.sharedAfter(it) } }
    val asked = plans.mapNotNull { (path, plan) -> (plan.step as? ShareStep.Ask)?.let { path to plan.question(it) } }
    val done = (settled + asked).map { it.first }.toSet()
    return ShareRecords(
        games.filterKeys(same::keeps) + settled,
        questions.filterKeys { it !in done && same.keeps(it) } + asked,
        answers.filter { (path, answer) -> same.keeps(path) && (path !in done || answer != before.answers[path]) },
        failures.filterKeys(same::keeps),
        parted.filterKeys(same::keeps),
    )
}

/** The copies to make: from each emulator, the games each other one gets, by path. */
internal fun Map<String, SharePlan>.copiesBySource(): Map<String, Map<String, List<String>>> =
    entries
        .mapNotNull { (path, plan) -> (plan.step as? ShareStep.Copy)?.let { path to it } }
        .flatMap { (path, copy) -> copy.to.map { Triple(copy.from, it, path) } }
        .groupBy { it.first }
        .mapValues { (_, copies) -> copies.groupBy({ it.second }, { it.third }) }
