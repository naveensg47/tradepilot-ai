"""Run from the repository root with the review tools present."""
from pathlib import Path
import statistics
import sys
import time

sys.path.insert(0, str(Path('tools/forward-review').resolve()))
from test_review import grid, P
from review import digest, evaluate

data = grid()
expected = digest(evaluate(P, data))
elapsed = []
for _ in range(100):
    start = time.perf_counter()
    actual = digest(evaluate(P, data))
    elapsed.append(1000 * (time.perf_counter() - start))
    if expected != actual:
        raise RuntimeError('Unstable results')
print(f'{len(data)} rows x {len(elapsed)}, median {statistics.median(elapsed):.1f} ms, '
      f'p95 {sorted(elapsed)[94]:.1f} ms, max {max(elapsed):.1f} ms')
