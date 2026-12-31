# Canonly

Native Android anime tracker (Kotlin, Jetpack Compose, Material 3). It shows anime
information only: no videos, music or trailers. It was generated step by step in Google
AI Studio (steps 1-11) and is now developed with Claude Code. Not yet released.

Main selling points: watch order, new-episode and new-season alerts, filler/canon guide,
suggestions, and AnimeBot (Gemini chat).

## Product rules (do not break these)

- Hentai and ecchi are ALWAYS blocked. There is no setting to turn this off. Every anime
  list, search result, notification, widget and bot answer goes through `ContentFilter`.
- R and R+ titles (violence, strong language) are allowed.
- No people or character images in the app's own design (icon, onboarding, empty states).
  Anime cover images from AniList are fine.
- No manga support for now. No ads: that decision is deferred.
- Skip Filler is ON by default. Hide Episode Titles is OFF: episode names are shown unless the user hides them.
- Never guess filler lists, episode numbers or watch orders. Use AniList, Tenrai or a
  checked source, and say so when unsure.
- The app is for ages 18 and over, because AnimeBot uses Gemini (Burhan kept AnimeBot, 1 Jan 2027).
- The app works without an account. Google is the only sign-in; it is needed for cloud sync
  and AnimeBot.
- Show airing times as "Airs in Japan", in the phone's time zone. Never say "available now".

## Design

Big cover art and a clean page, like a streaming app with Apple's calm. No theme and no metaphor:
earlier manga and themed designs were rejected.

- Soft greys and ONE accent: the coral of the app icon (`primary`). It marks the main action, what is
  selected and switches that are on. On a show, the cover's own colour takes its place. No pure black
  page and no pure white page: Burhan found both hard on the eyes.
- Every page starts with `ScreenHeader`: one row, title 26sp, the skip mark from the icon after it.
  Never give a page its own title size or a second line. Home has `FloatingHomeBar` instead, which
  stays above the covers on a solid ground. Search has its text box in that place.
- Pages with nothing to show use `EmptyState`, in the middle of the free space.
- The signature is the big episode number (`RollingEpisodeNumber`). It rolls when an episode is marked,
  so a filler jump can be seen: 142 rolls past 77 filler episodes to 220. Do not add a second effect
  that competes with it.
- Home is a deck (`HomeDeck.kt`): swipe between the shows being watched, with a row of small covers
  below. Shows with nothing left to watch go last and offer "Move to Completed". With no show to
  continue, `DiscoverDeck.kt` shows covers of good first shows, so Home is never empty. Its list
  (`STARTER_IDS`) is chosen by hand: covers led by male characters, by Burhan's wish for the first screen.
- "Airing soon" on Home has at most ten covers: the user's shows, then the best known ones.
- My list is a wall of covers. Calendar opens with the next show to air; its rows have the name
  first and the time on the right. It loads two weeks, and up to four when the days are scrolled.
- `ArtworkHero` puts the cover edge to edge at the top of Home, the show page and Watch order.
  Text on it is white in both themes.
- `AnimeTint` gives a show's own page a soft night tint. Only the hue comes from the cover, so
  contrast stays the same for every show. In the day the page stays light grey.
- One main button per screen. On a show it takes the show's colour through `withAccent()`, which keeps
  the text readable for every cover (`HomeDeckTest` checks this). Elsewhere it is coral. Other buttons
  use `surface` or `surfaceMuted`. `danger` is only for deleting and errors.
- No outlines or shadows on cards: they are told apart by their fill. Long lists use thin `lines`.
- One font, Inter. `DisplayFontFamily` (extra bold, large sizes) is for screen titles and big
  numbers; `TextFontFamily` for everything else. Each weight is a real font file.
- Story and filler are told apart by shape too: tall blocks and a thin line in `FillerMapBar`.
- Episode rows: name in 14sp, below it `SmallTag`s. "Story" has the show's colour, "Watched" is green (`done`),
  filler and recap stay grey as in the map bar, and "Up next" is the only filled tag.
- An icon next to text is level with the middle of the first line, also with large text.
- Covers in a row have one line for the name and one below it, so all cards have the same height.
- Never name AniList, MyAnimeList or Tenrai on a screen (Burhan's wish; neither AniList nor Tenrai asks for
  a credit, checked 31 Dec 2026). The one exception is the import sheet, where users pick their own account there.
- Plain words, whole sentences: "Then skip 77 filler episodes to reach 220."
- Long anime titles use `posterTitleSize()`, so no word is cut.
- Look at both themes after a UI change: every branch push draws all main screens and saves the
  pictures on the `ui-screens` branch, in a folder named after the branch.
- App icon: a C with a skip mark, coral on near black.
- Use the tokens in `ui/theme/CanonlyTheme.kt` and the parts in `ui/components/ArtworkComponents.kt`
  and `MangaComponents.kt` (old file name, new look). Do not hard-code new colours or fonts.
- Touch targets are at least 48dp.
- Every AI answer in AnimeBot has "Report" below it. Google Play asks for it, and it must work without leaving the app.
- A bell or an alerts switch shows ON only when `rememberAlertPermission().isAllowed` is true as well. `AlertOffer` asks once,
  after the first show is set to Watching.
