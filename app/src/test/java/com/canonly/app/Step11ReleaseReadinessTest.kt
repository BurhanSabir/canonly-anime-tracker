package com.canonly.app

import com.canonly.app.analytics.AnalyticsEventSink
import com.canonly.app.analytics.CanonlyAnalytics
import com.canonly.app.analytics.CanonlyAnalyticsEvent
import com.canonly.app.data.anilist.AniListMediaData
import com.canonly.app.data.anilist.AniListMediaListCollectionData
import com.canonly.app.data.anilist.AniListPageData
import com.canonly.app.data.anilist.GraphQLResponse
import com.canonly.app.data.jikan.JikanEpisodesResponseDto
import com.canonly.app.ui.screens.AboutConstants
import com.canonly.app.ui.screens.AboutSupportHelpers
import com.canonly.app.ui.screens.OpenSourceCatalog
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Step11ReleaseReadinessTest {

    private val json = Json { ignoreUnknownKeys = true }

    @After
    fun tearDown() {
        CanonlyAnalytics.setSinkForTesting(null)
    }

    @Test
    fun buildConfigMatchesGooglePlayReleaseMetadata() {
        assertEquals("com.canonly.app", BuildConfig.APPLICATION_ID)
        assertEquals(1, BuildConfig.VERSION_CODE)
        assertEquals("1.0.0", BuildConfig.VERSION_NAME)
    }

    @Test
    fun analyticsLogsOnlyTheSevenApprovedEvents() {
        val captured = mutableListOf<Pair<String, Map<String, Any>>>()
        CanonlyAnalytics.setSinkForTesting(object : AnalyticsEventSink {
            override fun logEvent(name: String, params: Map<String, Any>) {
                captured += name to params
            }
        })

        CanonlyAnalytics.logSignIn()
        CanonlyAnalytics.logAddToList(status = "Watching")
        CanonlyAnalytics.logMarkWatched()
        CanonlyAnalytics.logSkipFillerToggled(enabled = true)
        CanonlyAnalytics.logBotMessage()
        CanonlyAnalytics.logImportDone(source = "anilist", importedCount = 42)
        CanonlyAnalytics.logWidgetAdded()

        // Disallowed / unexpected events must be dropped
        CanonlyAnalytics.dispatch("screen_view")
        CanonlyAnalytics.dispatch("search_performed")
        CanonlyAnalytics.dispatch("ad_impression")

        assertEquals(
            listOf(
                CanonlyAnalyticsEvent.SIGN_IN,
                CanonlyAnalyticsEvent.ADD_TO_LIST,
                CanonlyAnalyticsEvent.MARK_WATCHED,
                CanonlyAnalyticsEvent.SKIP_FILLER_TOGGLED,
                CanonlyAnalyticsEvent.BOT_MESSAGE,
                CanonlyAnalyticsEvent.IMPORT_DONE,
                CanonlyAnalyticsEvent.WIDGET_ADDED
            ),
            captured.map { it.first }
        )
        assertEquals(7, CanonlyAnalyticsEvent.ALLOWED_EVENTS.size)
        assertEquals("Watching", captured[1].second["status"])
        assertEquals(true, captured[3].second["enabled"])
        assertEquals("anilist", captured[5].second["source"])
        assertEquals(42, captured[5].second["imported_count"])
    }

    @Test
    fun aboutSupportHelpersIncludeVersionDeviceModelAndOfficialUrls() {
        assertEquals("https://canonly.pages.dev/privacy", AboutConstants.PRIVACY_POLICY_URL)
        assertEquals("https://canonly.pages.dev/delete-account", AboutConstants.ACCOUNT_DELETION_URL)
        assertEquals("https://canonly.pages.dev/terms", AboutConstants.TERMS_URL)
        assertEquals("burhansabir35@gmail.com", AboutConstants.SUPPORT_EMAIL)
        assertFalse(OpenSourceCatalog.libraries.isEmpty())

        val body = AboutSupportHelpers.buildProblemReportBody(
            versionName = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
            manufacturer = "Google",
            model = "Pixel 9",
            androidRelease = "16",
            sdkInt = 36
        )
        assertTrue(body.contains("1.0.0 (1)"))
        assertTrue(body.contains("Google Pixel 9"))
        assertTrue(body.contains("Android 16 (API 36)"))

        val mailto = AboutSupportHelpers.buildProblemReportMailtoUri(
            versionName = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
            manufacturer = "Google",
            model = "Pixel 9",
            androidRelease = "16",
            sdkInt = 36
        )
        assertTrue(mailto.startsWith("mailto:burhansabir35@gmail.com?"))
        assertTrue(mailto.contains("Canonly%20Problem%20Report"))
    }

    @Test
    fun aniListAndJikanDtosDeserializeWithoutReflectionFragility() {
        val aniListPageJson = """
            {
              "data": {
                "Page": {
                  "pageInfo": { "hasNextPage": false },
                  "media": [
                    {
                      "id": 20,
                      "idMal": 20,
                      "type": "ANIME",
                      "isAdult": false,
                      "title": { "english": "Naruto", "romaji": "Naruto" },
                      "coverImage": { "large": "https://example.com/naruto.jpg", "color": "#e47825" },
                      "format": "TV",
                      "episodes": 220,
                      "genres": ["Action", "Adventure"],
                      "averageScore": 79,
                      "tags": [
                        { "name": "Gore", "rank": 70, "isMediaSpoiler": false }
                      ]
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val pageResponse = json.decodeFromString<GraphQLResponse<AniListPageData>>(aniListPageJson)
        val firstMedia = pageResponse.data?.page?.media?.firstOrNull()
        assertNotNull(firstMedia)
        assertEquals(20, firstMedia?.id)
        assertEquals("Naruto", firstMedia?.title?.english)
        assertEquals("Gore", firstMedia?.tags?.firstOrNull()?.name)

        val aniListDetailJson = """
            {
              "data": {
                "Media": {
                  "id": 1535,
                  "idMal": 1535,
                  "title": { "english": "Death Note", "romaji": "DEATH NOTE" },
                  "episodes": 37
                }
              }
            }
        """.trimIndent()
        val detailResponse = json.decodeFromString<GraphQLResponse<AniListMediaData>>(aniListDetailJson)
        assertEquals(1535, detailResponse.data?.media?.id)

        val aniListCollectionJson = """
            {
              "data": {
                "MediaListCollection": {
                  "user": { "mediaListOptions": { "scoreFormat": "POINT_10" } },
                  "lists": [
                    {
                      "status": "CURRENT",
                      "isCustomList": false,
                      "entries": [
                        { "status": "CURRENT", "score": 8.0, "progress": 12 }
                      ]
                    }
                  ]
                }
              }
            }
        """.trimIndent()
        val collectionResponse = json.decodeFromString<GraphQLResponse<AniListMediaListCollectionData>>(aniListCollectionJson)
        assertEquals(1, collectionResponse.data?.mediaListCollection?.lists?.size)

        val jikanJson = """
            {
              "pagination": { "last_visible_page": 3, "has_next_page": true },
              "data": [
                { "mal_id": 1, "title": "Enter: Naruto Uzumaki!", "filler": false, "recap": false },
                { "mal_id": 26, "title": "Special Report", "filler": true, "recap": true }
              ]
            }
        """.trimIndent()
        val jikanResponse = json.decodeFromString<JikanEpisodesResponseDto>(jikanJson)
        assertEquals(true, jikanResponse.pagination?.hasNextPage)
        assertEquals(2, jikanResponse.data.size)
        assertTrue(jikanResponse.data[1].filler)
        assertTrue(jikanResponse.data[1].recap)
    }
}
