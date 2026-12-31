package io.github.theprismsystem.savehalla.core.store

/** The last thing made, and what it was made from. A store gives the same object until it's written. */
class Remembered<T : Any> {
    private var from: List<Any> = emptyList()
    private var made: T? = null

    /** What [make] gives for the objects in [now], from the last time if they are the same ones. */
    @Synchronized
    fun from(
        now: List<Any>,
        make: () -> T,
    ): T {
        val same = now.size == from.size && now.zip(from).all { (a, b) -> a === b }
        return made?.takeIf { same } ?: make().also {
            made = it
            from = now
        }
    }
}
