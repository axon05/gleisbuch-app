package io.github.axon05.gleisbuch.shared

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Grund einer Meldung, so wie Träwelling sie kennt. */
@Serializable
enum class ReportReason {
    @SerialName("inappropriate") INAPPROPRIATE,
    @SerialName("spam") SPAM,
    @SerialName("illegal") ILLEGAL,
    @SerialName("implausible") IMPLAUSIBLE,
    @SerialName("other") OTHER,
}

/** Inhalt von POST /v1/reports bei Träwelling. [subjectType] ist "Status" oder "User". */
@Serializable
data class TrwlReport(val subjectType: String, val subjectId: Long, val reason: ReportReason, val description: String)
