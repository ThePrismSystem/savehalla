package io.github.theprismsystem.savehalla.core.share

/** What a run does with one game: the [step], over the [saves] seen in the emulators of one family. */
internal class SharePlan(
    val step: ShareStep,
    val saves: Map<String, SeenSave>,
    private val known: SharedSave?,
) {
    /** The save that all are to have after [copy]. Those the copy is still to reach stay at the version they had. */
    fun sharedAfter(copy: ShareStep.Copy): SharedSave {
        val hash = saves.getValue(copy.from).hash.orEmpty()
        val member = known?.members?.get(copy.from)
        val current = known?.takeIf { hash == it.hash || (member?.hash == hash && member.version == it.version) }
        val next = current ?: SharedSave(hash, (known?.version ?: 0) + 1, known?.members.orEmpty())
        val have = saves.filterKeys { it !in copy.to }
        return have.entries.fold(next) { shared, (pkg, save) -> shared.with(pkg, save) }
    }
}

/**
 * This save once a copy of it is in [pkg], as [save] shows. Its hash can differ from the source's, since sigil
 * writes parts of some saves anew.
 */
internal fun SharedSave.reached(
    pkg: String,
    save: SeenSave,
): SharedSave = with(pkg, save)

private fun SharedSave.with(
    pkg: String,
    save: SeenSave,
) = if (save.hash == null) this else copy(members = members + (pkg to Member(save.hash, save.files, version)))

/** Decides the game at [path] from what each emulator has, by package and path. */
internal fun decide(
    path: String,
    seen: Map<String, Map<String, SeenSave>>,
    before: ShareRecords,
): SharePlan {
    val saves = familyOf(seen.mapNotNull { (pkg, games) -> games[path]?.let { pkg to it } }.toMap())
    val known = before.games[path]
    val answer = before.answers[path]?.takeIf { saves[it.pkg]?.hash == it.hash }?.pkg
    val step = if (saves.size < 2) ShareStep.Nothing else decideShare(saves.mapValues { it.value.hash }, known, answer)
    return SharePlan(step, saves, known)
}

/** The emulators in [all] that can take one another's saves: the most there are of one family. */
private fun familyOf(all: Map<String, SeenSave>): Map<String, SeenSave> =
    all.entries
        .groupBy { (_, save) -> SaveFamilies.layoutsWith(save.layout, save.platform.orEmpty()) }
        .values
        .maxByOrNull { it.size }
        .orEmpty()
        .associate { it.key to it.value }

/**
 * These records before the copies of [plans]. A game seen in one emulator only keeps its question and its answer,
 * as the others can be open. One that isn't kept the same any more loses all that was known of it.
 */
internal fun ShareRecords.after(
    plans: Map<String, SharePlan>,
    same: SameSaves,
): ShareRecords {
    val settled =
        plans.mapNotNull { (path, plan) -> (plan.step as? ShareStep.Copy)?.let { path to plan.sharedAfter(it) } }
    val asked = plans.mapNotNull { (path, plan) -> (plan.step as? ShareStep.Ask)?.let { path to it.over(plan.saves) } }
    val done = (settled + asked).map { it.first }.toSet()
    return ShareRecords(
        games.filterKeys(same::keeps) + settled,
        questions.filterKeys { it !in done && same.keeps(it) } + asked,
        answers.filterKeys { it !in done && same.keeps(it) },
    )
}

private fun ShareStep.Ask.over(saves: Map<String, SeenSave>) =
    ShareQuestion(
        choices.associateWith { pkg -> saves.getValue(pkg).let { ShareChoice(it.hash.orEmpty(), it.changedAtMs) } },
    )

/** The copies to make: from each emulator, the games each other one gets, by path. */
internal fun Map<String, SharePlan>.copiesBySource(): Map<String, Map<String, List<String>>> =
    entries
        .flatMap { (path, plan) ->
            val copy = plan.step as? ShareStep.Copy
            copy?.to.orEmpty().map { Triple(checkNotNull(copy).from, it, path) }
        }.groupBy { it.first }
        .mapValues { (_, copies) -> copies.groupBy({ it.second }, { it.third }) }
