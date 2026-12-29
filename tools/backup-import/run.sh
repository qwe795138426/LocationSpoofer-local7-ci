#!/usr/bin/env bash
# 只使用本机 JDK 和已有缓存；不启动 Gradle 或 Android。
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
cd "$here/../.."
fail() { printf 'backup-import: %s\n' "$*" >&2; exit 1; }

gradle_home=${GRADLE_USER_HOME:-$HOME/.gradle}
cache=$gradle_home/caches/modules-2/files-2.1
if [[ -n ${JAVA_HOME:-} ]]; then
    java=$JAVA_HOME/bin/java
elif command -v java >/dev/null; then
    java=$(command -v java)
else
    # 没有系统 JDK 时只接受唯一的本地 JDK，避免按版本或目录顺序误选。
    shopt -s nullglob
    candidates=("$gradle_home"/jdks/*/bin/java "${XDG_DATA_HOME:-$HOME/.local/share}"/*/jdk/bin/java)
    shopt -u nullglob
    [[ ${#candidates[@]} == 1 ]] || fail '请用 JAVA_HOME 指定 JDK 17+（含 javap）'
    java=${candidates[0]}
fi
javap=${java%/*}/javap
[[ -x $java && -x $javap ]] || fail '需要完整 JDK 17+（java 和 javap），请检查 JAVA_HOME'

jar() {
    local files=("$cache/$1/$2"/*/"${1##*/}-$2.jar")
    [[ -f ${files[0]} ]] || fail "本机缓存缺少 $1:$2；检查 GRADLE_USER_HOME（不会下载）"
    printf '%s' "${files[0]}"
}
k=2.3.21
compiler=$(jar org.jetbrains.kotlin/kotlin-compiler-embeddable "$k")
compiler+=:$(jar org.jetbrains.kotlin/kotlin-script-runtime "$k")
compiler+=:$(jar org.jetbrains.kotlin/kotlin-reflect "$k")
compiler+=:$(jar org.jetbrains/annotations 13.0)
plugin=$(jar org.jetbrains.kotlin/kotlin-serialization-compiler-plugin-embeddable "$k")
cp=$(jar org.jetbrains.kotlin/kotlin-stdlib "$k")
cp+=:$(jar org.jetbrains.kotlinx/kotlinx-coroutines-core-jvm 1.10.2)
cp+=:$(jar org.jetbrains.kotlinx/kotlinx-serialization-json-jvm 1.11.0)
cp+=:$(jar org.jetbrains.kotlinx/kotlinx-serialization-core-jvm 1.11.0)
cp+=:$(jar androidx.room/room-common-jvm 2.8.4)
cp+=:$(jar org.json/json 20231013)
cp+=:$(jar org.xerial/sqlite-jdbc 3.41.2.2)
cp+=:$(jar junit/junit 4.13.2)
cp+=:$(jar org.hamcrest/hamcrest-core 1.3)

out=$(mktemp -d)
trap 'rm -rf -- "$out"' EXIT
pkg=com/vincenthzr/locationspoofer
main=core-data/src/main/java/$pkg
tests=core-data/src/test/java/$pkg/data/db
src=app-ui/src/main/java/$pkg/viewmodel/MainViewModelDataIO.kt
# 仅提取三个顶层导入函数，函数体原样编译。签名漂移时不能静默跳过。
awk '
    BEGIN {
        print "package caller"
        print "import com.vincenthzr.locationspoofer.data.db.readBackupPackage"
        print "import com.vincenthzr.locationspoofer.data.db.ImportResult"
        print "import com.vincenthzr.locationspoofer.data.model.ImportExportSelection"
        print "import kotlinx.coroutines.*"
        print "import kotlinx.coroutines.flow.update"
    }
    /^internal fun MainViewModel\.(importEnvironmentData|parseImportPackage|applyImportPackage)\(/ { copying=1; count++ }
    copying { print }
    /^}/ { copying=0 }
    END { if (count != 3 || copying) exit 1 }
' "$src" > "$out/ImportMethods.kt" || fail '请检查 MainViewModelDataIO.kt 的三个导入函数边界'

"$java" -Xmx384m -XX:ActiveProcessorCount=2 -cp "$compiler:$cp" \
    org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -jvm-target 17 \
    -Xplugin="$plugin" -classpath "$cp" -d "$out/classes" \
    "$main"/data/model/{SavedLocation,ImportExportSelection,SavedRoute,RoutePoint}.kt \
    "$main"/data/db/{Entities,BackupReader,EnvironmentDao}.kt \
    "$main"/data/repository/SettingsRepository.kt "$main"/utils/SettingsManager.kt \
    "$tests"/{BackupReaderTest,LocationSpooferDataPackageTest}.kt \
    "$here"/fixtures/*.kt "$here"/tests/*.kt "$out/ImportMethods.kt"

# JDBC 替身手动包事务，必须另查生产方法上的 Room 注解，防止假绿。
db=com.vincenthzr.locationspoofer.data.db
"$javap" -classpath "$out/classes:$cp" -v "$db.EnvironmentDao" | awk '
    /^  (public|private|protected) / { target = / importBackupRecords\(/ }
    target && /^ +androidx\.room\.Transaction$/ { found=1 }
    END { exit !found }
' || fail 'EnvironmentDao.importBackupRecords 缺少 @Transaction，或 javap 输出格式变化'

"$java" -Xmx128m -Djava.io.tmpdir="$out" -cp "$out/classes:$cp" org.junit.runner.JUnitCore \
    "$db.BackupReaderTest" "$db.LocationSpooferDataPackageTest" caller.CallerTest caller.BoundaryTest