- Tabs: Home, My list, Calendar, AnimeBot, Profile. Search, Detail and Watch Order are normal
  screens, so the back button goes back one step.

## Code map (`app/src/main/java/com/canonly/app/`)

- `data/CanonlyContainer.kt`: manual dependency injection. No Hilt or Koin. Every part is `by lazy`, so a
  background job starts only what it uses. `init()` is for jobs and the widget, `onAppOpened()` for the app itself.
- `data/ListChangeWatcher.kt`: work that follows changes in the list while the app is open (alerts, suggestions,
  missing covers).
- `data/ListWithEpisodes.kt`: how Home and My list read the list. See "Built to grow".
- `data/ContentFilter.kt`: the always-on content block.
- `data/anilist/`: AniList GraphQL for search, detail, airing, relations, suggestions and
  watch order. AniList responses are cached in memory only, never saved to disk.
- `data/jikan/`: episode names and filler data. The public Jikan service closed on 1 October 2026, so
  the address is now Tenrai (`api.tenrai.org/v1`), which has the same format. All calls go through
  `JikanRateLimiter` (4 per second, 110 per minute). It is a free service run by volunteers: when it
  fails, the show page must still list the episodes and offer "Try again".
- Episode names come from Tenrai. The names on AniList belong to another season in about one show in five,
  so `AniListTextUtils.episodeNames` uses them only when they cover the show exactly and it has no prequel.
- Episode lists on the service have holes and extra rows. Always use `upToTotal()` and
  `withMissingEpisodes()`, or "next episode" jumps over real episodes.
- Search loads 25 results a page (`searchAnimePage`). `SearchViewModel` adds pages while scrolling and drops
  doubles. New long lists from AniList must load in pages too: the limit is about 30 requests a minute.
