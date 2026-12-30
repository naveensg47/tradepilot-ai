"""ADR 0177 B3. A completed Gold hour tests and reclaims the prior average."""
import math
from direction_study import HOUR, run


def pullback(t, bars, side):
    """Freeze the level before the test hour so the pullback cannot move its own reference."""
    start = t - HOUR
    previous = [bars[start - HOUR * i - 300][3] for i in range(20)]
    level = math.fsum(previous) / len(previous)
    hour = [bars[k] for k in range(start, t, 300)]
    touched = min(b[2] for b in hour) <= level <= max(b[1] for b in hour)
    aligned = all(side * (price - level) > 0 for price in (previous[0], hour[-1][3]))
    return touched and aligned, (None,)


if __name__ == '__main__':
    run(pullback, ['XAUTUSD'])
