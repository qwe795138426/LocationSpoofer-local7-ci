#!/usr/bin/env python3
"""Check that the original per-manifest content predicates remain intact."""
from pathlib import Path
import textwrap

root = Path(__file__).resolve().parent
old = (root / 'reference/check-mapless-manifests-43819.py').read_text()
new = (root / 'check-mapless-manifests.py').read_text()
start = "    found = {e.get(ANDROID + 'name')"
a = old[old.index(start):old.index("    print(f'PASS")]
b = new[new.index(start):new.index('\n\n\ndef main():')]
a = (textwrap.dedent(a).replace('raise SystemExit(', 'fail(')
     .replace('{variant}', '{label}')
     .replace('provider manifest entry remains: {name}', 'provider manifest entry remains'))
if a.strip() != textwrap.dedent(b).strip():
    raise SystemExit('original manifest content predicates differ')
for prefix in ('required = ', 'removed = ', 'expected_app = ', 'expected_activity = '):
    def line(text):
        matches = [s.strip() for s in text.splitlines() if s.strip().startswith(prefix)]
        if len(matches) != 1:
            raise SystemExit('original manifest source assertion is missing or ambiguous')
        return matches[0]
    if line(old) != line(new):
        raise SystemExit('original manifest source assertion differs')
print('PASS: original manifest content predicates and source-derived expectations retained')
