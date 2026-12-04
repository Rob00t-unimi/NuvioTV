package com.nuvio.tv.core.tmdb

import com.nuvio.tv.core.util.RegionalReleaseType
import com.nuvio.tv.data.remote.api.TmdbMovieReleaseDateCountry
import com.nuvio.tv.data.remote.api.TmdbMovieReleaseDateItem
import com.nuvio.tv.data.remote.api.TmdbTranslation
import com.nuvio.tv.data.remote.api.TmdbTranslationData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TmdbRegionalReleaseCheckerTest {

    @Test
    fun `normalizeCountryCode accepts valid 2-letter ISO codes`() {
        assertEquals("IT", TmdbRegionalReleaseChecker.normalizeCountryCode(" it "))
        assertEquals("", TmdbRegionalReleaseChecker.normalizeCountryCode(""))
        assertEquals("", TmdbRegionalReleaseChecker.normalizeCountryCode("ITA"))
        assertEquals("", TmdbRegionalReleaseChecker.normalizeCountryCode("12"))
    }

    @Test
    fun `evaluateMovieRegionalRelease distinguishes theatrical vs digital release`() {
        val today = LocalDate.of(2026, 6, 1)
        val results = listOf(
            TmdbMovieReleaseDateCountry(
                iso31661 = "IT",
                releaseDates = listOf(
                    TmdbMovieReleaseDateItem(releaseDate = "2026-05-15T00:00:00.000Z", type = 3), // Theatrical
                    TmdbMovieReleaseDateItem(releaseDate = "2026-07-10T00:00:00.000Z", type = 4)  // Digital (future)
                )
            )
        )

        assertFalse(
            TmdbRegionalReleaseChecker.evaluateMovieRegionalRelease(
                results = results,
                countryCode = "IT",
                releaseType = RegionalReleaseType.ALL,
                today = today
            )
        )
        assertTrue(
            TmdbRegionalReleaseChecker.evaluateMovieRegionalRelease(
                results = results,
                countryCode = "IT",
                releaseType = RegionalReleaseType.DIGITAL_OR_PHYSICAL,
                today = today
            )
        )
    }

    @Test
    fun `evaluateMovieRegionalRelease hides movie released in US only when IT selected`() {
        val today = LocalDate.of(2026, 6, 1)
        val usOnly = listOf(
            TmdbMovieReleaseDateCountry(
                iso31661 = "US",
                releaseDates = listOf(
                    TmdbMovieReleaseDateItem(releaseDate = "2026-04-01T00:00:00.000Z", type = 4)
                )
            )
        )

        assertTrue(
            TmdbRegionalReleaseChecker.evaluateMovieRegionalRelease(
                results = usOnly,
                countryCode = "IT",
                releaseType = RegionalReleaseType.ALL,
                today = today
            )
        )
        assertFalse(
            TmdbRegionalReleaseChecker.evaluateMovieRegionalRelease(
                results = emptyList(),
                countryCode = "IT",
                releaseType = RegionalReleaseType.ALL,
                today = today
            )
        )
    }

    @Test
    fun `evaluateTvRegionalLocalization checks IT providers or IT translation`() {
        val usTranslation = TmdbTranslation(
            iso31661 = "US",
            iso6391 = "en",
            data = TmdbTranslationData(name = "English Show")
        )
        val itTranslation = TmdbTranslation(
            iso31661 = "IT",
            iso6391 = "it",
            data = TmdbTranslationData(name = "Serie Italiana")
        )

        assertTrue(
            TmdbRegionalReleaseChecker.evaluateTvRegionalLocalization(
                providerCountries = setOf("US"),
                translations = listOf(usTranslation),
                countryCode = "IT",
                hadSuccessfulResponse = true
            )
        )
        assertFalse(
            TmdbRegionalReleaseChecker.evaluateTvRegionalLocalization(
                providerCountries = setOf("IT"),
                translations = listOf(usTranslation),
                countryCode = "IT",
                hadSuccessfulResponse = true
            )
        )
        assertFalse(
            TmdbRegionalReleaseChecker.evaluateTvRegionalLocalization(
                providerCountries = emptySet(),
                translations = listOf(usTranslation, itTranslation),
                countryCode = "IT",
                hadSuccessfulResponse = true
            )
        )
        assertFalse(
            TmdbRegionalReleaseChecker.evaluateTvRegionalLocalization(
                providerCountries = emptySet(),
                translations = emptyList(),
                countryCode = "IT",
                hadSuccessfulResponse = false
            )
        )
    }
}
