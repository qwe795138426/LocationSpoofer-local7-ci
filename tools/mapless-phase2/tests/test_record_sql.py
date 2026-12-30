#!/usr/bin/env python3
"""Run the production conditional metadata UPDATE against synthetic SQLite rows."""
from pathlib import Path
import re
import sqlite3

root = Path(__file__).resolve().parents[3]
text = (root / 'core-data/src/main/java/com/vincenthzr/locationspoofer/data/db/EnvironmentDao.kt').read_text()
match = re.search(r'@Query\("([^"]+)"\)\s+suspend fun updateMetadataIfUnchanged\((.*?)\): Int', text, re.S)
assert match
sql = match.group(1)
arguments = re.findall(r'\b(\w+)\s*:\s*(?:Long|Double|String\??|Boolean)', match.group(2))
assert len(arguments) == len(set(arguments))
assert set(arguments) == set(re.findall(r':(\w+)', sql))
fake = (root / 'tools/mapless-phase2/fixtures/FakeManageData.kt').read_text()
fake_match = re.search(r'suspend fun updateMetadataIfUnchanged\((.*?)\): Int', fake, re.S)
assert fake_match and re.findall(r'\b(\w+)\s*:\s*(?:Long|Double|String\??|Boolean)', fake_match.group(1)) == arguments
fields = (
    ('selectedWifiBssid', 'writeSelectedWifi', 'expectedSelectedWifi'),
    ('selectedBluetoothAddress', 'writeSelectedBluetooth', 'expectedSelectedBluetooth'),
    ('selectedCellKey', 'writeSelectedCell', 'expectedSelectedCell'),
)
with sqlite3.connect(':memory:') as db:
    db.execute('CREATE TABLE location_records (id INTEGER PRIMARY KEY, lat REAL, lng REAL, placeName TEXT, remark TEXT, selectedWifiBssid TEXT, selectedBluetoothAddress TEXT, selectedCellKey TEXT)')
    def reset(values=('old-wifi', 'old-bluetooth', 'old-cell')):
        db.execute('DELETE FROM location_records')
        db.execute('INSERT INTO location_records VALUES (1, 10, 20, ?, ?, ?, ?, ?)', ('old', 'note', *values))
    def params(values=('old-wifi', 'old-bluetooth', 'old-cell')):
        p = dict(id=1, lat=11, lng=21, placeName='new', remark='updated',
                 expectedLat=10, expectedLng=20, expectedPlaceName='old', expectedRemark='note')
        for (column, flag, expected), value in zip(fields, values):
            p[column] = value
            p[flag] = False
            p[expected] = value
        return p
    def selected():
        return db.execute('SELECT selectedWifiBssid, selectedBluetoothAddress, selectedCellKey FROM location_records WHERE id=1').fetchone()
    def metadata():
        return db.execute('SELECT lat, lng, placeName, remark FROM location_records WHERE id=1').fetchone()

    for index, (column, flag, expected) in enumerate(fields):
        reset(); p = params()
        db.execute(f'UPDATE location_records SET {column} = ? WHERE id=1', ('concurrent',))
        assert db.execute(sql, p).rowcount == 1
        assert selected()[index] == 'concurrent', f'untouched {column} overwritten'
        assert metadata() == (11.0, 21.0, 'new', 'updated')

        reset(); p = params(); p[flag] = True; p[column] = 'requested'
        db.execute(f'UPDATE location_records SET {column} = ? WHERE id=1', ('concurrent',))
        assert db.execute(sql, p).rowcount == 0
        assert selected()[index] == 'concurrent' and metadata() == (10.0, 20.0, 'old', 'note')

        # A user who explicitly returns to the old value still owns the field.
        reset(); p = params(); p[flag] = True
        db.execute(f'UPDATE location_records SET {column} = ? WHERE id=1', ('concurrent',))
        assert db.execute(sql, p).rowcount == 0 and selected()[index] == 'concurrent'

        reset(); p = params(); p[flag] = True; p[column] = 'requested'
        assert db.execute(sql, p).rowcount == 1 and selected()[index] == 'requested'

        reset(); p = params(); p[flag] = True; p[column] = 'requested'
        db.execute(f'UPDATE location_records SET {column} = ? WHERE id=1', ('requested',))
        assert db.execute(sql, p).rowcount == 1 and selected()[index] == 'requested'

        # Null is a real selection (automatic mode); compare it without SQL NULL equality traps.
        values = list(('old-wifi', 'old-bluetooth', 'old-cell')); values[index] = None
        reset(tuple(values)); p = params(tuple(values)); p[flag] = True; p[column] = 'requested'
        assert db.execute(sql, p).rowcount == 1 and selected()[index] == 'requested'
        reset(); p = params(); p[flag] = True; p[column] = None
        assert db.execute(sql, p).rowcount == 1 and selected()[index] is None
        reset(); p = params(); p[flag] = True; p[column] = None
        db.execute(f'UPDATE location_records SET {column} = NULL WHERE id=1')
        assert db.execute(sql, p).rowcount == 1 and selected()[index] is None
        reset(); p = params(); p[flag] = True; p[column] = 'requested'
        db.execute(f'UPDATE location_records SET {column} = NULL WHERE id=1')
        assert db.execute(sql, p).rowcount == 0 and selected()[index] is None

    reset(); p = params(); p['writeSelectedWifi'] = True; p['selectedWifiBssid'] = 'chosen-wifi'
    p['writeSelectedCell'] = True; p['selectedCellKey'] = 'chosen-cell'
    db.execute('UPDATE location_records SET selectedBluetoothAddress = ? WHERE id=1', ('concurrent',))
    assert db.execute(sql, p).rowcount == 1
    assert selected() == ('chosen-wifi', 'concurrent', 'chosen-cell')
    for column, newer in (('lat', 12), ('lng', 22), ('placeName', 'concurrent'), ('remark', 'concurrent')):
        reset(); p = params(); db.execute(f'UPDATE location_records SET {column} = ? WHERE id=1', (newer,))
        assert db.execute(sql, p).rowcount == 0
        assert db.execute(f'SELECT {column} FROM location_records WHERE id=1').fetchone()[0] == newer
    reset(); p = params(); db.execute('DELETE FROM location_records WHERE id=1')
    assert db.execute(sql, p).rowcount == 0
print('PASS: actual conditional metadata SQL accepts the matching row and rejects stale/deleted rows')
print('PASS: three synthetic selection fields preserve independent concurrent edits and reject conflicting requested edits')
