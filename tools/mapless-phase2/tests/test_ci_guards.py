#!/usr/bin/env python3
"""Synthetic success/failure controls for CI evidence and merged-manifest guards."""
from pathlib import Path
import json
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
    ET.SubElement(broken.getroot(), 'testcase', name='synthetic-restored'); broken.write(xml_paths[0])
    assert run('ci/check-mapless-results.py', work).returncode == 0
    # The later manifest writers must preserve the newly reported suite.
    prior = json.loads(summary.read_text())
    prior['syntheticRoutePersistence'] = {'result': 'pass', 'checkCount': 10}
    summary.write_text(json.dumps(prior))

    source = root / 'app-mapless/src/main/AndroidManifest.xml'
    target = work / 'app-mapless/src/main/AndroidManifest.xml'
    target.parent.mkdir(parents=True); shutil.copyfile(source, target)
    tree = ET.parse(source); manifest = tree.getroot()
    for permission in list(manifest.findall('uses-permission')):
        if permission.get(tools + 'node') == 'remove': manifest.remove(permission)
    manifest.find('uses-sdk').set(android + 'minSdkVersion', '26')
    paths = []
    metadata_paths = []
    for variant in ('globalRelease', 'scopedRelease'):
        directory = work / 'app-mapless/build/intermediates/merged_manifests' / variant / ('process' + variant[0].upper() + variant[1:] + 'Manifest')
        elements = []
        for abi in ('arm64-v8a', 'armeabi-v7a'):
            path = directory / abi / 'AndroidManifest.xml'
            path.parent.mkdir(parents=True); tree.write(path); paths.append(path)
            elements.append({'type': 'ONE_OF_MANY', 'filters': [{'filterType': 'ABI', 'value': abi}], 'outputFile': abi + '/AndroidManifest.xml'})
        metadata = directory / 'output-metadata.json'
        metadata.write_text(json.dumps({'version': 3, 'artifactType': {'type': 'MERGED_MANIFESTS'}, 'applicationId': 'com.vincenthzr.locationspoofer', 'variantName': variant, 'elements': elements}))
        metadata_paths.append(metadata)
    assert run('ci/check-mapless-manifests.py', work).returncode == 0
    assert run('ci/check-manifest-differential.py', work).returncode == 0
    for script in ('ci/check-mapless-manifests.py', 'ci/check-manifest-differential.py'):
        result = subprocess.run([sys.executable, str(root / script), '--summary', str(summary)], cwd=work, text=True, capture_output=True)
        assert result.returncode == 0, (script, result.stdout, result.stderr)
    evidence = json.loads(summary.read_text())
    assert evidence['syntheticRoutePersistence'] == {'result': 'pass', 'checkCount': 10}
    assert evidence['manifestChecks']['count'] == 4
    assert evidence['manifestDifferential']['outputCount'] == 4
    assert evidence['manifestDifferential']['guards'] == 3
    assert evidence['manifestDifferential']['referenceSha256'] == 'efedfaa7dbe88a68a6d520e28d30171bef1472bfc71eacf53e55027b8ea67171'
    assert evidence['manifestDifferential']['reviewedSha256'] == '81b7a5055e63b682f86fad58bbd222b8c012d81bb5b102f09cd9bcf532f2384c'
    assert evidence['manifestDifferential']['contentNegativeCasesPerOutput'] == 13
    assert evidence['manifestDifferential']['result'] == 'pass'
    for variant in ('globalRelease', 'scopedRelease'):
        part = evidence['manifestChecks']['outputs'][variant]
        assert part['identityStatus'] == 'verified'
        assert set(part['outputs']) == {'arm64-v8a', 'armeabi-v7a'}
        assert evidence['manifestDifferential']['metadataControls'][variant] == 'pass'
        for entry in part['outputs'].values():
            assert set(entry) == {'outputType', 'pathType', 'sha256'} and entry['outputType'] == 'ONE_OF_MANY' and re.fullmatch(r'[0-9a-f]{64}', entry['sha256'])
    # Without metadata, never claim ABI identities; run all three guards and controls.
    original_global_metadata = metadata_paths[0].read_text()
    metadata_paths[0].unlink()
    fallback_summary = work / 'fallback-summary.json'
    fallback_summary.write_text('{}')
    for script in ('ci/check-mapless-manifests.py', 'ci/check-manifest-differential.py'):
        result = subprocess.run([sys.executable, str(root / script), '--summary', str(fallback_summary)], cwd=work, text=True, capture_output=True)
        assert result.returncode == 0, (script, result.stdout, result.stderr)
    fallback = json.loads(fallback_summary.read_text())
    global_result = fallback['manifestChecks']['outputs']['globalRelease']
    assert global_result['identityStatus'] == 'unverified'
    assert set(global_result['outputs']) == {'unverified-1', 'unverified-2'}
    assert all(entry['outputType'] == 'unknown' for entry in global_result['outputs'].values())
    assert fallback['manifestDifferential']['metadataControls'] == {'globalRelease': 'not_applicable', 'scopedRelease': 'pass'}
    assert fallback['manifestDifferential']['identityByVariant'] == {'globalRelease': 'unverified', 'scopedRelease': 'verified'}
    assert fallback['manifestDifferential']['outputCount'] == 4
    original_scoped_metadata = metadata_paths[1].read_text()
    metadata_paths[1].unlink()
    assert run('ci/check-manifest-differential.py', work).returncode == 0
    metadata_paths[1].write_text(original_scoped_metadata)
    metadata_paths[0].write_text(original_global_metadata)
    # A dependency activity may precede MainActivity. Exercise both names the
    # guards actually accept (.MainActivity and a fully qualified name).
    for index, path in enumerate(paths):
        fixture = ET.parse(path)
        app = fixture.getroot().find('application')
        main = next(e for e in app.findall('activity') if (e.get(android + 'name') or '').endswith('.MainActivity'))
        main.set(android + 'name', '.MainActivity' if index % 2 == 0 else 'com.vincenthzr.locationspoofer.MainActivity')
        app.insert(0, ET.Element('activity', {android + 'name': 'example.UnrelatedActivity'}))
        fixture.write(path)
    result = run('ci/check-manifest-differential.py', work)
    assert result.returncode == 0, (result.stdout, result.stderr)
    for path in paths: tree.write(path)
    # Every split must be checked: inject a prohibited provider and a missing
    # permission separately into each Global and Scoped output.
    for path in paths:
        broken = ET.parse(path); ET.SubElement(broken.getroot().find('application'), 'service', {android + 'name': 'com.amap.api.location.APSService'}); broken.write(path)
        assert run('ci/check-mapless-manifests.py', work).returncode != 0
        tree.write(path)
        broken = ET.parse(path); broken.getroot().remove(broken.getroot().find('uses-permission')); broken.write(path)
        assert run('ci/check-mapless-manifests.py', work).returncode != 0
        tree.write(path)
    paths[0].unlink()
    assert run('ci/check-mapless-manifests.py', work).returncode != 0
    tree.write(paths[0])
    extra = paths[0].parent.parent / 'unexpected' / 'AndroidManifest.xml'
    extra.parent.mkdir(); tree.write(extra)
    assert run('ci/check-mapless-manifests.py', work).returncode != 0
    extra.unlink()
    original_metadata = metadata_paths[0].read_text()
    duplicate = json.loads(original_metadata)
    duplicate['elements'][1]['filters'][0]['value'] = duplicate['elements'][0]['filters'][0]['value']
    metadata_paths[0].write_text(json.dumps(duplicate))
    assert run('ci/check-mapless-manifests.py', work).returncode != 0
    metadata_paths[0].write_text(original_metadata)
    assert run('ci/check-mapless-manifests.py', work).returncode == 0
    for field in ('type', 'path', 'variant', 'invalid'):
        changed = json.loads(original_metadata)
        if field == 'type': changed['elements'][0]['type'] = 'UNIVERSAL'
        elif field == 'path': changed['elements'][1]['outputFile'] = changed['elements'][0]['outputFile']
        elif field == 'variant': changed['variantName'] = 'scopedRelease'
        if field == 'invalid': metadata_paths[0].write_text('{')
        else: metadata_paths[0].write_text(json.dumps(changed))
        assert run('ci/check-mapless-manifests.py', work).returncode != 0
        metadata_paths[0].write_text(original_metadata)
    assert run('ci/check-mapless-manifests.py', work).returncode == 0
print('PASS: synthetic ABI metadata, three-guard 13-case differential, and manifest negative controls')
