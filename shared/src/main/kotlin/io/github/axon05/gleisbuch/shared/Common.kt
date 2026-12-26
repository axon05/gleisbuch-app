package io.github.axon05.gleisbuch.shared

/** Eine Seite einer längeren Liste. [nextCursor] führt zur nächsten; null heißt: Endstation. */
data class Page<T>(
    val items: List<T>,
    val nextCursor: String?,
)
