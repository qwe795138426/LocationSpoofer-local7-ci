# Mapless Phase2 review candidate

This is an isolated branch based on the reviewed r2 snapshot. It is not a release, not an Android build result, and not a replacement for Global. No real device, coordinates, accounts or signing material are needed for the included contract tests.

## Implemented boundary

- `core-geo` contains the Phase1 WGS-84 decimal validator and `ManualCoordinateSelection`, which explicitly converts once using the historical GPL project's `CoordinateUtils.wgs84ToGcj02`. Invalid or out-of-range results are not emitted. No map SDK or I/O is involved.
- `mapless-entry` is a separate Android library with a `mapless` product flavor. It contains an actual Compose coordinate form and `ManualCoordinateViewModel`. It emits a selection only after explicit confirmation, reports invalid or busy state, and does not start a session. It has no declared AMap, Baidu, Google Maps, Places or Play Services Location dependency.
- The original `app-ui` location tab now exposes a separate WGS-84 entry alongside the existing custom-coordinate dialog. After explicit confirmation, `ManualCoordinateForMainViewModel` passes the converted GCJ-02 coordinate to `MainViewModel.acceptManualWgs84`, which delegates to the original `confirmMapPoint` path. That path guards selection, clears stale environment data, records undo for an idle session and handles the existing active-session update path. The camera is moved only after acceptance and may be absent; the old custom-coordinate dialog and fixed-start/stop path remain in place. The entry is dismissed when the location tab becomes inactive.
- `mapless-shell` is a separate preview application with a `mapless` flavor, a different application ID, no declared permissions and only the entry library and `core-geo` as project dependencies. It validates and selects coordinates but explicitly has no connection to location service. It is not the main app and does not simulate location. It is present to make the form independently buildable for later review, not as an installable deliverable.

## Explicit blockers

The original `app-ui` still depends on all original proprietary map SDKs. Its `MainViewModelLocation`, `MainViewModelRoute`, search UI, app initialization and map adapters directly refer to them. Consequently the newly mounted coordinate entry works within the original host source, but a complete original-app mapless flavor without those dependencies does **not** exist yet. Making it real requires flavor-specific source sets, a provider-neutral ViewModel boundary, mapless app initialization and manifest, search/route alternatives, service lifecycle and error-state regression tests. The mounted entry is not evidence that a complete mapless app can start/stop.

No Gradle/Android/Compose build, dependency resolution, APK analysis, device or instrumentation test was run for this candidate. The lightweight JVM contract compiles the actual validator, conversion, form ViewModel, Compose bridge and map-selection reducer against fake AndroidX state and a fake original MainViewModel. The test covers both inactive and active-selection delegation, busy states, environment clearing, undo, and preservation of route selection. The fake owner approximates the production `confirmMapPoint` entry; it does not verify real service updates, Compose rendering, the full LocationTab, or Android lifecycle.

Proposed cloud checks only after Root review and authorization (do not upload an APK or binary):

```text
:core-geo:test
:mapless-entry:compileMaplessDebugKotlin
:mapless-shell:compileMaplessDebugKotlin
:mapless-shell:dependencies --configuration maplessDebugRuntimeClasspath
:app-ui:compileGlobalDebugKotlin
```

Review the actual resolved transitive dependency graph and merged manifests before calling the shell SDK-free. Cloud compile, permissions, plugin variant matching, API versions and artifact policy remain unverified. The inherited source-only workflow is restricted to the separate CI branch; no workflow is added to this branch.

## Provenance and licensing

The validator, form, preview shell and bridge were independently authored for this phase, with no copied later closed source and no third-party map tiles or assets. They are provided under the existing GPL-3.0-or-later terms; `LICENSE` preserves the inherited notice and `GPL-3.0.txt` supplies the license text. `CoordinateUtils` is reused unmodified from the historical GPL snapshot, not a later closed implementation. The mapless resources added here are text written for this candidate; the shell uses the Android system theme and no copied icon. Attribution and rights of all inherited files, AndroidX, Kotlin, Android SDK and transitive dependencies, full notices, and corresponding source remain subject to review. No conclusion of lawful distribution of an APK follows from these source-level checks.
