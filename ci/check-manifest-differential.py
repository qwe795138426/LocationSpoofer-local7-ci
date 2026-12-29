#!/usr/bin/env python3
"""Compare frozen and current content guards on every generated ABI output.

Real manifests are copied only to a private temporary directory, mutated there,
never printed or uploaded, and removed when the process exits. The same harness
also runs on synthetic fixtures; its output does not attest input provenance.
"""
import argparse
import copy
import hashlib
import importlib.util
import json
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ET

REPO = Path(__file__).resolve().parents[1]
CURRENT = REPO / 'ci/check-mapless-manifests.py'
REFERENCE = REPO / 'ci/reference/check-mapless-manifests-43819.py'
REVIEWED = REPO / 'ci/reference/check-mapless-manifests-45a37ab.py'
REFERENCE_SHA256 = 'efedfaa7dbe88a68a6d520e28d30171bef1472bfc71eacf53e55027b8ea67171'
REVIEWED_SHA256 = '81b7a5055e63b682f86fad58bbd222b8c012d81bb5b102f09cd9bcf532f2384c'
ANDROID = '{http://schemas.android.com/apk/res/android}'
SOURCE = Path('app-mapless/src/main/AndroidManifest.xml')
ROOT = Path('app-mapless/build/intermediates/merged_manifests')
VARIANTS = ('globalRelease', 'scopedRelease')
CASES = {
    'missing-required-permission': 'permission mismatch',
    'explicitly-removed-permission': 'permission mismatch',
    'missing-application': 'missing application',
    'wrong-application-class': 'wrong application class',
    'application-attribute': 'application attribute changed',
    'missing-activity': 'missing or duplicate MainActivity',
    'activity-exported-changed': 'MainActivity attribute changed',
    'wrong-min-sdk': 'wrong minSdk',
    'amap-service': 'provider manifest entry remains',
    'baidu-provider': 'provider manifest entry remains',
    'google-api-key': 'provider manifest entry remains',
    'places-component': 'provider manifest entry remains',
    'google-maps-component': 'provider manifest entry remains',
}


def fail(message):
    raise SystemExit(message)


def invoke(script, cwd):
    # Capture all text: neither XML nor attacker-controlled names enter CI logs.
    return subprocess.run([sys.executable, str(script)], cwd=cwd, text=True, capture_output=True)


def require_clean(script, cwd, label):
    if invoke(script, cwd).returncode != 0:
        fail(f'{label}: baseline rejected')


def require_rejection(script, cwd, expected, label):
    result = invoke(script, cwd)
    if result.returncode == 0 or expected not in result.stdout + result.stderr:
        fail(f'{label}: negative control not rejected for the expected reason')


def guarded_main_activity(app):
    activities = [e for e in app.findall('activity') if (e.get(ANDROID + 'name') or '').endswith('.MainActivity')]
    if len(activities) != 1:
        fail('mutation fixture must have exactly one MainActivity')
    return activities[0]


def mutate(case, doc):
    app = doc.find('application')
    if case == 'missing-required-permission':
        perm = next((e for e in doc.findall('uses-permission') if e.get(ANDROID+'name') == 'android.permission.ACCESS_FINE_LOCATION'), None)
        if perm is None:
            fail('fixture missing required permission')
        doc.remove(perm)
    elif case == 'explicitly-removed-permission':
        ET.SubElement(doc, 'uses-permission', {ANDROID+'name': 'android.permission.REQUEST_INSTALL_PACKAGES'})
    elif case == 'missing-application':
        doc.remove(app)
    elif case == 'wrong-application-class':
        app.set(ANDROID+'name', 'example.UnexpectedApp')
    elif case == 'application-attribute':
        app.set(ANDROID+'allowBackup', 'true')
    elif case == 'missing-activity':
        app.remove(guarded_main_activity(app))
    elif case == 'activity-exported-changed':
        guarded_main_activity(app).set(ANDROID+'exported', 'false')
    elif case == 'wrong-min-sdk':
        doc.find('uses-sdk').set(ANDROID+'minSdkVersion', '25')
    else:
        tag, name = {
            'amap-service': ('service', 'com.amap.api.location.APSService'),
            'baidu-provider': ('provider', 'com.baidu.location.BaiduProvider'),
            'google-api-key': ('meta-data', 'com.google.android.geo.API_KEY'),
            'places-component': ('service', 'com.google.android.libraries.places.Unexpected'),
            'google-maps-component': ('receiver', 'com.google.android.gms.maps.Unexpected'),
        }[case]
        ET.SubElement(app, tag, {ANDROID+'name': name})


