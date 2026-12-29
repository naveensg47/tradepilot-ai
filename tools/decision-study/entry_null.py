"""Reproducible synthetic checks of the A6 screen. No account data required."""
import random
from entry_evidence import EVALUATE, verdict


def independent(rng, daily, skip):
    """No edge: independent normal returns and random skips."""
    return [(day, rng.gauss(0, 1), rng.random() >= skip, 'SCALP')
            for day in range(60) for _ in range(daily)]


def together(rng, daily, skip):
    """No edge: trades of one day move together and the filter skips whole days."""
    pairs = []
    for day in range(60):
        mood, keep = rng.gauss(0, 1), rng.random() >= skip
        pairs += [(day, .6 * mood + .8 * rng.gauss(0, 1), keep, 'SCALP') for _ in range(daily)]
    return pairs


def skilled(rng, daily, skip):
    """Real edge: half the trades lose and only losses are skipped."""
    pairs = []
    for day in range(60):
        for _ in range(daily):
            loss = rng.random() < .5
            pairs.append((day, -9 if loss else 12, not (loss and rng.random() < 2 * skip), 'SCALP'))
    return pairs


def simulate():
    """Print how often each kind of filter is sent to review. Skilled runs are slower, so fewer."""
    rng = random.Random(319320)
    for kind, n in ((independent, 500), (together, 500), (skilled, 50)):
        for daily, skip in ((1, .3), (2, .2), (4, .5)):
            passed = sum(verdict(kind(rng, daily, skip), [], EVALUATE).startswith('REVIEW ONLY')
                         for _ in range(n))
            print(kind.__name__, daily, skip, passed, '/', n, flush=True)


if __name__ == '__main__':
    simulate()
