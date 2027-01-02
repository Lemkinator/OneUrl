# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## About

OneURL is an Android URL-shortener app with Samsung OneUI design. It integrates multiple third-party URL shortening services via their
public APIs, checks URLs against URLhaus before shortening, and generates QR codes.

## Build & Run

Requires GitHub credentials to access private Maven packages (`oneui-design`, `common-utils`). The access token needs the
`read:packages` scope. Create it at https://github.com/settings/tokens/new. Provide via any of:

- Global Gradle properties: `ghUsername` / `ghAccessToken`
- Environment variables: `GH_USERNAME` / `GH_ACCESS_TOKEN`

Secret keys (API keys for Kurzelinks, URLhaus) go in `secrets.properties` (see `secrets.defaults.properties` for keys).

```bash
# Debug build
./gradlew assembleDebug

# Release build (requires signing config in gradle.properties)
./gradlew assembleRelease

# Install on every connected device, or on ANDROID_SERIAL
./gradlew installDebug

# Run lint
./gradlew lint

# Run tests
./gradlew test
```

Debug APK has `applicationId = "de.lemke.oneurl.debug"` so it can coexist with release.

### Shared Build Configuration

The shared build configuration is the common-utils build plugin (`io.github.lemkinator.android-root`, `android-app`
and `android-benchmarks`), at the `common-utils` version of the catalog. The module scripts hold what differs per app:
identity, locales, test runner, the `APP_NAME` constant, the secrets and schema setup and
dependencies. They can override plugin values. The GMD device (`pixel9Api35`: Pixel 9 / API 35 / aosp / x86_64) comes from
the plugin and is shared by `:app` instrumented tests and `:benchmarks` baseline profile generation.

### Baseline Profile & Benchmarks

The baseline profile is generated automatically as part of every `assembleRelease` — no manual step
and nothing committed to git (the `android-app` plugin turns on automatic generation for the `release` variant).
PR CI passes `-Pandroidx.baselineprofile.skipgeneration` so a PR's `assembleRelease` never boots the
GMD; the release workflow and a weekly smoke test (`baseline-profile.yml`) don't, so they always
generate fresh. `./gradlew :app:generateBaselineProfile` still works standalone as a local diagnostic
(same GMD device) — run it in the background,
not a foreground shell with a short timeout; it takes ~9-10 minutes:

```bash
./gradlew :app:generateBaselineProfile -Pandroid.testoptions.manageddevices.emulator.gpu=swangle
```

Run macrobenchmarks manually on a **connected physical device**, never the GMD (the library flags an
emulator as an `EMULATOR` error condition) — never in CI, only after touching the startup path or a
benchmarked journey. Set `ANDROID_SERIAL` to a test phone: the run uses the application ID of the installed release app.

```bash
./gradlew :benchmarks:connectedBenchmarkReleaseAndroidTest
```

Read the delta between `startupBaselineProfile` and `startupNoCompilation` (same device, so noise
cancels) — that delta is what the profile is worth. Don't chase absolute ms, don't gate on them,
don't store history.

## Release Notes

`release-notes/<versionName>/whatsnew-<language>` (`en-US`, `de-DE`; UTF-8, up to 500 characters) is the Play "What's new"
text of that version. A missing or blank `en-US` or `de-DE` file gets the default "Automated Upload" text.

## Architecture

Clean Architecture with three layers:

