package app.pwhs.universalinstaller.presentation.install.components

import app.pwhs.universalinstaller.R
import org.junit.Assert.assertEquals
import org.junit.Test

class CommunityVerdictBadgeFormatterTest {

    @Test
    fun mostlyPositive_mapsToLocalizedResourceAndPositiveTone() {
        val result = CommunityVerdictBadgeFormatter.resolve("MOSTLY_POSITIVE", trustScore = 50)
        assertEquals(
            ResolvedCommunityBadge(
                label = CommunityBadgeLabel.Resource(R.string.trust_badge_mostly_positive),
                tone = CommunityBadgeTone.POSITIVE,
            ),
            result,
        )
    }

    @Test
    fun noDataVariants_mapToNotYetRatedAndNeutralToneRegardlessOfScore() {
        val variants = listOf("NO_DATA", "NO_VOTES", "NO_SIGNALS", "INSUFFICIENT_DATA", "no_data", "no-votes")
        variants.forEach { badge ->
            val resultZero = CommunityVerdictBadgeFormatter.resolve(badge, trustScore = 0)
            assertEquals(
                "Expected neutral no-data for '$badge' (score=0)",
                ResolvedCommunityBadge(
                    label = CommunityBadgeLabel.Resource(R.string.trust_badge_no_data),
                    tone = CommunityBadgeTone.NEUTRAL,
                ),
                resultZero,
            )

            val resultMid = CommunityVerdictBadgeFormatter.resolve(badge, trustScore = 50)
            assertEquals(
                "Expected neutral no-data for '$badge' (score=50)",
                ResolvedCommunityBadge(
                    label = CommunityBadgeLabel.Resource(R.string.trust_badge_no_data),
                    tone = CommunityBadgeTone.NEUTRAL,
                ),
                resultMid,
            )
        }
    }

    @Test
    fun knownBadges_mapToExpectedResourcesAndTones() {
        assertEquals(
            ResolvedCommunityBadge(
                label = CommunityBadgeLabel.Resource(R.string.trust_badge_trusted),
                tone = CommunityBadgeTone.POSITIVE,
            ),
            CommunityVerdictBadgeFormatter.resolve("TRUSTED", trustScore = 90),
        )
        assertEquals(
            ResolvedCommunityBadge(
                label = CommunityBadgeLabel.Resource(R.string.trust_badge_mixed),
                tone = CommunityBadgeTone.WARNING,
            ),
            CommunityVerdictBadgeFormatter.resolve("MIXED", trustScore = 50),
        )
        assertEquals(
            ResolvedCommunityBadge(
                label = CommunityBadgeLabel.Resource(R.string.trust_badge_caution),
                tone = CommunityBadgeTone.WARNING,
            ),
            CommunityVerdictBadgeFormatter.resolve("CAUTION", trustScore = 35),
        )
        assertEquals(
            ResolvedCommunityBadge(
                label = CommunityBadgeLabel.Resource(R.string.trust_badge_mostly_negative),
                tone = CommunityBadgeTone.NEGATIVE,
            ),
            CommunityVerdictBadgeFormatter.resolve("MOSTLY_NEGATIVE", trustScore = 20),
        )
        assertEquals(
            ResolvedCommunityBadge(
                label = CommunityBadgeLabel.Resource(R.string.trust_badge_flagged),
                tone = CommunityBadgeTone.NEGATIVE,
            ),
            CommunityVerdictBadgeFormatter.resolve("FLAGGED", trustScore = 10),
        )
    }

    @Test
    fun blankBadge_fallsBackToTrustScoreAndScoreTone() {
        assertEquals(
            ResolvedCommunityBadge(
                label = CommunityBadgeLabel.ScoreFallback(82),
                tone = CommunityBadgeTone.POSITIVE,
            ),
            CommunityVerdictBadgeFormatter.resolve("", trustScore = 82),
        )
        assertEquals(
            ResolvedCommunityBadge(
                label = CommunityBadgeLabel.ScoreFallback(55),
                tone = CommunityBadgeTone.WARNING,
            ),
            CommunityVerdictBadgeFormatter.resolve("   ", trustScore = 55),
        )
        assertEquals(
            ResolvedCommunityBadge(
                label = CommunityBadgeLabel.ScoreFallback(25),
                tone = CommunityBadgeTone.NEGATIVE,
            ),
            CommunityVerdictBadgeFormatter.resolve("", trustScore = 25),
        )
    }

    @Test
    fun unknownUppercaseEnum_humanizesToTitleCase() {
        val result = CommunityVerdictBadgeFormatter.resolve("SOME_FUTURE_TAG", trustScore = 75)
        assertEquals(
            ResolvedCommunityBadge(
                label = CommunityBadgeLabel.Literal("Some Future Tag"),
                tone = CommunityBadgeTone.POSITIVE,
            ),
            result,
        )
    }

    @Test
    fun alreadyHumanReadableText_preservesLiteral() {
        val result = CommunityVerdictBadgeFormatter.resolve("Verified Build", trustScore = 80)
        assertEquals(
            ResolvedCommunityBadge(
                label = CommunityBadgeLabel.Literal("Verified Build"),
                tone = CommunityBadgeTone.POSITIVE,
            ),
            result,
        )
    }
}
