#!/usr/bin/env python3
"""Run and report the isolated route/persistence suite after Android unit tests."""
from pathlib import Path
import json
import re
import subprocess
import sys
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
ROUTE_CLASS = 'com.vincenthzr.locationspoofer.data.model.RouteSaveTest'
TASKS = ('testGlobalMapsDebugUnitTest', 'testGlobalMaplessDebugUnitTest')
METHODS = {
    'completionWaitsForInsertAndRepeatedSignalsWriteOnce',
    'failedInsertCanRetryWithTheOriginalDraft',
    'blankNameDoesNotWrite',
    'cancellationAfterInsertionBeginsHasUncertainRecoverableState',
    'independentDialogsAllowSameNameWithoutSharingResults',
}
MARKERS = {
    'wgs84': 'PASS 17 synthetic coordinate checks',
    'coordinate_selection': 'PASS: coordinate search, actual save/restore methods with fake repository, guarded selection and undo',
    'collected_selection': 'PASS: actual collected-point lookup, busy/stale guards, supersession and active-session delegation (fixture owner/DAO)',
    'route_persistence': 'PASS: synthetic coordinate edit, search generation/exit, metadata commit ordering and route JSON save/reopen/cancel',
    'route_configuration': 'PASS: synthetic route timing, input validation, save/load confirmation, stale and busy guards',
    'source_boundary': 'PASS: 24 direct permissions preserved; mapless source imports and app manifest boundary checked',
    'manifest_guard': 'PASS: synthetic ABI metadata, three-guard 13-case differential, and manifest negative controls',
    'metadata_sql': 'PASS: actual conditional metadata SQL accepts the matching row and rejects stale/deleted rows',
    'metadata_selection': 'PASS: three synthetic selection fields preserve independent concurrent edits and reject conflicting requested edits',
    'report_guard': 'PASS: synthetic CI report rejects missing, skipped, duplicate and failed cases',
}
EXPECTED_TOTALS = {
    'app-ui:testGlobalMapsDebugUnitTest': 77,
    'app-ui:testGlobalMaplessDebugUnitTest': 77,
    'core-data:testGlobalDebugUnitTest': 79,
    'core-geo:test': 35,
}


def validate_junit(root):
    source = root / 'app-ui/src/test/java/com/vincenthzr/locationspoofer/data/model/RouteSaveTest.kt'
    methods = re.findall(r'@Test\s+fun\s+(\w+)\s*\(', source.read_text())
    if len(methods) != len(METHODS) or set(methods) != METHODS:
        raise ValueError('route-save source tests do not match the required methods')
    for task in TASKS:
        path = root / 'app-ui/build/test-results' / task / ('TEST-' + ROUTE_CLASS + '.xml')
        try:
            suite = ET.parse(path).getroot()
        except (OSError, ET.ParseError) as exc:
            raise ValueError(f'{task}: route-save JUnit result is missing or malformed') from exc
        cases = suite.findall('testcase')
        names = [case.get('name') for case in cases]
        if (suite.tag != 'testsuite' or suite.get('name') != ROUTE_CLASS or
                suite.get('tests') != str(len(METHODS)) or len(names) != len(METHODS) or
                len(set(names)) != len(names) or set(names) != METHODS or
                any(int(suite.get(k, '0')) != 0 for k in ('skipped', 'failures', 'errors')) or
                any(case.get('classname') != ROUTE_CLASS for case in cases) or
                any(case.find(tag) is not None for case in cases for tag in ('skipped', 'failure', 'error'))):
            raise ValueError(f'{task}: route-save JUnit methods missing, skipped, duplicated or failed')
    return {task: len(METHODS) for task in TASKS}


def validate_markers(exit_code, output):
    if exit_code != 0:
        raise ValueError('synthetic suite returned a failure')
    lines = output.splitlines()
    missing = [name for name, marker in MARKERS.items() if lines.count(marker) != 1]
    if missing:
        raise ValueError('synthetic suite markers missing or duplicated: ' + ', '.join(missing))
    return sorted(MARKERS)


def load_summary(path):
    try:
        summary = json.loads(path.read_text())
    except (OSError, ValueError) as exc:
        raise ValueError('missing or invalid Android unit-test summary') from exc
    if not isinstance(summary, dict) or 'syntheticRoutePersistence' in summary:
        raise ValueError('stale or invalid prior unit-test summary')
    for task, total in EXPECTED_TOTALS.items():
        result = summary.get(task, {})
        if not isinstance(result, dict) or result.get('expected') != total or result.get('observed') != total:
            raise ValueError(f'Android unit-test summary incomplete: {task}')
    return summary


def write_summary(path, summary):
    tmp = path.with_name(path.name + '.tmp')
    tmp.write_text(json.dumps(summary, indent=2) + '\n')
    tmp.replace(path)


def main():
    summary_path = ROOT / 'ci-evidence/test-summary.json'
    summary = load_summary(summary_path)
    scope = 'isolated JVM and Python fixtures'
    summary['syntheticRoutePersistence'] = {'result': 'incomplete', 'scope': scope}
    write_summary(summary_path, summary)
    try:
        junit = validate_junit(ROOT)
        result = subprocess.run(['bash', 'tools/mapless-phase2/test.sh'], cwd=ROOT,
                                stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
        sys.stdout.write(result.stdout)
        checks = validate_markers(result.returncode, result.stdout)
    except (OSError, ValueError) as exc:
        summary['syntheticRoutePersistence'] = {'result': 'failed', 'scope': scope, 'reason': str(exc)}
        write_summary(summary_path, summary)
        raise
    summary['syntheticRoutePersistence'] = {
        'result': 'pass', 'checkCount': len(checks), 'checks': checks,
        'routeSaveJunitMethods': junit, 'scope': scope,
    }
    write_summary(summary_path, summary)
    print(f'PASS: {len(checks)} synthetic checks and both route-save JUnit suites reported')


if __name__ == '__main__':
    try:
        main()
    except (OSError, ValueError) as exc:
        raise SystemExit(str(exc))
