package com.hyperjoker.beam.core

/** The three groups Beam uses for files on the TV. */
enum class FileKind(val key: String) {
    IMAGE("image"),
    VIDEO("video"),
    FILE("file");

    companion object {
        fun fromKey(key: String?): FileKind = entries.firstOrNull { it.key == key } ?: FILE
    }
}