def write(path, doc):
    path.parent.mkdir(parents=True, exist_ok=True)
    ET.ElementTree(doc).write(path, encoding='unicode')


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--summary', type=Path)
    args = parser.parse_args()
    if hashlib.sha256(REFERENCE.read_bytes()).hexdigest() != REFERENCE_SHA256:
        fail('frozen original guard identity mismatch')
    if hashlib.sha256(REVIEWED.read_bytes()).hexdigest() != REVIEWED_SHA256:
        fail('frozen reviewed guard identity mismatch')
    # Load the current identifier without invoking its command-line main or writing pyc files.
    sys.dont_write_bytecode = True
    spec = importlib.util.spec_from_file_location('manifest_guard', CURRENT)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    identified = {variant: module.identify(variant) for variant in VARIANTS}
    actual = {variant: identified[variant]['outputs'] for variant in VARIANTS}
    slots = {variant: sorted(actual[variant]) for variant in VARIANTS}
    require_clean(CURRENT, Path.cwd(), 'current real-input guard')
    with tempfile.TemporaryDirectory(prefix='manifest-differential-') as temp:
        tmp = Path(temp)
        old_work, reviewed_work, new_work = tmp / 'original', tmp / 'reviewed', tmp / 'current'
        for work in (old_work, reviewed_work, new_work):
            target = work / SOURCE
            target.parent.mkdir(parents=True)
            shutil.copyfile(SOURCE, target)
        for variant in VARIANTS:
            task = 'process' + variant[0].upper() + variant[1:] + 'Manifest'
            metadata = ROOT / variant / task / 'output-metadata.json'
            for work in (reviewed_work, new_work):
                if metadata.exists():
                    dest = work / metadata
                    dest.parent.mkdir(parents=True)
                    shutil.copyfile(metadata, dest)
                for slot in slots[variant]:
                    source_path = actual[variant][slot][0]
                    dest = work / source_path
                    dest.parent.mkdir(parents=True, exist_ok=True)
                    shutil.copyfile(source_path, dest)
        old_paths = {}
        reviewed_paths = {}
        new_paths = {}
        for variant in VARIANTS:
            old_paths[variant] = old_work / ROOT / variant / 'single' / 'AndroidManifest.xml'
            old_paths[variant].parent.mkdir(parents=True)
            reviewed_paths[variant] = {slot: reviewed_work / actual[variant][slot][0] for slot in slots[variant]}
            new_paths[variant] = {slot: new_work / actual[variant][slot][0] for slot in slots[variant]}
        for a in slots[VARIANTS[0]]:
            for b in slots[VARIANTS[1]]:
                shutil.copyfile(actual[VARIANTS[0]][a][0], old_paths[VARIANTS[0]])
                shutil.copyfile(actual[VARIANTS[1]][b][0], old_paths[VARIANTS[1]])
                require_clean(REFERENCE, old_work, 'original content guard')
        require_clean(REVIEWED, reviewed_work, 'reviewed copied-output guard')
        require_clean(CURRENT, new_work, 'current copied-output guard')
        for variant in VARIANTS:
            other = VARIANTS[1] if variant == VARIANTS[0] else VARIANTS[0]
            for slot in slots[variant]:
                real_path = actual[variant][slot][0]
                for case, expected in CASES.items():
                    doc = ET.parse(real_path).getroot()
                    mutate(case, doc)
                    shutil.copyfile(actual[other][slots[other][0]][0], old_paths[other])
                    write(old_paths[variant], copy.deepcopy(doc))
                    require_rejection(REFERENCE, old_work, expected, 'original content guard')
                    reviewed_target = reviewed_paths[variant][slot]
                    write(reviewed_target, copy.deepcopy(doc))
                    require_rejection(REVIEWED, reviewed_work, expected, 'reviewed content guard')
                    shutil.copyfile(real_path, reviewed_target)
                    target = new_paths[variant][slot]
                    write(target, doc)
                    require_rejection(CURRENT, new_work, expected, 'current content guard')
                    shutil.copyfile(real_path, target)
                print(f'PASS {variant}/{slot}: all three guards reject {len(CASES)} content controls')
        # Test missing and extra outputs separately for every variant and both two-output guards.
        for variant in VARIANTS:
            count_message = ('expected exactly two unverified manifest outputs'
                             if identified[variant]['identityStatus'] == 'unverified' else None)
            for work, paths, script, missing_message, extra_message in (
                (reviewed_work, reviewed_paths, REVIEWED, 'expected two merged ABI manifests', 'expected two merged ABI manifests'),
                (new_work, new_paths, CURRENT, count_message or 'missing or unsafe manifest output', count_message or 'missing or unlisted merged manifest'),
            ):
                for slot in slots[variant]:
                    victim = paths[variant][slot]
                    victim.unlink()
                    require_rejection(script, work, missing_message, 'missing-output control')
                    shutil.copyfile(actual[variant][slot][0], victim)
                extra = work / ROOT / variant / 'unexpected' / 'AndroidManifest.xml'
                extra.parent.mkdir(parents=True)
                shutil.copyfile(actual[variant][slots[variant][0]][0], extra)
                require_rejection(script, work, extra_message, 'extra-output control')
                extra.unlink()
        metadata_controls = {}
        for variant in VARIANTS:
            if identified[variant]['identityStatus'] != 'verified':
                metadata_controls[variant] = 'not_applicable'
                continue
            task = 'process' + variant[0].upper() + variant[1:] + 'Manifest'
            metadata = new_work / ROOT / variant / task / 'output-metadata.json'
            saved = metadata.read_bytes()
            obj = json.loads(saved)
            obj['elements'][1]['filters'][0]['value'] = obj['elements'][0]['filters'][0]['value']
            metadata.write_text(json.dumps(obj))
            require_rejection(CURRENT, new_work, 'unexpected or duplicate ABI', 'duplicate-ABI control')
            metadata.write_bytes(saved)
            obj = json.loads(saved)
            obj['elements'][0]['outputFile'] = '../outside/AndroidManifest.xml'
            metadata.write_text(json.dumps(obj))
            require_rejection(CURRENT, new_work, 'unsafe output filename', 'path-traversal control')
            metadata.write_bytes(saved)
            metadata_controls[variant] = 'pass'
        require_clean(REVIEWED, reviewed_work, 'restored reviewed guard')
        require_clean(CURRENT, new_work, 'restored output guard')
    print('PASS both frozen guards and current guard checked each output; output controls rejected')
    if args.summary:
        try:
            previous = json.loads(args.summary.read_text())
        except (OSError, ValueError):
            fail('missing or invalid prior test summary')
        if not isinstance(previous, dict) or 'manifestDifferential' in previous:
            fail('unexpected prior test summary')
        previous['manifestDifferential'] = {
            'referenceSha256': REFERENCE_SHA256, 'reviewedSha256': REVIEWED_SHA256,
            'guards': 3, 'variants': len(VARIANTS), 'outputCount': sum(len(slots[v]) for v in VARIANTS),
            'identityByVariant': {v: identified[v]['identityStatus'] for v in VARIANTS},
            'metadataControls': metadata_controls,
            'contentNegativeCasesPerOutput': len(CASES),
            'outputNegativeControls': ['missing', 'extra'],
            'result': 'pass',
        }
        args.summary.write_text(json.dumps(previous, indent=2) + '\n')


if __name__ == '__main__':
    main()
