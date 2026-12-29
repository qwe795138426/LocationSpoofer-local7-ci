#!/usr/bin/env python3
"""Check every identified mapless ABI manifest; never emit or upload XML."""
import argparse
import hashlib
import json
from pathlib import Path, PurePosixPath
import xml.etree.ElementTree as ET

ANDROID = '{http://schemas.android.com/apk/res/android}'
TOOLS = '{http://schemas.android.com/tools}'
VARIANTS = ('globalRelease', 'scopedRelease')
ABIS = frozenset(('arm64-v8a', 'armeabi-v7a'))
ROOT = Path('app-mapless/build/intermediates/merged_manifests')
SOURCE = Path('app-mapless/src/main/AndroidManifest.xml')


def fail(message):
    raise SystemExit(message)


def identify(variant):
    """Identify ABI outputs from metadata, or honestly count two if metadata is absent."""
    task = 'process' + variant[0].upper() + variant[1:] + 'Manifest'
    directory = ROOT / variant / task
    metadata_path = directory / 'output-metadata.json'
    directory_resolved = directory.resolve()
    if metadata_path.is_symlink():
        fail(f'{variant}: unsafe output metadata')
    if not metadata_path.exists():
        paths = sorted((ROOT / variant).rglob('AndroidManifest.xml'))
        if len(paths) != 2:
            fail(f'{variant}: expected exactly two unverified manifest outputs')
        if (any(not p.is_file() or p.is_symlink() or not p.resolve().is_relative_to(directory_resolved) for p in paths)
                or len({p.resolve() for p in paths}) != 2):
            fail(f'{variant}: missing, duplicate or unsafe unverified output')
        found = {}
        for index, path in enumerate(paths, 1):
            relative = path.relative_to(directory)
            found[f'unverified-{index}'] = (path, 'nested' if len(relative.parts) > 1 else 'flat')
        return {'identityStatus': 'unverified', 'outputs': found}
    try:
        metadata = json.loads(metadata_path.read_text())
    except (OSError, ValueError):
        fail(f'{variant}: invalid output metadata')
    if (metadata.get('version') != 3 or metadata.get('variantName') != variant or
        metadata.get('applicationId') != 'com.vincenthzr.locationspoofer' or
        metadata.get('artifactType', {}).get('type') != 'MERGED_MANIFESTS'):
        fail(f'{variant}: unexpected output metadata identity')
    elements = metadata.get('elements')
    if not isinstance(elements, list) or len(elements) != 2:
        fail(f'{variant}: expected exactly two metadata elements')
    found = {}
    for element in elements:
        if not isinstance(element, dict) or element.get('type') != 'ONE_OF_MANY':
            fail(f'{variant}: unexpected output type')
        filters = element.get('filters')
        if not isinstance(filters, list) or len(filters) != 1 or not isinstance(filters[0], dict):
            fail(f'{variant}: expected one ABI filter per output')
        filt = filters[0]
        abi = filt.get('value')
        if filt.get('filterType') != 'ABI' or abi not in ABIS or abi in found:
            fail(f'{variant}: unexpected or duplicate ABI')
        name = element.get('outputFile')
        if not isinstance(name, str):
            fail(f'{variant}: missing output filename')
        relative = PurePosixPath(name)
        if relative.is_absolute() or '..' in relative.parts or relative.name != 'AndroidManifest.xml':
            fail(f'{variant}: unsafe output filename')
        path = directory.joinpath(*relative.parts)
        resolved = path.resolve()
        if not resolved.is_relative_to(directory_resolved) or not path.is_file() or path.is_symlink():
            fail(f'{variant}: missing or unsafe manifest output')
        if resolved in [item[0].resolve() for item in found.values()]:
            fail(f'{variant}: duplicate manifest path')
        found[abi] = (path, 'nested' if len(relative.parts) > 1 else 'flat')
    if set(found) != ABIS:
        fail(f'{variant}: ABI outputs do not match the configured splits')
    # Account for every manifest in this variant; no unlisted file can be ignored.
    discovered = [p.resolve() for p in (ROOT / variant).rglob('AndroidManifest.xml')]
    listed = [p.resolve() for p, _ in found.values()]
    if len(discovered) != 2 or set(discovered) != set(listed):
        fail(f'{variant}: missing or unlisted merged manifest')
    return {'identityStatus': 'verified', 'outputs': found}


