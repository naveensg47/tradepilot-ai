"""Reproducible synthetic no-edge check. No account data required."""
import random
from entry_evidence import EVALUATE, verdict


def simulate(n=1000):
    """Use independent normal point returns and random skip decisions."""
    rng = random.Random(319320)
    for daily, skip in ((2, .5), (4, .5), (4, .7)):
        passed = 0
        for _ in range(n):
            pairs = [(day, rng.gauss(0, 1), rng.random() >= skip, 'SCALP')
                     for day in range(60) for _ in range(daily)]
            passed += verdict(pairs, [], EVALUATE).startswith('REVIEW ONLY')
        print(daily, skip, passed, '/', n, flush=True)


if __name__ == '__main__':
    simulate()
