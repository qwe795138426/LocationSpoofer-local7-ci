#!/usr/bin/env bash
# Light isolated JVM contract checks; no Gradle, Android, network, or user data.
set -euo pipefail
root=$(cd "$(dirname "$0")/../.." && pwd)
cache=${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1
java_bin=${JAVA_BIN:-java}
javac_bin=${JAVAC_BIN:-javac}
jar() {
    local files=("$cache/$1/$2"/*/"${1##*/}-$2.jar")
    [[ -f ${files[0]} ]] || { echo "Missing cached dependency: $1:$2" >&2; exit 1; }
    printf '%s' "${files[0]}"
}
k=2.3.21
compiler=$(jar org.jetbrains.kotlin/kotlin-compiler-embeddable "$k")
compiler+=:$(jar org.jetbrains.kotlin/kotlin-script-runtime "$k")
compiler+=:$(jar org.jetbrains.kotlin/kotlin-reflect "$k")
compiler+=:$(jar org.jetbrains/annotations 13.0)
cp=$(jar org.jetbrains.kotlin/kotlin-stdlib "$k")
cp+=:$(jar org.jetbrains.kotlinx/kotlinx-coroutines-core-jvm 1.10.2)
cp+=:$(jar org.jetbrains/annotations 13.0)
cp+=:$(jar org.jetbrains.kotlinx/kotlinx-serialization-core-jvm 1.6.3)
cp+=:$(jar org.json/json 20231013)
out=$(mktemp -d)
trap 'rm -rf -- "$out"' EXIT
pkg=com/vincenthzr/locationspoofer
"$javac_bin" -J-Xmx128m --release 17 -d "$out" \
    "$root/core-geo/src/main/java/$pkg/mapless/Wgs84Entry.java" \
    "$root/tools/mapless-phase2/tests/Wgs84EntryTest.java"
"$java_bin" -Xmx64m -cp "$out" com.vincenthzr.locationspoofer.mapless.Wgs84EntryTest
"$java_bin" -Xmx384m -XX:ActiveProcessorCount=2 -cp "$compiler:$cp" \
    org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -jvm-target 17 \
    -classpath "$out:$cp" -d "$out" \
    "$root/core-geo/src/main/kotlin/$pkg/utils/CoordinateUtils.kt" \
    "$root/core-geo/src/main/kotlin/$pkg/utils/RoutePath.kt" \
    "$root/core-geo/src/main/kotlin/$pkg/mapless/ManualCoordinateSelection.kt" \
    "$root/core-geo/src/main/kotlin/$pkg/mapless/CollectedCoordinateEdit.kt" \
    "$root/core-geo/src/main/kotlin/$pkg/mapless/SearchRequestGate.kt" \
    "$root/core-data/src/main/java/$pkg/data/model/SavedRouteJson.kt" \
    "$root/core-data/src/main/java/$pkg/data/model/SavedRoute.kt" \
    "$root/app-ui/src/main/java/$pkg/data/model/RouteLoad.kt" \
    "$root/app-ui/src/main/java/$pkg/data/model/RouteSave.kt" \
    "$root/app-ui/src/main/java/$pkg/data/model/RouteTiming.kt" \
    "$root/app-ui/src/main/java/$pkg/data/model/RouteEdit.kt" \
    "$root/app-ui/src/main/java/$pkg/data/model/RecordEditSelection.kt" \
    "$root/app-ui/src/main/java/$pkg/viewmodel/ManageDataMetadataSave.kt" \
    "$root/core-geo/src/main/kotlin/$pkg/mapless/CoordinateSearch.kt" \
    "$root/core-data/src/main/java/$pkg/data/model/SavedLocation.kt" \
    "$root/app-ui/src/main/java/$pkg/viewmodel/MainViewModelSavedLocation.kt" \
    "$root/app-ui/src/main/java/$pkg/viewmodel/MainViewModelCollectionRoutePoint.kt" \
    "$root/app-ui/src/main/java/$pkg/viewmodel/MainViewModelCollectedSelection.kt" \
    "$root/app-ui/src/main/java/$pkg/viewmodel/MainViewModelFavoriteCoordinate.kt" \
    "$root/app-ui/src/mapless/java/$pkg/viewmodel/MapProviderLocation.kt" \
    "$root/app-ui/src/mapless/java/$pkg/viewmodel/MapProviderRoad.kt" \
    "$root/app-ui/src/main/java/$pkg/data/model/MapSelection.kt" \
    "$root/mapless-entry/src/main/java/$pkg/maplessui/ManualCoordinateViewModel.kt" \
    "$root/app-ui/src/main/java/$pkg/viewmodel/MainViewModelManualCoordinate.kt" \
    "$root/app-ui/src/main/java/$pkg/ui/components/mapless/ManualCoordinateForMainViewModel.kt" \
    "$root/tools/mapless-phase2/fixtures/"*.kt \
    "$root/tools/mapless-phase2/tests/ManualCoordinateContract.kt" \
    "$root/tools/mapless-phase2/tests/CollectedSelectionContract.kt" \
    "$root/tools/mapless-phase2/tests/EditingLifecycleContract.kt" \
    "$root/tools/mapless-phase2/tests/RouteConfigurationContract.kt"
"$java_bin" -Xmx64m -cp "$out:$cp" com.vincenthzr.locationspoofer.viewmodel.ManualCoordinateContractKt
"$java_bin" -Xmx64m -cp "$out:$cp" com.vincenthzr.locationspoofer.viewmodel.CollectedSelectionContractKt
"$java_bin" -Xmx64m -cp "$out:$cp" com.vincenthzr.locationspoofer.viewmodel.EditingLifecycleContractKt
"$java_bin" -Xmx64m -cp "$out:$cp" com.vincenthzr.locationspoofer.data.model.RouteConfigurationContractKt
python3 "$root/tools/mapless-phase2/check-mapless-boundary.py"
python3 "$root/tools/mapless-phase2/tests/test_ci_guards.py"
python3 "$root/tools/mapless-phase2/tests/test_record_sql.py"
python3 "$root/tools/mapless-phase2/tests/test_synthetic_ci_report.py"
