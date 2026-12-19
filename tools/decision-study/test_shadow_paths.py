import unittest
from shadow_paths import summarize


class ShadowTest(unittest.TestCase):
    def test_denominator(self):
        prefix = "SHADOW,X,oct,1,arm,STOP,"
        rows = [prefix + s for s in ("-1,2,miss,true,-1,-1", "-1,3,4,false,2,1",
                                     "-1,miss,2,true,2,3", "-1,3,2,false,2,cut")]
        total, stops = summarize(rows)
        self.assertEqual(total[5:12], (4, 1, 3, 1, 1, 2, 1))
        self.assertEqual(total[12:], (-1, 1.6666667, 2, .6666667, 1, 1))
        self.assertEqual(total[5:], stops[5:])

    def test_no_evidence(self):
        with self.assertRaises(ValueError):
            list(summarize([]))
        row = next(summarize(["SHADOW,X,oct,1,arm,TIME,1,cut,cut,false,1,cut"]))
        self.assertEqual(row[12:], ("",) * 6)
