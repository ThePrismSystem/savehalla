package io.github.theprismsystem.savehalla

/**
 * Marks code that only runs on a device: Android entry points, the root helper's process and thin
 * adapters over Android or sigil. Kover leaves it out, and instrumented tests cover it.
 */
@Retention(AnnotationRetention.BINARY)
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
annotation class DeviceOnly
