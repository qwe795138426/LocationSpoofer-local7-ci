#!/usr/bin/env python3
"""Synthetic success/failure controls for CI evidence and merged-manifest guards."""
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[3]
android = '{http://schemas.android.com/apk/res/android}'
tools = '{http://schemas.android.com/tools}'

def run(script, cwd):
    return subprocess.run([sys.executable, str(root / script)], cwd=cwd, text=True, capture_output=True)

with tempfile.TemporaryDirectory() as temp:
    work = Path(temp)
    for module in ('app-ui', 'core-data', 'core-geo'):
        shutil.copytree(root / module / 'src/test', work / module / 'src/test')
    specs = [('app-ui', 'testGlobalMapsDebugUnitTest'), ('app-ui', 'testGlobalMaplessDebugUnitTest'),
             ('core-data', 'testGlobalDebugUnitTest'), ('core-geo', 'test')]
    xml_paths = []
    for module, task in specs:
        dest = work / module / 'build/test-results' / task
        dest.mkdir(parents=True)
        for source in (work / module / 'src/test').rglob('*Test.kt'):
            text = source.read_text()
            package = re.search(r'^package (\S+)', text, re.M).group(1)
            suite = ET.Element('testsuite', name=package + '.' + source.stem)
            for number in range(len(re.findall(r'@Test\b', text))):
                ET.SubElement(suite, 'testcase', name=f'synthetic-{number}')
            path = dest / f'TEST-{source.stem}.xml'
            ET.ElementTree(suite).write(path)
            xml_paths.append(path)
    assert run('ci/check-mapless-results.py', work).returncode == 0
    summary = work / 'ci-evidence/test-summary.json'
    assert summary.is_file()
    broken = ET.parse(xml_paths[0]); broken.getroot().remove(broken.getroot().find('testcase')); broken.write(xml_paths[0])
    assert run('ci/check-mapless-results.py', work).returncode != 0 and not summary.exists()

    source = root / 'app-mapless/src/main/AndroidManifest.xml'
    target = work / 'app-mapless/src/main/AndroidManifest.xml'
    target.parent.mkdir(parents=True); shutil.copyfile(source, target)
    tree = ET.parse(source); manifest = tree.getroot()
    for permission in list(manifest.findall('uses-permission')):
        if permission.get(tools + 'node') == 'remove': manifest.remove(permission)
    manifest.find('uses-sdk').set(android + 'minSdkVersion', '26')
    paths = []
    for variant in ('globalRelease', 'scopedRelease'):
        path = work / 'app-mapless/build/intermediates/merged_manifests' / variant / ('process' + variant[0].upper() + variant[1:] + 'Manifest') / 'AndroidManifest.xml'
        path.parent.mkdir(parents=True); tree.write(path); paths.append(path)
    assert run('ci/check-mapless-manifests.py', work).returncode == 0
    broken = ET.parse(paths[0]); ET.SubElement(broken.getroot().find('application'), 'service', {android + 'name': 'com.amap.api.location.APSService'}); broken.write(paths[0])
    assert run('ci/check-mapless-manifests.py', work).returncode != 0
    tree.write(paths[0])
    broken = ET.parse(paths[1]); broken.getroot().remove(broken.getroot().find('uses-permission')); broken.write(paths[1])
    assert run('ci/check-mapless-manifests.py', work).returncode != 0
print('PASS: synthetic CI guards accept complete results/manifests and reject missing test, provider and permission')
