package app.pwhs.universalinstaller.presentation.install.components

import androidx.annotation.StringRes
import app.pwhs.universalinstaller.R
import java.util.Locale

internal enum class CommunityBadgeTone {
    POSITIVE,
    WARNING,
    NEGATIVE,
    NEUTRAL,
}

internal sealed interface CommunityBadgeLabel {
    data class Resource(@StringRes val resId: Int) : CommunityBadgeLabel
    data class Literal(val text: String) : CommunityBadgeLabel
    data class ScoreFallback(val score: Int) : CommunityBadgeLabel
}

internal data class ResolvedCommunityBadge(
    val label: CommunityBadgeLabel,
    val tone: CommunityBadgeTone,
)

internal object CommunityVerdictBadgeFormatter {

    private val WHITESPACE_REGEX = Regex("\\s+")
    private val SEPARATOR_REGEX = Regex("[_\\-\\s]+")

    fun resolve(verdictBadge: String, trustScore: Int): ResolvedCommunityBadge {
        val raw = verdictBadge.trim()
        if (raw.isEmpty()) {
            return ResolvedCommunityBadge(
                label = CommunityBadgeLabel.ScoreFallback(trustScore),
                tone = toneForScore(trustScore),
            )
        }

        val normalized = raw
            .uppercase(Locale.ROOT)
            .replace('-', '_')
            .replace(WHITESPACE_REGEX, "_")

        return when (normalized) {
            "TRUSTED",
            "HIGHLY_TRUSTED",
            "VERIFIED_SAFE",
            "COMMUNITY_TRUSTED",
            "SAFE",
            -> ResolvedCommunityBadge(
                label = CommunityBadgeLabel.Resource(R.string.trust_badge_trusted),
                tone = CommunityBadgeTone.POSITIVE,
            )

            "OVERWHELMINGLY_POSITIVE",
            "VERY_POSITIVE",
            -> ResolvedCommunityBadge(
                label = CommunityBadgeLabel.Resource(R.string.trust_badge_very_positive),
                tone = CommunityBadgeTone.POSITIVE,
            )

            "MOSTLY_POSITIVE",
            "POSITIVE",
            -> ResolvedCommunityBadge(
                label = CommunityBadgeLabel.Resource(R.string.trust_badge_mostly_positive),
                tone = CommunityBadgeTone.POSITIVE,
            )

            "MIXED",
            "NEUTRAL",
            -> ResolvedCommunityBadge(
                label = CommunityBadgeLabel.Resource(R.string.trust_badge_mixed),
                tone = CommunityBadgeTone.WARNING,
            )

            "CAUTION",
            "NEEDS_CAUTION",
            "SUSPICIOUS",
            "LOW_TRUST",
            -> ResolvedCommunityBadge(
                label = CommunityBadgeLabel.Resource(R.string.trust_badge_caution),
                tone = CommunityBadgeTone.WARNING,
            )

            "MOSTLY_NEGATIVE",
            "NEGATIVE",
            "VERY_NEGATIVE",
            "OVERWHELMINGLY_NEGATIVE",
            -> ResolvedCommunityBadge(
                label = CommunityBadgeLabel.Resource(R.string.trust_badge_mostly_negative),
                tone = CommunityBadgeTone.NEGATIVE,
            )

            "FLAGGED",
            "COMMUNITY_FLAGGED",
            "HIGH_RISK",
            "UNSAFE",
            "MALICIOUS",
            "DANGEROUS",
            "REPORTED",
            -> ResolvedCommunityBadge(
                label = CommunityBadgeLabel.Resource(R.string.trust_badge_flagged),
                tone = CommunityBadgeTone.NEGATIVE,
            )

            "NO_DATA",
            "NO_VOTES",
            "NO_SIGNALS",
            "NO_REPORTS",
            "NO_REVIEWS",
            "NO_RATINGS",
            "NO_RATING",
            "NO_FEEDBACK",
            "NO_CONSENSUS",
            "NO_COMMUNITY_DATA",
            "NOT_ENOUGH_DATA",
            "INSUFFICIENT_DATA",
            "UNRATED",
            "NOT_RATED",
            "UNKNOWN",
            "NEW",
            "NONE",
            -> ResolvedCommunityBadge(
                label = CommunityBadgeLabel.Resource(R.string.trust_badge_no_data),
                tone = CommunityBadgeTone.NEUTRAL,
            )

            else -> ResolvedCommunityBadge(
                label = CommunityBadgeLabel.Literal(humanizeCode(raw)),
                tone = toneForScore(trustScore),
            )
        }
    }

    private fun toneForScore(score: Int): CommunityBadgeTone = when {
        score >= 70 -> CommunityBadgeTone.POSITIVE
        score >= 40 -> CommunityBadgeTone.WARNING
        else -> CommunityBadgeTone.NEGATIVE
    }

    private fun humanizeCode(raw: String): String {
        val hasCodeStyle = raw.contains('_') ||
            raw.contains('-') ||
            (raw.length > 1 && raw == raw.uppercase(Locale.ROOT) && raw.any(Char::isLetter))
        if (!hasCodeStyle) return raw

        return raw
            .split(SEPARATOR_REGEX)
            .filter(String::isNotBlank)
            .joinToString(" ") { word ->
                word.lowercase(Locale.ROOT).replaceFirstChar { ch ->
                    ch.titlecase(Locale.ROOT)
                }
            }
            .ifBlank { raw }
    }
}
