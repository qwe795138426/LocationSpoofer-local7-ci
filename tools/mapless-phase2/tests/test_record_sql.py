#!/usr/bin/env python3
"""Run the production conditional metadata UPDATE against synthetic SQLite rows."""
from pathlib import Path
import re
import sqlite3

root = Path(__file__).resolve().parents[3]
text = (root / 'core-data/src/main/java/com/vincenthzr/locationspoofer/data/db/EnvironmentDao.kt').read_text()
match = re.search(r'@Query\("([^"]+)"\)\s+suspend fun updateMetadataIfUnchanged\(', text)
assert match
sql = match.group(1)
with sqlite3.connect(':memory:') as db:
    db.execute('CREATE TABLE location_records (id INTEGER PRIMARY KEY, lat REAL, lng REAL, placeName TEXT, remark TEXT, selectedWifiBssid TEXT, selectedBluetoothAddress TEXT, selectedCellKey TEXT)')
    db.execute('INSERT INTO location_records VALUES (1, 10, 20, "old", "note", NULL, NULL, NULL)')
    params = dict(id=1, lat=11, lng=21, placeName='new', remark='updated', selectedWifiBssid=None,
                  selectedBluetoothAddress=None, selectedCellKey=None, expectedLat=10, expectedLng=20,
                  expectedPlaceName='old', expectedRemark='note')
    assert db.execute(sql, params).rowcount == 1
    assert db.execute('SELECT lat, lng, placeName, remark FROM location_records WHERE id=1').fetchone() == (11.0, 21.0, 'new', 'updated')
    assert db.execute(sql, params).rowcount == 0  # stale snapshot cannot overwrite refreshed record
    assert db.execute('SELECT lat, lng, placeName, remark FROM location_records WHERE id=1').fetchone() == (11.0, 21.0, 'new', 'updated')
    db.execute('DELETE FROM location_records WHERE id=1')
    assert db.execute(sql, params).rowcount == 0
print('PASS: actual conditional metadata SQL accepts the matching row and rejects stale/deleted rows')
