from decimal import Decimal as D
import unittest
from roles import advised, summary


class RoleTests(unittest.TestCase):
    def test_next_open_and_stop_priority_both_sides(self):
        for d in (1, -1):
            plan = dict(trigger_price=100+d, price_at_arming=100, lifetime=601,
                        stop_price=100-4*d, target1_price=100+6*d)
            path = [(100, 102, 98, 100+d), (100+2*d, 108, 92, 100)]
            self.assertEqual(advised(plan, path, d, 0, 3, D('.5')), ('armed', D('-6.5')))
            plan['lifetime'] = 300
            self.assertEqual(advised(plan, path, d, 0, 3, D('.5')), ('unfilled', 0))

    def test_gap_and_invalidation(self):
        plan = dict(trigger_price=101, price_at_arming=100, lifetime=1000,
                    stop_price=96, target1_price=106)
        path = [(100, 107, 98, 102), (102, 104, 100, 101)]
        self.assertEqual(advised(plan, path, 1, 1, 2, 0), ('invalidated', 0))
        direct = dict(trigger_price=None, stop=96, target=106)
        self.assertEqual(advised(direct, path, 1, 1, 2, 1), ('direct', 5))
        path = [(100, 102, 98, 101), (93, 94, 90, 91)]
        self.assertEqual(advised(direct, path, 1, 1, 2, 1), ('direct', -8))
        self.assertEqual(advised(plan, path, 1, 1, 2, 1), ('gap', 0))

    def test_no_coverage(self):
        with self.assertRaises(ValueError):
            summary([])
