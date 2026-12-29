"""Offline route-library checks: real DAO SQL on synthetic SQLite rows, not Room/Compose."""
import re
import sqlite3
import unittest
from pathlib import Path
from xml.etree import ElementTree

ROOT = Path(__file__).resolve().parents[1]
DAO = ROOT / 'core-data/src/main/java/com/vincenthzr/locationspoofer/data/db/SavedRouteDao.kt'
RES = ROOT / 'app-ui/src/main/res'


class SavedRouteTest(unittest.TestCase):
    def setUp(self):
        query = re.search(r'@Query\("([^"]+)"\)\s+suspend fun deleteSavedRouteById\(',
                          DAO.read_text(encoding='utf-8'))
        self.assertIsNotNone(query, 'Check the Room delete query and the offline test extractor')
        self.delete = query.group(1)
        self.db = sqlite3.connect(':memory:')
        self.addCleanup(self.db.close)
        self.db.executescript('''
            CREATE TABLE saved_routes(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL,
                                      pointsJson TEXT NOT NULL, timestamp INTEGER NOT NULL);
            INSERT INTO saved_routes VALUES (1, 'A', '[]', 100), (2, 'A', '[]', 200), (3, 'B', '[]', 300);
        ''')

    def test_selected_older_duplicate_only(self):
        self.assertEqual(self.db.execute(self.delete, {'id': 1}).rowcount, 1)
        rows = self.db.execute('SELECT id, name FROM saved_routes ORDER BY id').fetchall()
        self.assertEqual(rows, [(2, 'A'), (3, 'B')])

    def test_stale_id_does_not_delete_replacement(self):
        self.db.execute('DELETE FROM saved_routes WHERE id = 2')
        self.db.execute("INSERT INTO saved_routes(name, pointsJson, timestamp) VALUES ('A', '[]', 400)")
        self.assertEqual(self.db.execute(self.delete, {'id': 2}).rowcount, 0)
        self.assertEqual(self.db.execute('SELECT COUNT(*) FROM saved_routes').fetchone(), (3,))

    def test_draft_replacement_translations(self):
        for locale in ('values', 'values-zh', 'values-ar'):
            resources = ElementTree.parse(RES / locale / 'strings.xml')
            for key in ('replace_route_draft', 'replace_route_action', 'replace_route_text',
                        'route_load_busy', 'route_load_invalid', 'route_load_changed'):
                with self.subTest(locale=locale, key=key):
                    text = resources.findtext(f"string[@name='{key}']")
                    self.assertTrue(text)
                    args = ['%1$d', '%2$s'] if key == 'replace_route_text' else []
                    self.assertCountEqual(re.findall(r'%\d+\$[ds]', text), args)

    def test_confirmation_translations(self):
        expected = {'label': ['%1$s', '%2$d'], 'delete_action': ['%1$s'],
                    'delete_message': ['%1$d'], 'delete_failed': []}
        for locale in ('values', 'values-zh', 'values-ar'):
            resources = ElementTree.parse(RES / locale / 'strings.xml')
            for key, args in expected.items():
                with self.subTest(locale=locale, key=key):
                    text = resources.findtext(f"string[@name='saved_route_{key}']")
                    self.assertTrue(text)
                    self.assertCountEqual(re.findall(r'%\d+\$[ds]', text), args)


if __name__ == '__main__':
    unittest.main()
