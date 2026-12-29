#!/usr/bin/env python3
"""Inspect every actual merged mapless ABI manifest without uploading them."""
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
# The host enables exactly two ABI splits and disables a universal APK.
for variant in ('globalRelease', 'scopedRelease'):
    manifests = sorted(root.glob(f'**/{variant}/**/AndroidManifest.xml'))
    if len(manifests) != 2:
        raise SystemExit(f'{variant}: expected two merged ABI manifests, got {len(manifests)}: {manifests}')
    for manifest in manifests:
        label = f'{variant} ({manifest})'
        doc = ET.parse(manifest).getroot()
        found = {e.get(ANDROID + 'name') for e in doc.findall('uses-permission')}
        if not required <= found or removed & found:
            raise SystemExit(f'{label}: required or explicitly removed permission mismatch')
        app = doc.find('application')
        if app is None:
            raise SystemExit(f'{label}: missing application')
        for key, expected in expected_app.attrib.items():
            actual = app.get(key)
            if key == ANDROID + 'name':
                if not actual or not actual.endswith('.LocationApp'):
                    raise SystemExit(f'{label}: wrong application class')
            elif actual != expected:
                raise SystemExit(f'{label}: application attribute changed: {key}')
        activities = [e for e in app.findall('activity') if (e.get(ANDROID + 'name') or '').endswith('.MainActivity')]
        if len(activities) != 1:
            raise SystemExit(f'{label}: missing or duplicate MainActivity')
        for key, expected in expected_activity.attrib.items():
            if key != ANDROID + 'name' and activities[0].get(key) != expected:
                raise SystemExit(f'{label}: MainActivity attribute changed: {key}')
        sdk = doc.find('uses-sdk')
        if sdk is None or sdk.get(ANDROID + 'minSdkVersion') != '26':
            raise SystemExit(f'{label}: wrong minSdk')
        prefixes = ('com.amap.', 'com.baidu.', 'com.google.android.geo.API_KEY',
                    'com.google.android.libraries.places.', 'com.google.android.gms.maps.')
        for element in app.iter():
            name = element.get(ANDROID + 'name') or ''
            if name.startswith(prefixes):
                raise SystemExit(f'{label}: provider manifest entry remains: {name}')
        print(f'PASS {label}: permissions, app/activity, minSdk and map-provider entries')
