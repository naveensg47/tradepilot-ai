"""C3. Attribute costs on unchanged C2 entries and price only recorded levels."""
from collections import defaultdict
import json
import math
from statistics import fmean, median

from entry_evidence import costs
from structure_review import START, END, category, history, records, replay


def quote(symbol, price, level, side, limit=False):
    """Conditional net room from the decision close, before time-dependent funding."""
    if side not in (-1, 1) or any(type(p) not in (int, float) or
                                 not math.isfinite(p) or p <= 0 for p in (price, level)):
        return None
    distance = side * (level-price)
    if distance <= 0:
        return None
    maker, taker, loss, _ = costs(symbol, 1)
    fill = price + side * loss
    exit_price = level if limit else level - side * loss
    fees = fill * taker + exit_price * (maker if limit else taker)
    return distance, distance - loss * (1 if limit else 2) - fees


def room_summary(values):
    """Unknown price, direction and wrong-side levels cannot count as uneconomic entries."""
    valid = [value for value in values if value is not None]
    report = dict(total=len(values), usable=len(valid), missing=len(values)-len(valid))
    if valid:
        report.update(nonpositive=sum(net <= 0 for _, net in valid),
                      median_distance=median(d for d, _ in valid),
                      median_net=median(n for _, n in valid),
                      median_cost_share=median((d-n)/d for d, n in valid))
    return report


def attribution(paths):
    """Reconcile gross price movement with simulated net, without double-charging costs."""
    values = []
    for row, (_, (side, _)), path, (net, fees, paid, _, _) in paths:
        if category(row) != 'decline':
            continue
        gross = side * (path[-1][3] - path[0][0])
        friction = 2 * costs(row['symbol'], 1)[2]
        if not math.isclose(gross - friction - fees - paid, net, abs_tol=1e-7):
            raise ValueError('unreconciled C2 path')
        values.append((gross, friction, fees, paid, net))
    result = dict(count=len(values))
    if values:
        result['gross_to_loss'] = sum(gross > 0 >= net for gross, _, _, _, net in values)
        result['means'] = dict(zip(('gross','spread_slip','fees','funding','net'),
                                   map(fmean, zip(*values))))
    return result


def audit(symbol, rows, bars, rates):
    """Keep rule-blocked setups, explicit model targets and C2 paths separate."""
    paths, _ = replay(symbol, rows, bars, rates)
    quotes = defaultdict(list)
    for row in rows:
        side = {'LONG':1, 'SHORT':-1}
        if category(row) == 'no recorded AI' and row['risk_detail'] == 'nearby level':
            quotes['engine_level'].append(quote(symbol, row['price'], row['setup_target'],
                                                side.get(row['setup_direction'])))
        if row['trade'] is True:
            quotes['model_target'].append(quote(symbol, row['price'], row['target'],
                                                side.get(row['direction']), limit=True))
    for row, (_, (side, _)), _, _ in paths:
        level = row['above' if side > 0 else 'below']
        key = 'decline_level' if category(row) == 'decline' else 'other_level'
        quotes[key].append(quote(symbol, row['price'], level, side))
    return dict(paths=attribution(paths), room={k:room_summary(v) for k,v in quotes.items()})


if __name__ == '__main__':
    reads, _ = records()
    for market in ('BTCUSD','XAUTUSD'):
        print(market, json.dumps(audit(market, reads[market], *history(market, START, END))))