def validate(path, label, source):
    """Same content boundary as the frozen 43819 guard, applied per output."""
    required = {e.get(ANDROID + 'name') for e in source.findall('uses-permission') if e.get(TOOLS + 'node') != 'remove'}
    removed = {e.get(ANDROID + 'name') for e in source.findall('uses-permission') if e.get(TOOLS + 'node') == 'remove'}
    expected_app = source.find('application')
    expected_activity = expected_app.find('activity')
    try:
        doc = ET.parse(path).getroot()
    except (OSError, ET.ParseError):
        fail(f'{label}: unreadable or malformed merged manifest')
    found = {e.get(ANDROID + 'name') for e in doc.findall('uses-permission')}
    if not required <= found or removed & found:
        fail(f'{label}: required or explicitly removed permission mismatch')
    app = doc.find('application')
    if app is None:
        fail(f'{label}: missing application')
    for key, expected in expected_app.attrib.items():
        actual = app.get(key)
        if key == ANDROID + 'name':
            if not actual or not actual.endswith('.LocationApp'):
                fail(f'{label}: wrong application class')
        elif actual != expected:
            fail(f'{label}: application attribute changed: {key}')
    activities = [e for e in app.findall('activity') if (e.get(ANDROID + 'name') or '').endswith('.MainActivity')]
    if len(activities) != 1:
        fail(f'{label}: missing or duplicate MainActivity')
    for key, expected in expected_activity.attrib.items():
        if key != ANDROID + 'name' and activities[0].get(key) != expected:
            fail(f'{label}: MainActivity attribute changed: {key}')
    sdk = doc.find('uses-sdk')
    if sdk is None or sdk.get(ANDROID + 'minSdkVersion') != '26':
        fail(f'{label}: wrong minSdk')
    prefixes = ('com.amap.', 'com.baidu.', 'com.google.android.geo.API_KEY',
                'com.google.android.libraries.places.', 'com.google.android.gms.maps.')
    for element in app.iter():
        name = element.get(ANDROID + 'name') or ''
        if name.startswith(prefixes):
            fail(f'{label}: provider manifest entry remains')


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--summary', type=Path)
    args = parser.parse_args()
    source = ET.parse(SOURCE).getroot()
    summary = {}
    for variant in VARIANTS:
        identified = identify(variant)
        identity = identified['identityStatus']
        summary[variant] = {'identityStatus': identity, 'outputs': {}}
        for slot, (path, path_type) in sorted(identified['outputs'].items()):
            validate(path, f'{variant}/{slot}', source)
            digest = hashlib.sha256(path.read_bytes()).hexdigest()
            output_type = 'ONE_OF_MANY' if identity == 'verified' else 'unknown'
            summary[variant]['outputs'][slot] = {'outputType': output_type, 'pathType': path_type, 'sha256': digest}
            print(f'PASS {variant}/{slot}: identity={identity}, outputType={output_type}, pathType={path_type}, content checks, sha256={digest}')
    if args.summary:
        try:
            previous = json.loads(args.summary.read_text())
        except (OSError, ValueError):
            fail('missing or invalid prior test summary')
        if not isinstance(previous, dict) or 'manifestChecks' in previous:
            fail('unexpected prior test summary')
        previous['manifestChecks'] = {'outputs': summary, 'count': 4}
        args.summary.write_text(json.dumps(previous, indent=2) + '\n')


if __name__ == '__main__':
    main()
