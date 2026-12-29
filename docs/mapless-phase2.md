# Mapless Phase2: actual-host candidate

This independent GPL-3.0-or-later candidate is based on the historical GPL source, not later closed source. It is not a release or a tested APK. The public 191-test Global CI head and the separate OkHttp 4.12.1 security candidate are not changed by this work.

## Host and provider boundary

`:app-mapless` is a separate Android application module using the original app's `MainActivity`, `LocationApp`, resources, services, `core-data`, `core-geo`, `app-ui` and Xposed integration. The application ID, direct manifest permissions and original application/activity attributes are retained. It has its own manifest without the map providers' metadata and AMap service. Its Gradle configuration does not read a map API key or keystore. The original `:app` chooses `app-ui`'s `maps` surface; `:app-mapless` chooses `mapless`. The original map adapters and POI implementation are moved byte-for-byte to the maps source set. Provider calls in app initialization, current-location acquisition and road matching are likewise separated, with the original SDK logic retained in the maps source set.

The Xposed module retains strings naming vendor classes: these are used for reflection against apps in the selected scope and do not themselves package those SDKs. Actual contents of an APK, transitive license obligations and the merged manifest remain to be verified.

The mapless view intentionally supplies no fake map controller. Its coordinate search accepts `latitude, longitude` in WGS-84, validates it, converts it once to the existing internal GCJ-02 convention and uses the original guarded selection path. Manual WGS-84 entry, local collected data and saved-location controls remain available. Undo is available after selection. Existing save/restore functions retain Wi-Fi, cell and Bluetooth snapshots. Route coordinate search adds waypoints directly, and the add-point control opens coordinate search. There is no provider-backed place search or map rendering. Existing road matching can be turned off for straight segments; the mapless provider returns no road result and the existing failure dialog offers fallback. The UI explains that the provider is unavailable.

For current location, mapless delegates to the existing permission-aware Android `LocationManager` path and converts WGS-84 using the historical `CoordinateUtils`. An explicit location-button request can select the result only while the tab is active, no newer request or selection supersedes it, coordinates have not changed, and simulation is inactive. During an active simulation the user is prompted to stop first. No device or real location was accessed during development.

## Evidence and limits

Run the light, synthetic JVM and source checks from this directory:

```sh
JAVA_BIN="$HOME/.local/share/pixez-build/jdk/bin/java" \
JAVAC_BIN="$HOME/.local/share/pixez-build/jdk/bin/javac" \
bash tools/mapless-phase2/test.sh
```

The validator's 17 synthetic cases passed. The suite executes the actual coordinate conversion/search, mapless location-provider delegation, road-provider fallback, map-pick reducer, manual-entry bridge, and production save/restore methods; Android state, the ViewModel owner, native location calls, and the saved-location repository are fakes. Tests cover invalid and busy selections, undo, Wi-Fi/cell/Bluetooth snapshot restoration, stale save rejection, and native provider delegation. They do not establish disk persistence, Android lifecycle behavior, actual UI rendering or service updates.

Source tests compare the 24 direct permissions and application/activity attributes of the two hand-authored manifests, check selected source imports, and validate both English and Chinese text resources. These are not tests of the final merged manifest or APK.

Offline Gradle reports in the parent review directory show `:app` selecting `globalMapsDebug` and `:app-mapless` selecting `globalMaplessDebug`. Global and scoped mapless Release runtime dependency reports resolve without `FAILED` and contain none of the declared AMap, Baidu, Google Maps, Places or Play Services Location coordinates. The reports used a temporary init script overriding only `:core-geo`'s toolchain to the locally available JDK 21 while keeping its Java target at 17: the exact configured JDK 17 was unavailable. An unmodified-JDK run did not fully resolve `:core-geo`, despite Gradle printing `BUILD SUCCESSFUL`. These are dependency metadata reports, not binary or license audits.

No Android/Compose compilation, R8, real 191-test run, merged-manifest generation, device/instrumentation test, installation, signing, or new remote CI was performed for this candidate. The new surface dimension changes `:app-ui` variant task names, so the inherited CI workflow is not an acceptance result for these changes. Before integration, a separately authorized cloud workflow should test both `globalMaps` and `globalMapless` app-ui variants and the existing core tests, compile the actual mapless host, resolve and enforce both global/scoped Release dependency graphs without toolchain overrides, inspect merged manifests, and run R8. Capture only the approved text evidence, no APK or SDK uploads.

The mapless host currently uses the same application ID as the original to preserve the possibility of reusing existing data, but that alone does not establish upgrade or data compatibility: Android signing identity, version and migration behavior must be verified separately. Do not install it over an existing app on the basis of this source candidate. Complete third-party notices, inherited resource provenance and distribution-license review before publishing any APK.
