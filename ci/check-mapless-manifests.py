#!/usr/bin/env python3
"""Inspect actual merged mapless manifests without uploading them."""
from pathlib import Path
import xml.etree.ElementTree as ET

ANDROID = '{http://schemas.android.com/apk/res/android}'
TOOLS = '{http://schemas.android.com/tools}'
source = ET.parse('app-mapless/src/main/AndroidManifest.xml').getroot()
required = {e.get(ANDROID + 'name') for e in source.findall('uses-permission') if e.get(TOOLS + 'node') != 'remove'}
removed = {e.get(ANDROID + 'name') for e in source.findall('uses-permission') if e.get(TOOLS + 'node') == 'remove'}
expected_app = source.find('application')
expected_activity = expected_app.find('activity')
root = Path('app-mapless/build/intermediates/merged_manifests')
for variant in ('globalRelease', 'scopedRelease'):
    manifests = list(root.glob(f'**/{variant}/**/AndroidManifest.xml'))
    if len(manifests) != 1:
        raise SystemExit(f'{variant}: expected one merged manifest, got {len(manifests)}')
    doc = ET.parse(manifests[0]).getroot()
    found = {e.get(ANDROID + 'name') for e in doc.findall('uses-permission')}
    if not required <= found or removed & found:
        raise SystemExit(f'{variant}: required or explicitly removed permission mismatch')
    app = doc.find('application')
    if app is None:
        raise SystemExit(f'{variant}: missing application')
    for key, expected in expected_app.attrib.items():
        actual = app.get(key)
        if key == ANDROID + 'name':
            if not actual or not actual.endswith('.LocationApp'):
                raise SystemExit(f'{variant}: wrong application class')
        elif actual != expected:
            raise SystemExit(f'{variant}: application attribute changed: {key}')
    activities = [e for e in app.findall('activity') if (e.get(ANDROID + 'name') or '').endswith('.MainActivity')]
    if len(activities) != 1:
        raise SystemExit(f'{variant}: missing or duplicate MainActivity')
    for key, expected in expected_activity.attrib.items():
        if key != ANDROID + 'name' and activities[0].get(key) != expected:
            raise SystemExit(f'{variant}: MainActivity attribute changed: {key}')
    sdk = doc.find('uses-sdk')
    if sdk is None or sdk.get(ANDROID + 'minSdkVersion') != '26':
        raise SystemExit(f'{variant}: wrong minSdk')
    prefixes = ('com.amap.', 'com.baidu.', 'com.google.android.geo.API_KEY',
                'com.google.android.libraries.places.', 'com.google.android.gms.maps.')
    for element in app.iter():
        name = element.get(ANDROID + 'name') or ''
        if name.startswith(prefixes):
            raise SystemExit(f'{variant}: provider manifest entry remains: {name}')
    print(f'PASS {variant}: merged manifest permissions, app/activity, minSdk and map-provider entries')