- Covers: use `coverImage?.bestUrl` (null for AniList's grey "no picture" file) and draw them with
  `MangaCoverArtwork` or `CoverImage`, which try again after a failed download.
- Show `Anime.episodeCountLabel` ("12 eps", "Ongoing", "Not out yet"). No total does not mean ongoing.
- `data/watchlist/WatchlistDetailsRepair.kt`: fills in shows that were saved without a cover.
- `data/watchlist/`: Room database (version 4), the source of truth for the user's list.
- `data/sync/`: Google sign-in and Firestore sync. Deletes are tombstones (`isDeleted`),
  uploads use `needsSync`, downloads use the `serverUpdatedAt` cursor.
- `data/importing/`: watchlist import, including MAL XML.
- `ai/`: AnimeBot through Firebase AI Logic with function calling, App Check and
  Remote Config. No Gemini API key belongs in the app.
- `ai/BotReportSender.kt`: reports go to the Firestore collection `botReports`, with no user ID. Read them in the Firebase console.
- `data/AiredEpisodes.kt`: the last episode that has aired, also offline. The widget must never offer or mark a later one.
- `notifications/`: WorkManager jobs. Do not add exact-alarm permissions.
- `widget/`: Glance "Up Next" home screen widget.
- `ui/viewmodel/`: one file for each screen's ViewModel, made by `CanonlyViewModelFactory`.
  `WatchlistActions.kt` has what a user can do with a show on every screen (mark the next episode, sheet, finish,
  rate). Use it in a new screen, do not write it again.
- Episode limits: for an airing show use `Anime.nextEpisodeNumber()` and `maxAiredEpisode`. The
  length of a filler guide is not the number of episodes.
- `data/SampleAnimeRepository.kt`: left from step 1, but `AniListRepository` still uses it.
  Do not delete it without checking its uses.

### Built to grow

A long list has hundreds of shows but tens of thousands of episodes, and one day many phones ask the same free
services. `BigListTest` opens each screen with 500 shows and 23,000 watched episodes and fails when one tick reads
too much. The "UI screens" run prints its numbers.

- Never load the episodes of all shows. Ask for the shows on screen (`observeListWithEpisodes`,
  `observeWatchedEpisodeNumbers(ids)`, `observeGuides(ids)`) or let the database count (`observeStats`).
- To read the list once, use `getEntries()` or `getEntry(id)`, not `entries.first()`. `entries` is shared by all screens.
- Save many shows in one transaction (`replaceOlderShows`, `addMissingShows`). Each save makes every open screen load again.
- A query with a list of IDs goes through `observeInParts`: old phones take at most 999 values.
- Give every memory cache a limit: `withNewest(..., limit)` or `lastUsedMap(limit)`.
- Build lists on `Dispatchers.Default` (`computeContext`), but not in a ViewModel that feeds a text field.
- Background jobs: catch `Exception` and pass on `CancellationException`, stop after a few tries (`retryAFewTimes`),
  and never let all phones ask at the same second (`ALERT_SPREAD_MS`).
- The backup listens for changes only while the app is on screen. Uploads are a job of their own.
- AniList and Tenrai count requests per internet address, and phones on one mobile network can share an address.
  So ask in groups (50 IDs in one request) and keep answers in memory.

Hand-made data is in `app/src/main/assets/`, all keyed by AniList ID:

- `filler_overrides.json`: a copy of the live filler marks for six well-known shows (last copied 30 Dec 2026).
  It is only a backup for when the live guide has not loaded. Live marks win over it.
- `filler_corrections.json`: marks that win over live data. Add one only when a second source shows that
  the live mark is wrong. Now it has one: episode 1 of Fullmetal Alchemist: Brotherhood is not filler.
- `watch_order_guides.json`: 16 watch orders. A guide REPLACES the automatic order, so it must list every
  season and movie (`matchIds` is for adverts and the like, which stay out of the list), also blocked ones: the app hides those and says how many. `story` must have the same titles
  as `release`. `storyIsBestOrder` opens the page on "Best order", for series where release order is a poor first
  watch (Fate, Dragon Ball, Psycho-Pass). Later sequels and movies are added by the app. Check each ID on
  AniList and each "watch after" note against a source, and leave the note out when sources do not settle it.

## Web pages

`website/` has the privacy policy, account deletion and terms pages. They are live on https://canonly.pages.dev, the
Cloudflare Pages project `canonly` in Burhan's own account. A push does NOT publish them: upload the folder with the
Cloudflare connector or `npx wrangler pages deploy website --project-name=canonly`.

- The app links to these addresses (`AboutConstants`) and Google Play needs them, so never remove or rename a page.
- The privacy policy must match the code. Update it and its date in the same change when the app collects something new,
  sends data to a new service, or deletes less. Services must be named there, also AniList and Tenrai.
- Contact address everywhere: burhansabir35@gmail.com. `canonly.app` belongs to someone else: never use it.

## Google Play

- `play-release.yml` makes the signed bundle (`canonly-google-play`). Start it on the Actions page or push a tag such as
  `v1.0.0`. It counts the version code up and fails when a native library is not ready for 16 KB pages. It needs the secrets
  `GOOGLE_SERVICES_JSON`, `UPLOAD_KEYSTORE_BASE64` and `UPLOAD_KEY_PASSWORD`; without them it makes a test file that Play
  does not accept. The key file is only with Burhan. Never commit it.
- `store-images.yml` draws the screens larger (`PICTURE_SCALE`), and `.github/store/make_store_images.py` makes the icon, banner
  and screenshots in `.github/store/images`. Never use real anime covers in them.

## Build and test

The owner works without a laptop, so builds run on GitHub Actions
(`.github/workflows/android.yml`). Every push builds the debug APK and runs the unit tests.
Push a branch, check the run with `gh run list` and `gh run view --log-failed`, and merge
only when it passes. Each run has two APKs: `canonly-debug-apk`, and `canonly-fast-apk`, which
is optimised like the Play Store build. Use the fast one to judge speed and scrolling.

`phone-test.yml` runs the fast APK on an Android emulator with real AniList and Tenrai data. The script
`.github/ci/phone_test.py` taps through the app (search, add, mark, offline, restart, sideways, large
text) and lists what failed. A failed step can be a mistake in the script, so look at the picture. Its
pictures go to the `phone-screens` branch: they show real covers, so delete that branch after looking.

Repository secrets used by the build:
- `GOOGLE_SERVICES_JSON`: full text of the Firebase `google-services.json`. Without it a
  placeholder is used: the app compiles, but login, sync and AnimeBot do not work.
- `DEBUG_KEYSTORE_BASE64`: base64 of a fixed debug keystore. Without it each build has a new
  signature, so updates need an uninstall and Google sign-in fails.

Local builds only: three things are not in the repo, so a fresh clone needs them first:

1. `app/google-services.json`, from Firebase Console > Project settings > Your apps.
   Without it, `R.string.default_web_client_id` is missing and the code does not compile.
2. `debug.keystore` in the repo root. Create one with:
   `keytool -genkeypair -keystore debug.keystore -storepass android -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US"`
   Add its SHA-1 to the Android app in Firebase, or Google sign-in will fail.
3. The Android SDK (compileSdk 36.1), through Android Studio.

Commands (there is no `gradlew.bat`, so on Windows use Git Bash):

- `./gradlew :app:assembleDebug`
- `./gradlew :app:testDebugUnitTest`
- `./gradlew :app:installDebug` with a phone connected by USB

`firestore.test.js` tests the security rules and needs the Firestore emulator (port 8085).
Release signing uses `KEYSTORE_PATH`, `STORE_PASSWORD` and `KEY_PASSWORD`.

## Working rules

- Do one feature or fix at a time, on its own branch. For bigger work, show a short plan
  first and wait for approval.
- Room schema change: raise the version, write a migration, commit the new schema JSON.
  Never use destructive migration; users would lose their lists.
- If a synced field changes, update `firestore.rules`, `firestore.test.js` and
  `firebase-blueprint.json` together.
- Do not change the `applicationId` or the signing configs in `app/build.gradle.kts`.
- Run the unit tests before saying work is done. Passing tests is not the same as testing
  on a phone, so list what to check by hand.
- Never commit keystores, `.env` or service account keys.
- Use simple, plain English. Be direct and flag risks honestly.