**`data/`** — `URLRepository` is an interface; `DefaultURLRepository` implements it over Room. `UserSettings` wraps SharedPreferences,
bound as `SettingsRepository`. All DB entities live in `data/database/`; `DomainMapper.kt` converts between `URLDb` ↔ `URL` domain model.
Framework and network work sits behind interfaces with a `Default*` implementation: `QRCodeRenderer` (OneUI `QrEncoder`),
`VolleyQueue` (the app's one Volley `RequestQueue`), and the three network clients built on it: `UrlhausClient`,
`PageTitleFetcher` and `ShortURLClient` (create a short URL, read its statistics). `NetworkMonitor` reads validated connectivity. `ApiKeyStore` keeps the user's API key per `KeyService` (`DefaultApiKeyStore` over the `SecretStore` interface, whose `KSafeSecretStore` (own file `data/KSafeSecretStore.kt`) is the only KSafe adapter, in `noBackupFilesDir`, so no key is part of any backup or export; a failing store reads as `StoredKey.Unavailable`, which fails the link with `KeyRejected` and sends no request). `KeyCheckClient` asks a service about a key without creating anything; `CheckAndSaveKeyUseCase` stores a key only after the service accepted it. `DefaultShortURLClient` hands a key only to the `KeyedProvider`s of its service; without a key nothing is sent (`KeyMissing`). `DefaultShortURLClient` and the key check send every request once, with 15 s to connect and 15 s per read (`SingleAttemptQueue`), because a repeated create request can make a second link and a repeated statistics request counts against the limits of the service. Click counts come from the provider API only; never derive them from local link data.

**Statistics** — `StatisticsRepository` holds the statistics of each link for every screen that shows them. Stored numbers show at once; an automatic
request goes out only when they are older than 15 minutes, a forced one at once, and two screens share a running one. Without validated
internet it sends nothing. After a 429 it asks that service again only after its `Retry-After`, kept between one
minute and one day, else after a minute. Answers are parsed on Volley's network thread, because zws.im lists every visit a link ever had.
`StatisticsStore`
(`FileStatisticsStore`) keeps one JSON file per link in `cacheDir/statistics`: never in Room, the export or a backup, and an unreadable file
counts as no numbers. A provider whose service tells an app its visits implements `StatisticsProvider`; `hasDailyClicks` opens
`StatisticsActivity` for it, the other providers with `getAnalyticsURL` open their web page. One request per link and refresh: the ranges of
the page come from the daily clicks of that one answer. `getAnalyticsURL` of a provider with a statistics page fills the link at the end of
that page. `URLActivity` takes the visits from a second, activity-scoped `StatisticsViewModel`, which reads the short URL from the same
intent extra.

**`domain/`** — Use cases (`*UseCase.kt`), each doing one thing, injected by Hilt. `GenerateURLUseCase` is the core flow: checks internet →
checks URL against URLhaus → delegates to the selected provider's `getCreateRequest()`. It reads connectivity through `NetworkMonitor`, checks
through `CheckURLSafetyUseCase` over `UrlhausClient`, and creates through `ShortURLClient`. `ShortenURLUseCase` is the add flow around it: it looks for a stored entry, runs `GenerateURLUseCase` and saves the result. It fetches the page title in the `onURLSafe` step of `GenerateURLUseCase`, so the link's own site gets no request before the URLhaus check passes. Every HTTP call goes through `VolleyQueue`. `UrlText.kt` holds the URL text helpers. `ProcessLongURLUseCase` cleans a long URL offline, one `UserSettings` switch per feature; its `ProcessedURL` holds the kept and removed parts in order, and the URL to send is the joined kept parts; the redirect hosts and parameter names it acts on are data in `domain/model/LongURLRules.kt`.

**`ui/`** — Activities, adapters, and ViewModels. Activities interact with use cases through ViewModels (MainViewModel, AddURLViewModel,
URLViewModel, GenerateQRCodeViewModel, ShortURLQRCodeViewModel, StatisticsViewModel, ProviderViewModel, KeyViewModel), observing their state via coroutines and StateFlow rather
than calling use cases directly. `AddURLViewModel` shows what `ProcessLongURLUseCase` changes about the typed text as `cleaned`; its four switches write `UserSettings`, and the Add-URL screen is the only place that offers them.

**Add-URL errors** — `GenerateURLError` splits into `InputError`, which `AddURLViewModel` puts under its field as `linkError` or `aliasError`
(`AddURLInputErrors.kt`), and `ServiceError`, which reaches the dialog of `AddURLErrorDialogs.kt` with the name of the provider. A success
and a newly shared link clear the stored entries; a failure keeps them.

**Messages over the list** — the singleton `ListMessages` holds what just happened (`ListMessage`: link created, links deleted) until the
snackbar of `ListMessageBar` in `MainActivity` is gone, so a page that closes itself can report there. `URLRepository.deleteURLs` returns
the rows as stored (`DeletedURLs`), and `RestoreURLsUseCase` puts them back for the undo. The singleton `SharedLink` keeps a link shared with
the first start until the onboarding has ended.

**Texts** — visible texts say "link" and "short link" ("Kurzlink"), never "URL"; only the name OneURL keeps it. German texts avoid "du" and
never use "Sie". The terms stay as they are.

**QR code export** — `GenerateQRCodeViewModel` and `ShortURLQRCodeViewModel` each compose a common-utils
`BitmapExportStateHolder`, which runs save, copy, share and the document-picker write through the common-utils `BitmapExporter` and
exposes them as `export: StateFlow<BitmapExport>`. `Context.launchBitmapExport` is the one screen-side reaction to a result.
`GetQRCodeUseCase` serves the full-size QR code of a short URL from `QRCodeCache` and generates it on a miss. `URLActivity` takes its QR code and export from a second, activity-scoped `ShortURLQRCodeViewModel`, which reads the short URL under `ShortURLQRCodeViewModel.KEY_SHORT_URL` (the activity's intent extra and the `QRBottomSheet` argument share it). Both hosts call `load()`: the bottom sheet when its view is created, `URLActivity` once `URLViewModel` has found the URL, so a missing URL never renders a QR code.

**Backup** — `data/backup/` holds `UrlBackupSection`, the one `urls` section of a common-utils backup, over `UrlBackupEntry` (a serializable DTO,
never `URLDb`). Merge keys by short URL and keeps the phone's entry, favorite when either side is; the `added` stamp travels as ISO-8601 text with
its offset. `RoomBackupTransaction` runs the engine in one Room transaction. OneUrl signs nothing, so its `.oneurl` files stay plain zips. A tapped or shared file (`MainActivity`, `VIEW` and `SEND` filters on `application/octet-stream`) opens the settings with its preview; every file goes to the backup reader. The type keeps a shared file apart from a shared link (`text/plain`). The
Import/Export category comes from `commonutilsR.xml.preferences_backup` in `settingsPreferences`, which `App.onCreate` passes to `setupCommonUtilsSettingsActivity`.

**common-utils** — the app declares `io.github.lemkinator:common-utils-app`, which brings `common-utils-android` and
`common-utils-backup` with it. Code imports `de.lemke.commonutils.R as commonutilsR` alongside the app's own `R`, and
`de.lemke.commonutils.android.R as commonutilsAndroidR` for the texts of `common-utils-android` (R classes are non-transitive).

**`domain/model/`** — Each shortener service with request code is an `object` (or nested objects for grouped services like `Tly`,
`Kurzelinks`) implementing `OpenProvider` (usable at once) or `KeyedProvider` (only with the user's own key of its `KeyService`). Both are a `ShorteningProvider`; only this type creates links. `ProviderGroup.of` maps each of these types to its group on the provider page, and `ProviderTag` lists the flat tags in their order. `ShortURLProviderCompanion` holds the master list; providers
with `enabled = false` are instantiated but filtered out of `enabled`. A retired service is one `RetiredProvider` line in
`retiredProviders`. Its name must stay forever, because saved links and backups store it.

**DI** — `di/` holds the `SingletonComponent` Hilt modules: `PersistenceModule` (Room DB, `URLDao`), `SettingsModule.kt`
(`UserSettings`, bound as `SettingsRepository`), `DispatchersModule` (includes the common-utils `CommonUtilsCoroutinesModule`: `@DefaultDispatcher`, `@IoDispatcher`, `@MainDispatcher`, `@ApplicationScope`),
`ProviderModule` (`@EnabledProviders`), `URLRepositoryModule` (binds `DefaultURLRepository`), `NetworkModule` (provides the singleton guarded `RequestQueue`, which closes each connection after its request, binds `VolleyQueue`,
`NetworkMonitor`, `UrlhausClient`, `PageTitleFetcher`, `ShortURLClient` and `KeyCheckClient`), `QRCodeRendererModule` (binds `DefaultQRCodeRenderer`), `StatisticsModule` (binds `FileStatisticsStore`), `SecretsModule` (provides `KSafe`, binds `ApiKeyStore`),
`ClockModule` (provides the device `Clock` for the moving light on the start page and the statistics; tests that need a fixed hour uninstall it),
`BitmapExporterModule` (provides the common-utils `DefaultBitmapExporter`; screen tests uninstall it to bind an exporter on a pausable
IO dispatcher), `InAppReviewModule` (includes the common-utils `CommonUtilsInAppReviewModule`, which binds `PlayInAppReview` as `InAppReview`)
and `BackupModule` (includes the common-utils `CommonUtilsBackupModule`; binds `UrlBackupSection`, `RoomBackupTransaction`, the `urls` label and the `BackupApp` with the `.oneurl` extension).

**Test doubles** — `testFixtures` holds the `@TestInstallIn` modules that every Hilt test, local or instrumented, loads:
`TestPersistenceModule`, `TestSettingsModule`, `TestDispatchersModule`, `TestInAppReviewModule` (a singleton `FakeInAppReview`), `TestSecretsModule` (a singleton `FakeApiKeyStore`, because the Android Keystore is missing under Robolectric), `TestStatisticsModule` (a singleton `FakeStatisticsStore`) and `TestNetworkModule`. `TestNetworkModule` binds the singleton
fakes `FakeNetworkMonitor`, `FakeUrlhausClient`, `FakePageTitleFetcher`, `FakeShortURLClient` and `FakeKeyCheckClient`, so no Hilt test reaches the network;
a test injects a fake to set its answers. ViewModel and use-case tests run real use cases over fakes such as `FakeURLRepository`,
`FakeQRCodeRenderer` and `FakeVolleyQueue`. `ApiKeyStoreContract` (testFixtures) runs against `DefaultApiKeyStore` over a `FakeSecretStore`, over `KSafeSecretStore` on the JVM (`KSafeSecretStoreTest`, with a `FakeAndroidKeyStoreRule` that registers an in-memory `AndroidKeyStore` JCA provider for one test) and over `KSafeSecretStore` on a device (`DefaultApiKeyStoreInstrumentedTest`, the only test on the real Keystore). `SecretStoreContract` (testFixtures) pins the `SecretStore` level (keys do not see each other's values, null before a put and after a delete) and runs against `FakeSecretStore` and `KSafeSecretStore`, on the JVM (`KSafeSecretStoreContractTest`) and on a device (`KSafeSecretStoreInstrumentedTest`). Both `KSafeSecretStore` tests of the key store extend `KSafeApiKeyStoreContract`. Nothing is excluded from coverage. `StatisticsStoreContract` runs against `FileStatisticsStore` and `FakeStatisticsStore`. `URLRepositoryContract` runs against both `DefaultURLRepository` and `FakeURLRepository`.
MockK stays only for framework values (`Bitmap`, `Uri`, `ClipData`) and `Log` in plain JVM Kotest specs, which cannot build them,
and for the `mockkStatic(DeviceInfo::class)` One UI check.

## Adding a New URL Provider

1. Create `app/src/main/java/de/lemke/oneurl/domain/model/ProviderName.kt` implementing `OpenProvider`, or `KeyedProvider` if it needs the user's own key.
   A new key service is one `KeyService` entry (key page address, check address, reason, steps). Set `features` to what the app really does.
2. Implement `getCreateRequest()` using Volley and send each request through the `queue` parameter — follow the pattern in `Dagd.kt`
   (parse error body strings for specific `GenerateURLError`
   subtypes). A provider maps a 2xx body that is not a JSON object to `ServiceTemporarilyUnavailable(baseURL)`: the `ParseError` of a
   `JsonObjectRequest`, or the `JSONException` from `JSONObject(response)` in a `StringRequest` listener. An error without a status code
   goes through `errorWithoutResponse(name)`.
3. If the service tells an app its visits, implement `StatisticsProvider`.
4. Add to the `provider` list in `ShortURLProviderCompanion` in `ShortURLProvider.kt`.
5. If the provider supports aliases, implement `AliasConfig`. If it limits the length of the long URL, override `maxLongURLLength`.

## Retire a service

1. Delete the provider's file and test, and remove it from the `provider` list in `ShortURLProviderCompanion`.
2. Add its name, address, group, privacy and terms links to `retiredProviders` in `RetiredProvider.kt`.
3. Remove its strings.

## Static Analysis

Three tools run as part of `./gradlew build`:

- **Spotless** — enforces formatting via ktlint (sole ktlint driver; Detekt has no ktlint wrapper). Fix violations with
  `./gradlew spotlessApply`.
- **Detekt** — static analysis; config at `config/detekt/detekt.yml`. `autoCorrect = false` — fixes are manual. Run
  `./gradlew detektMain detektTest`: together they analyze every source set once with type resolution. `detekt { ignoredBuildTypes }`
  drops the variants that only repeat `release`, and the `release` tasks skip the source sets `debug` already analyzes.
  The plugin adds each component's compiled classes to the task's `libraries`, so generated view binding, `BuildConfig` and
  Hilt classes resolve. `check` depends on, and CI runs, `detektMain` and `detektTest`, not the plain `detekt` task, which has
  no type resolution, so rules that need it stay silent.
  The pre-commit hook runs plain `detekt` only, so type-aware rules run in `check`/CI. The hook does not replace
  `./gradlew detektMain detektTest`; run it before you push.
- **Konsist** — architecture rules in `app/src/test/java/de/lemke/oneurl/ArchitectureTest.kt`. Enforces `data/domain/ui` layering
  (`data` may depend on `domain.model`'s shared value types, never on use cases). ViewModel files expose state only, without
  `Channel` or `SharedFlow`. Runs as part of `./gradlew test`.
  `CodingConventionsTest.kt` also enforces the common-utils launch latch through `assertLaunchLatchConventions()` from the
  common-utils testFixtures: it bans raw activity launches and result registration by name, and a `show`/`showNow` call whose
  receiver is not `Snackbar`, `Toast`, `PopupMenu`, `TipPopup` or `AddFab`. Launch through `singleLaunchActivity`,
  `popOverOrStartActivity` or `registerForSingleLaunchResult`; wrap taps in the input helpers (`onSingleLaunchClick`,
  `singleLaunchMenuItem`, `onSingleLaunchItemSelected`, `singleLaunch`); show dialogs with `showOnce(tag)`. On phones the six destinations sit in the three-dot menu, from 600dp in the drawer. The help, about-app, about-me and settings destinations open through `popOverOrStartActivity` (a pop-over when the device runs One UI and the launching activity's smallest width is at least 600dp, a plain start otherwise); `qr_code_dest` and `provider_dest` always start plainly with `singleLaunchActivity`.
  The Konsist rules come from the common-utils testFixtures: `ArchitectureTest.kt` calls `assertArchitecture`, and
  `CodingConventionsTest.kt` also calls `assertClassBodyOrder`, `assertNoCommonUtilsTypeExtensions`,
  `assertStorageCalls` (a new storage call fails until it is listed, after a decision about the backup) and
  `assertHiltTestRuleConventions`. The last requires every `@HiltAndroidTest` to declare exactly one
  `@get:Rule(order = 0) val hiltRule = HiltTestRule(this)` (common-utils testFixtures), ordered before every other rule,
  and no raw `HiltAndroidRule`. `HiltTestRule` runs `HiltAndroidRule`, exposes `inject()`, and closes every resource
  registered with `closeAfterTest`, such as each in-memory `AppDatabase` the test built.

`app/lint.xml` lists the approved Overdraw files, one `<ignore path>` line each.

**Hung unit tests in CI** — the `local-tests` step "Run local tests" has a 12-minute step timeout. Robolectric
downloads the Android framework jars it needs into `~/.m2` on the first run on a machine, and on every CI run because CI has no
`~/.m2` cache. If a download stalls, the step fails at 12 minutes and a rerun retries it. The failure uploads still run; a job-level cancel skips them.

**Dependency analysis** — `./gradlew buildHealth` runs in the `check-formatting` CI job. It fails on unused
dependencies, incorrect configurations and unused annotation processors; other advice warns, except "used transitive
dependencies" (ignored: a version-less declaration of a transitive artifact protects nothing). The `android-root` plugin
configures one bundle, `leakcanary`: it names the primary and the two transitive
internals the report lists, and it silences the "debugRuntimeOnly" advice for the `debugImplementation` leakcanary line. Report: `build/reports/dependency-analysis/build-health-report.txt`.

**Pre-commit hook** — blocks commits with formatting violations. Opt in once per clone:

```bash
git config core.autocrlf input           # Windows: prevents CRLF violations
git config core.hooksPath .githooks
```

The hook runs `spotlessCheck detekt` (plain detekt, no type resolution, for a fast commit) and exits 1 with a
`./gradlew spotlessApply` reminder on failure. With `PRECOMMIT_GRADLE` set to the build-queue wrapper, exit 75 (wait limit ran out) or 76 (queue error)
means the check did not run and the hook exits with that same code: 75 prints a retry message, 76 prints that the queue
reported an error and that the `[build-queue]` line above names the cause. It also fails fast with a targeted
message if `core.autocrlf=true` is detected. The hook does not run `lintDebug` (too slow for every commit) — always run it manually
after touching `libs.versions.toml` or a dependency block.

**After any change** — run the full local CI suite before declaring work done:

```bash
./gradlew spotlessCheck detektMain detektTest buildHealth lintDebug testDebugUnitTest koverVerifyDebug koverHtmlReportDebug verifyRoborazziDebug assembleRelease "-Pandroidx.baselineprofile.skipgeneration" -x :benchmarks:pixel9Api35Setup
```

If instrumented code changes, also run `./gradlew connectedDebugAndroidTest` with `ANDROID_SERIAL` set to a test phone. Without it,
Gradle runs on every connected device. It uninstalls the debug app afterwards, data included. The managed-device tests
(`pixel9Api35DebugAndroidTest`) run in CI only.

If `spotlessCheck` fails, fix with `./gradlew spotlessApply` then re-run. If a screenshot golden mismatch is expected
(intentional UI change), re-record it with `./gradlew recordRoborazziDebug -Proborazzi.record=true`.
