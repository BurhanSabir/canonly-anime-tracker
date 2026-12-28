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
- Skip Filler and Hide Episode Titles are ON by default.
- Never guess filler lists, episode numbers or watch orders. Use AniList, Jikan or a
  checked source, and say so when unsure.
- The app works without an account. Google is the only sign-in; it is needed for cloud sync
  and AnimeBot.
- Show airing times as "Airs in Japan", in the phone's time zone. Never say "available now".

## Design

"Printed manga page" look: paper background, black ink, thick borders with a hard shadow,
one red accent, plus one accent colour per anime. Mockups: `public/assets/aistudio/`.

- Two fonts: `DisplayFontFamily` (heavy poster letters) only for screen titles, big numbers and
  monograms; `TextFontFamily` for everything else. Each weight is a real font file. Never map one
  file to many weights: bold text then stops being bold.
- The hard shadow is only for the one most important thing on a screen (hero card, main button,
  current step). Other cards use `cardBorder`; long lists use thin `lines` borders.
- Text on an anime's accent colour uses `accent.readableInk()`, never plain white.
- Long anime titles use `posterTitleSize()`, so no word is cut.
- Look at both themes after a UI change: every branch push draws all main screens and saves the
  pictures on the `ui-screens` branch, in a folder named after the branch.
- Use the tokens in `ui/theme/CanonlyTheme.kt` and the parts in
  `ui/components/MangaComponents.kt`. Do not hard-code new colours or fonts.
- Support day and night themes. Touch targets are at least 48dp.
- Tabs: Home, My list, Calendar, AnimeBot, Profile. Search, Detail and Watch Order are normal
  screens, so the back button goes back one step.

## Code map (`app/src/main/java/com/canonly/app/`)

- `data/CanonlyContainer.kt`: manual dependency injection. No Hilt or Koin.
- `data/ContentFilter.kt`: the always-on content block.
- `data/anilist/`: AniList GraphQL for search, detail, airing, relations, suggestions and
  watch order. AniList responses are cached in memory only, never saved to disk.
- `data/jikan/`: episode and filler data. All calls go through `JikanRateLimiter`
  (3 per second, 60 per minute).
- `data/watchlist/`: Room database (version 4), the source of truth for the user's list.
- `data/sync/`: Google sign-in and Firestore sync. Deletes are tombstones (`isDeleted`),
  uploads use `needsSync`, downloads use the `serverUpdatedAt` cursor.
- `data/importing/`: watchlist import, including MAL XML.
- `ai/`: AnimeBot through Firebase AI Logic with function calling, App Check and
  Remote Config. No Gemini API key belongs in the app.
- `notifications/`: WorkManager jobs. Do not add exact-alarm permissions.
- `widget/`: Glance "Up Next" home screen widget.
- `ui/viewmodel/CanonlyViewModels.kt`: most ViewModels in one file (about 3,000 lines).
  `MyListViewModel.kt` is separate; put new ones in their own file too.
- Episode limits: for an airing show use `Anime.nextEpisodeNumber()` and `maxAiredEpisode`. The
  length of a filler guide is not the number of episodes.
- `data/SampleAnimeRepository.kt`: left from step 1, but `AniListRepository` still uses it.
  Do not delete it without checking its uses.

Hand-made data is in `app/src/main/assets/`: `filler_overrides.json` and
`watch_order_guides.json`, both keyed by AniList ID. A hand-made watch order REPLACES the
automatic one, so it must list every season and movie. Sequels that start after the whole guide are added by
the app.

## Build and test

The owner works without a laptop, so builds run on GitHub Actions
(`.github/workflows/android.yml`). Every push builds the debug APK and runs the unit tests.
Push a branch, check the run with `gh run list` and `gh run view --log-failed`, and merge
only when it passes. Each run has two APKs: `canonly-debug-apk`, and `canonly-fast-apk`, which
is optimised like the Play Store build. Use the fast one to judge speed and scrolling.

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
