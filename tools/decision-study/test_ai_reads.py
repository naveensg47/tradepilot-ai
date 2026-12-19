import unittest
from ai_reads import summary


def row(i, strong="NONE", usual="JUDGED", route="OWN", outcome="JUDGED"):
    return (f"INFO AI_READ_V1 id={i:036d} symbol=BTCUSD frame=5m candle=300 route={route} "
            f"strong={strong} strong_ms=0 standard={usual} standard_ms=0 "
            f"outcome={outcome} elapsed_ms={i}")


class ReadEvidenceTest(unittest.TestCase):
    def test_repeated_delivery_fallback_and_two_real_invocations(self):
        first = row(1, strong="AI_ERROR")
        report = summary([first, first, row(2), row(3, route="SETUP")])
        self.assertEqual(report["duplicate_log_lines"], 1)
        own, setup = report["groups"]
        self.assertEqual(own["adapter_attempts"], 3)
        self.assertEqual(own["fallback_judged"], 1)
        self.assertEqual(own["extra_same_candle_decisions"], 1)
        self.assertEqual(own["p95_elapsed_ms"], 2)
        self.assertEqual(setup["extra_same_candle_decisions"], 0)

    def test_unattempted_calls_do_not_bias_latency(self):
        report = summary(["unrelated", "AI_READ_V1 secret",
                          row(1, usual="NONE", outcome="AI_BUDGET_EXHAUSTED")])
        self.assertEqual(report["malformed"], 1)
        self.assertNotIn("secret", str(report))
        self.assertIsNone(report["groups"][0]["p95_elapsed_ms"])
        self.assertEqual(report["groups"][0]["adapter_attempts"], 0)




class TimingTest(unittest.TestCase):
    def test_split_without_double_counting(self):
        a = row(11, strong="AI_ERROR").replace("strong_ms=0", "strong_ms=8")
        b = row(4).replace("standard_ms=0", "standard_ms=5")
        c = row(9).replace("candle=300", "candle=600")
        d = row(10, usual="NONE")
        costs = summary([a, b, c, a, d])["groups"][0]["timing"]
        self.assertEqual(costs, summary([c, b, a])["groups"][0]["timing"])
        self.assertEqual(costs["repeated_fallback"]["elapsed_outside_adapters_ms"], 3)
        self.assertEqual(costs["repeated_single"]["inconsistent_clocks"], 1)
        self.assertEqual(costs["unique_single"]["judged"], 1)
        self.assertEqual(sum(v["elapsed_ms"] for v in costs.values()), 24)


if __name__ == "__main__":
    unittest.main()
