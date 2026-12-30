import unittest
from rejection import audit, category


class Rejections(unittest.TestCase):
    def setUp(self):
        self.row = dict(model=True, judged=True, trade=False, direction=None, gate='NO_SETUP',
                        proposed=False, armed=False, outcome='SKIPPED', mentions=[])

    def test_wait_is_not_decline(self):
        self.assertEqual(category(self.row), 'decline')
        for key in ('proposed', 'armed'):
            self.assertEqual(category(dict(self.row, **{key: True})), 'waiting')

    def test_unknown_and_infrastructure(self):
        r = dict(self.row, trade=None, judged=False)
        self.assertEqual(category(r), 'unknown verdict')
        self.assertEqual(category(dict(r, gate='AI_UNAVAILABLE')), 'unavailable')
        self.assertEqual(category(dict(r, model=False)), 'no recorded AI')

    def test_mentions_never_change_categories(self):
        r = dict(self.row, mentions=['extension','location'])
        counts = audit([r, self.row, dict(r, trade=True, direction='LONG', gate='LOW_CONVICTION')])
        self.assertEqual(counts['downstream'], {'LOW_CONVICTION':1})
        self.assertEqual(sum(counts['categories'].values()), 3)
        self.assertEqual(counts['decline_mentions']['location'], 1)
