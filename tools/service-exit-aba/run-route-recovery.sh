#!/usr/bin/env bash
# Offline lightweight Kotlin/JUnit check; requires existing local dependency and Android build caches.
set -euo pipefail
cd "$(dirname "$0")/../.."
source <(awk '/^out=/{exit} /^here=|^cd /{next} {print}' tools/backup-import/run.sh)
out=$(mktemp -d)
trap 'rm -rf -- "$out"' EXIT
cp+=:$(jar androidx.annotation/annotation-jvm 1.9.1):core-data/build/tmp/kotlin-classes/globalDebug:core-geo/build/classes/kotlin/main:app-ui/build/tmp/kotlin-classes/globalDebug:app-ui/build/intermediates/compile_r_class_jar/globalDebug/generateGlobalDebugRFile/R.jar
pkg=com/vincenthzr/locationspoofer
app=app-ui/src/main/java/$pkg
core=core-data/src/main/java/$pkg
nice -n 15 "$java" -Xmx320m -XX:ActiveProcessorCount=1 -cp "$compiler:$cp" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -jvm-target 17 -classpath "$cp" -d "$out/classes" \
  "$core/data/repository/ServiceLifetime.kt" "$app"/data/model/{AppUiState,MapSelection,RoadPlan,RouteStart,ServiceExitState}.kt \
  "app-ui/src/test/java/$pkg/data/model/ServiceExitStateTest.kt" "app-ui/src/test/java/$pkg/data/model/RouteStartTest.kt"
"$java" -Xmx96m -cp "$out/classes:$cp" org.junit.runner.JUnitCore \
  com.vincenthzr.locationspoofer.data.model.ServiceExitStateTest \
  com.vincenthzr.locationspoofer.data.model.RouteStartTest
