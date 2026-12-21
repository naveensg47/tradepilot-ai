import unittest
from unittest.mock import patch

from availability import evaluate, report
from test_selector import sample


def case(t=0):
    s, o, pick = sample(t)
    return dict(entry=t, snapshot=s, outcome=o, selection=pick,
                bars=12, open=500, high=701, low=300, source='other')


class Availability(unittest.TestCase):
    def test_target_cost_and_direction(self):
        r = case()
        r['snapshot']['breakout'] = -1
        r['selection'] = None
        r['snapshot']['down'] = 200
        data = report([r], 0, 300)
        self.assertEqual(data['movement']['sweep']['net'], 1)
        self.assertEqual(data['movement']['sweep']['stressed'], 0)
        self.assertEqual(data['movement']['breakout/shortfall']['net'], 0)
        self.assertEqual(data['coverage']['unranked'], 1)
        altered = report([r], 0, 300, 199, 0)
        self.assertEqual(altered['movement']['breakout']['net'], 1)
        self.assertEqual(data['comparisons'], altered['comparisons'])

    def test_absence_decline_and_incomplete_path(self):
        missing, decline = case(), case(300)
        missing['snapshot']['ai'] = None
        missing['outcome']['ai'] = None
        missing['source'] = 'http400'
        decline['snapshot']['ai'] = 0
        decline["selection"] = None
        decline['outcome']['ai'] = dict(side=0,net=0,stressed=0)
        decline['bars'] = 11
        data = report([missing,decline],0,900)
        self.assertEqual(data['coverage']['missing'],1)
        self.assertEqual(data['coverage']['incompletePath'],1)
        self.assertEqual(data['absentBenchmark']['missing/http400']['n'],1)
        self.assertEqual(data['comparisons']['judged']['alternative']['points'],0)
        self.assertEqual(data['comparisons']['decline']['sweep']['n'],1)
        self.assertNotIn('directionalAI',data['movement'])

    def test_invalid_evidence(self):
        with self.assertRaises(ValueError):
            report([case(),case()],0,600)
        for target,cost in [(float('nan'),0),(0,0),(10,-1)]:
            with self.assertRaises(ValueError):
                report([],0,300,target,cost)

    @patch('availability.fetch')
    def test_scheduled_hourly_grid_and_embargo(self, fetch):
        fetch.return_value=[case(t) for t in [300,3600,7200,10800,11100,14400]]
        data=evaluate('BTCUSD',21600,2)
        a,b=data['windows'].values()
        self.assertEqual(a['coverage']['captured'],2)
        self.assertEqual(a['hourly']['coverage']['missing'],1)
        self.assertEqual(b['hourly']['coverage']['captured'],2)
        self.assertEqual(b['coverage']['captured'],3)
        self.assertEqual(data['status'],'HOLD')
        self.assertIn(['windowHoursNeeded',166],data['shortfalls'])
