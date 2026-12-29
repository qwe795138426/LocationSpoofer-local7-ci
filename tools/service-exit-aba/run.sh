#!/usr/bin/env bash
# Compile the production observer with deterministic StateFlow and Android lifecycle stand-ins.
# Offline; requires existing local Kotlin/Android build caches. Does not run Gradle or Android.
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
  "$core/data/repository/ServiceLifetime.kt" "$app"/data/model/{AppUiState,MapSelection,RoadPlan,ServiceExitState}.kt \
  "$app/viewmodel/MainViewModelServiceExit.kt" tools/service-exit-aba/{LifecycleFixture,AbaFixture}.kt
"$java" -Xmx96m -cp "$out/classes:$cp" com.vincenthzr.locationspoofer.viewmodel.AbaFixtureKt
