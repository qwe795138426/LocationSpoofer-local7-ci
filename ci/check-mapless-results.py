#!/usr/bin/env python3
"""Validate both app-ui variants and the original 191-test baseline from JUnit XML."""
from pathlib import Path
import json
import re
import xml.etree.ElementTree as ET

specifications = [
    ('app-ui', 'testGlobalMapsDebugUnitTest', 77),
    ('app-ui', 'testGlobalMaplessDebugUnitTest', 77),
    ('core-data', 'testGlobalDebugUnitTest', 79),
    ('core-geo', 'test', 35),
]
summary_path = Path('ci-evidence/test-summary.json')
summary_path.unlink(missing_ok=True)
problems = []
summary = {}
for module, task, total in specifications:
    expected = {}
    for source in Path(module, 'src/test').rglob('*Test.kt'):
        text = source.read_text()
        match = re.search(r'^package (\S+)', text, re.M)
        if not match:
            raise SystemExit(f'Missing package declaration: {source}')
        name = match.group(1) + '.' + source.stem
        if name in expected:
            problems.append(f'Duplicate source suite: {name}')
        expected[name] = len(re.findall(r'@Test\b', text))
    if sum(expected.values()) != total:
        problems.append(f'{module}/{task}: expected {total} tests, found {sum(expected.values())}')
    actual = {}
    for path in Path(module, 'build/test-results', task).glob('TEST-*.xml'):
        suite = ET.parse(path).getroot()
        name = suite.get('name')
        if not name or name in actual:
            problems.append(f'Missing or duplicate suite: {name}')
        cases = suite.findall('testcase')
        if any(int(suite.get(k, 0)) for k in ('failures', 'errors', 'skipped')):
            problems.append(f'Unsuccessful suite: {name}')
        if any(case.find(tag) is not None for case in cases for tag in ('failure', 'error', 'skipped')):
            problems.append(f'Unsuccessful testcase: {name}')
        case_names = [case.get('name') for case in cases]
        if None in case_names or len(set(case_names)) != len(case_names):
            problems.append(f'Missing or duplicate testcase name: {name}')
        actual[name] = len(cases)
    for name in sorted(set(expected) | set(actual)):
        if expected.get(name) != actual.get(name):
            problems.append(f'{module}/{task}/{name}: expected {expected.get(name)}, saw {actual.get(name)}')
    key = f'{module}:{task}'
    summary[key] = {'expected': total, 'observed': sum(actual.values()), 'suites': len(actual)}
    print(key, 'expected', total, 'observed', sum(actual.values()))
if problems:
    raise SystemExit('\n'.join(problems))
Path('ci-evidence').mkdir(exist_ok=True)
summary_path.write_text(json.dumps(summary, indent=2) + '\n')
