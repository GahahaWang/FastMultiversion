package cc.gahaha.fastmultiversion.intellij.wizard

/** The language of a new mod's build scripts, with the file extension of its scripts. */
enum class GradleDsl(val displayName: String, val extension: String) {
    GROOVY("Groovy", ".gradle"),
    KOTLIN("Kotlin", ".gradle.kts"),
}
