import unittest
import structure_review as s


class Structure(unittest.TestCase):
    def setUp(self):
        self.r = dict(boundary=s.START, seconds=300, decided=s.START+2, model=True,
                      price=3000, gate='NO_SETUP', local_structure='UP', higher_structure='UP',
                      trade=False, direction=None, armed=False, proposed=False)
        self.bars = {s.START-i*s.DAY-300:(2900,)*4 for i in range(50)}
        self.bars[s.START-300] = (3000,)*4
        self.bars.update({s.START+i*300:(3000,3002,2998,3001) for i in range(1,12)})

    def test_no_substitution_for_opposing_first_read(self):
        later = dict(self.r, boundary=s.START+300, decided=s.START+307)
        paths, excluded = s.replay('XAUTUSD', [later, dict(self.r, higher_structure='DOWN')], self.bars, {})
        self.assertFalse(paths)
        self.assertEqual(excluded['opposed'], 1)

    def test_no_partial_or_mismatched_paths(self):
        self.assertFalse(s.replay('XAUTUSD', [dict(self.r, price=3001)], self.bars, {})[0])
        del self.bars[s.START+600]
        self.assertFalse(s.replay('XAUTUSD', [self.r], self.bars, {})[0])

    def test_reject_late_and_last_close(self):
        self.assertFalse(s.first_reads([dict(self.r, decided=s.START+300)]))
        r = dict(self.r, boundary=s.START+3300, decided=s.START+3305)
        self.assertEqual(s.replay('XAUTUSD', [r], self.bars, {})[1]['no entry left'], 1)

    def test_degenerate_control(self):
        result = s.review('XAUTUSD', [self.r], self.bars, {})
        self.assertEqual(result['selected_without_alternatives'], 1)
        self.assertEqual(result['excess'], 0)
        self.assertNotIn('lead', result)
