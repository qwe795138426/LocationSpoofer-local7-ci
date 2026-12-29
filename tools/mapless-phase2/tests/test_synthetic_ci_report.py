#!/usr/bin/env python3
"""Synthetic tests for CI reporting gates and localized recovery resources."""
import contextlib
import importlib.util
import io
import json
from pathlib import Path
import shutil
import sys
import tempfile
from types import SimpleNamespace
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[3]
sys.dont_write_bytecode = True
spec = importlib.util.spec_from_file_location('synthetic_report', root / 'ci/run-mapless-synthetic.py')
report = importlib.util.module_from_spec(spec)
spec.loader.exec_module(report)


def rejected(fn):
    try:
        fn()
    except (OSError, ValueError):
        return
    raise AssertionError('negative control unexpectedly accepted')


markers = '\n'.join(report.MARKERS.values()) + '\n'
assert report.validate_markers(0, markers) == sorted(report.MARKERS)
rejected(lambda: report.validate_markers(1, markers))
for marker in report.MARKERS.values():
    rejected(lambda m=marker: report.validate_markers(0, markers.replace(m + '\n', '')))
    rejected(lambda m=marker: report.validate_markers(0, markers + m + '\n'))

with tempfile.TemporaryDirectory() as temp:
    work = Path(temp)
    source_path = 'app-ui/src/test/java/com/vincenthzr/locationspoofer/data/model/RouteSaveTest.kt'
    (work / source_path).parent.mkdir(parents=True)
    shutil.copyfile(root / source_path, work / source_path)
    result_paths = []
    for task in report.TASKS:
        path = work / 'app-ui/build/test-results' / task / ('TEST-' + report.ROUTE_CLASS + '.xml')
        path.parent.mkdir(parents=True)
        suite = ET.Element('testsuite', name=report.ROUTE_CLASS, tests=str(len(report.METHODS)), failures='0', errors='0', skipped='0')
        for name in sorted(report.METHODS):
            ET.SubElement(suite, 'testcase', name=name, classname=report.ROUTE_CLASS)
        ET.ElementTree(suite).write(path)
        result_paths.append(path)
    assert set(report.validate_junit(work)) == set(report.TASKS)
    path = result_paths[0]
    original = path.read_bytes()
    tree = ET.parse(path)
    tree.getroot().find('testcase').set('name', 'notTheRequiredTest')
    tree.write(path)
    rejected(lambda: report.validate_junit(work))
    path.write_bytes(original)
    for tag in ('skipped', 'failure', 'error'):
        tree = ET.parse(path)
        ET.SubElement(tree.getroot().find('testcase'), tag)
        tree.write(path)
        rejected(lambda: report.validate_junit(work))
        path.write_bytes(original)
    tree = ET.parse(path)
    tree.getroot().findall('testcase')[1].set('name', tree.getroot().find('testcase').get('name'))
    tree.write(path)
    rejected(lambda: report.validate_junit(work))
    path.write_bytes(original)
    path.unlink()
    rejected(lambda: report.validate_junit(work))
    path.write_bytes(original)
    summary = {task: {'expected': count, 'observed': count} for task, count in report.EXPECTED_TOTALS.items()}
    path = work / 'test-summary.json'
    path.write_text(json.dumps(summary))
    assert report.load_summary(path) == summary
    summary[next(iter(summary))]['observed'] -= 1
    path.write_text(json.dumps(summary))
    rejected(lambda: report.load_summary(path))
    summary['syntheticRoutePersistence'] = {'result': 'pass'}
    path.write_text(json.dumps(summary))
    rejected(lambda: report.load_summary(path))

    evidence = work / 'ci-evidence/test-summary.json'
    evidence.parent.mkdir()
    clean = {task: {'expected': count, 'observed': count} for task, count in report.EXPECTED_TOTALS.items()}
    saved_root, saved_run = report.ROOT, report.subprocess.run
    report.ROOT = work
    try:
        def fake_run(command, **kwargs):
            assert command == ['bash', 'tools/mapless-phase2/test.sh'] and kwargs['cwd'] == work
            return SimpleNamespace(returncode=0, stdout=markers)
        report.subprocess.run = fake_run
        evidence.write_text(json.dumps(clean))
        with contextlib.redirect_stdout(io.StringIO()):
            report.main()
        completed = json.loads(evidence.read_text())
        assert completed['syntheticRoutePersistence']['result'] == 'pass'
        assert completed['syntheticRoutePersistence']['checkCount'] == len(report.MARKERS)
        assert all(completed[key] == value for key, value in clean.items())
        report.subprocess.run = lambda *args, **kwargs: SimpleNamespace(returncode=0, stdout='')
        evidence.write_text(json.dumps(clean))
        with contextlib.redirect_stdout(io.StringIO()):
            rejected(report.main)
        assert json.loads(evidence.read_text())['syntheticRoutePersistence']['result'] == 'failed'
        result_paths[0].unlink()
        evidence.write_text(json.dumps(clean))
        rejected(report.main)
        assert json.loads(evidence.read_text())['syntheticRoutePersistence']['result'] == 'failed'
    finally:
        report.ROOT, report.subprocess.run = saved_root, saved_run

for locale in ('values', 'values-zh'):
    xml = ET.parse(root / 'app-ui/src/main/res' / locale / 'strings.xml').getroot()
    for key in ('route_save_failed', 'route_save_uncertain', 'close'):
        elements = [node for node in xml.findall('string') if node.get('name') == key]
        assert len(elements) == 1 and ''.join(elements[0].itertext()).strip()
        if key != 'close':
            text = ''.join(elements[0].itertext()).lower()
            assert all(word in text for word in (('检查', '已保存') if locale == 'values-zh' else ('check', 'saved routes')))
print('PASS: synthetic CI report rejects missing, skipped, duplicate and failed cases')
