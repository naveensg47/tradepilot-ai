"""Offline review only. No runtime configuration or execution interfaces."""
import argparse
from collections import defaultdict
import hashlib
import json
import math
from pathlib import Path
import sqlite3
import subprocess
import time

ROLES = ('technical', 'breakout', 'ai', 'veto', 'advisory')
DAY = 86400


def digest(value):
    return hashlib.sha256(json.dumps(value, sort_keys=True, allow_nan=False).encode()).hexdigest()


def plan(symbol, start, days, champion, challenger, target, revision):
    if (start % 300 or days < 7 or champion == challenger or
            champion not in ROLES or
            (challenger not in ROLES and (champion, challenger) != ('technical', 'selector')) or
            not math.isfinite(target) or target <= 0 or not revision.strip()):
        raise ValueError('Invalid study definition')
    return dict(symbol=symbol, start=start, split=start + days * DAY,
                end=start + 2 * days * DAY, champion=champion, challenger=challenger,
                target=target, revision=revision, model=1,
                evaluator=hashlib.sha256(Path(__file__).read_bytes()).hexdigest())


def metrics(pairs):
    total = peak = drawdown = 0
    for normal, stress in pairs:
        if not math.isfinite(normal) or not math.isfinite(stress):
            raise ValueError('Invalid result')
        total += normal
        peak = max(peak, total)
        drawdown = max(drawdown, peak - total)
    return dict(n=len(pairs), points=total, stress=sum(y for x, y in pairs),
                wins=sum(x > 0 for x, y in pairs), drawdown=drawdown)


def frozen_result(p, s, o, pick):
    """Use the historical pick only. Never substitute a current ranking or missing fill."""
    if not pick:
        return None
    if (pick.get('version') != 1 or pick.get('entry') != s['entry']
            or pick.get('regime') != s['regime']
            or pick.get('target') != p['target'] or s.get('target') != p['target']):
        raise ValueError('Selection does not match sealed sample')
    choice, side = pick['choice'], pick['side']
    ranked = pick['ranked']
    top = ranked[0] if ranked and ranked[0]['reason'] == 'ELIGIBLE' else None
    if not top and any(c['reason'] == 'ELIGIBLE' for c in ranked):
        raise ValueError('Inconsistent frozen order')
    expected = top['role'] if top else ('WATCH' if s['watch'] else 'PASS')
    if (choice != expected or side != (top['side'] if top else s['watch'])
            or pick['expires'] != s['entry'] + (900 if choice == 'RECHECK' else 0)):
        raise ValueError('Inconsistent frozen choice')
    if choice in ('WATCH', 'PASS'):
        if top or side not in (-1, 0, 1):
            raise ValueError('Invalid abstention')
        return dict(side=0, net=0, stressed=0)
    if side not in (-1, 1):
        raise ValueError('Missing selected direction')
    if choice == 'RECHECK':
        if s['ai'] != 0 or s['sweep'] != side:
            raise ValueError('Invalid recheck')
        follow = o.get('recheck')
        if not follow or follow['state'] == 'GAP' or not follow.get('result'):
            return None
        result = follow['result']
        if follow['state'] == 'ALIGNED':
            if follow['slots'] not in (1, 2, 3) or result['side'] != side:
                raise ValueError('Invalid delayed entry')
        elif (follow['state'] not in ('INVALIDATED', 'OPPOSED', 'SPENT', 'DECLINED',
                                      'UNREAD', 'PARTIAL')
              or result != dict(side=0, net=0, stressed=0)):
            raise ValueError('Invalid flat recheck')
        return result
    if (choice not in ('SWEEP', 'BREAKOUT') or s[choice.lower()] != side
            or s['ai'] not in (None, side)):
        raise ValueError('Invalid immediate choice')
    result = o.get('technical' if choice == 'SWEEP' else 'breakout')
    if result and result['side'] != side:
        raise ValueError('Inconsistent outcome direction')
    return result


def window(p, rows):
    groups = defaultdict(list)
    missing = defaultdict(int)
    changed = 0
    a, b = p['champion'], p['challenger']
    selector = b == 'selector'
    for row in rows:
        s, o = row[:2]
        if s['version'] != p['model']:
            raise ValueError('Model changed')
        if not o or o['gap']:
            missing['pending' if not o else 'gap'] += 1
            continue

        def add(key, r):
            groups[key].append((r['net'], r['stressed']))

        if selector:
            pick = row[2]
            result = frozen_result(p, s, o, pick)
            if not result or not o.get(a):
                missing['unranked' if not pick else 'unresolvedSelection'] += 1
                continue
            if o[a]['side'] != s['sweep']:
                raise ValueError('Inconsistent benchmark direction')
            o = dict(o, selector=result)
            add('route/' + pick['choice'], result)

        if o[a] is None or o[b] is None:
            missing['unpaired'] += 1
        else:
            for role in (a, b):
                add(role, o[role])
                add(role + '/' + s['regime'], o[role])
            changed += o[a] != o[b]
        if o['ai'] and o['ai']['side']:
            add('directionalAI', o['ai'])
        t = o['technical']
        if not t['side']:
            continue
        add('sweep', t)
        estimate = s['up' if t['side'] > 0 else 'down']
        if estimate is None:
            missing['noEstimate'] += 1
        else:
            add('qualified' if estimate >= p['target'] + s['friction'] else 'below', t)
        if s['ai'] is None:
            add('absent', t)
        elif s['ai'] == 0:
            add('declined', t)
            r = o.get('recheck')
            if r and r.get('result'):
                add('recheck/' + r['state'], r['result'])
                if r['state'] == 'ALIGNED':
                    add('immediateMatched', t)
            else:
                missing['legacyRecheck'] += 1
        elif s['ai'] != t['side']:
            add('opposed', t)
        else:
            add('agreed', t)
    stats = {k: metrics(v) for k, v in groups.items()}
    x, y = (stats.get(role, metrics([])) for role in (a, b))
    eligible = (not missing['gap'] and not missing['pending']
                and (not selector or x['n'] == len(rows))
                and x['n'] >= 100
                and changed >= 30 and y['points'] > max(0, x['points'])
                and y['stress'] > max(0, x['stress']) and y['drawdown'] <= x['drawdown'])
    return dict(rows=len(rows), changed=changed, excluded=dict(missing),
                metrics=stats, eligible=eligible)


def evaluate(p, data):
    entries = [row[0]['entry'] for row in data]
    if entries != list(range(p['start'], p['end'], 300)):
        raise ValueError('Incomplete, duplicate or unordered capture grid')
    first, last = (window(p, subset) for subset in (data[:len(data)//2-12], data[len(data)//2:]))
    # Repeat the gate with non-overlapping one-hour outcomes.
    independent = [window(p, subset) for subset in
                   (data[:len(data)//2-12:12], data[len(data)//2::12])]
    warnings = []
    for key, old in first['metrics'].items():
        new = last['metrics'].get(key)
        if not new or min(old['n'], new['n']) < 30:
            continue
        if new['points']/new['n'] < old['points']/old['n']:
            warnings.append(key)
    ready = first['eligible'] and last['eligible'] and all(
        w['eligible'] for w in independent) and not any(
        k.split('/')[0] == p['challenger'] for k in warnings)
    return dict(evidence=digest(data), validation=first, holdout=last,
                hourly=independent, decliningMean=warnings, recommendation='OWNER_REVIEW' if ready else 'HOLD')


def record(db, key, action, payload, now):
    if action in ('accept', 'reject', 'rollback') and not payload.strip():
        raise ValueError('Owner reference required')
    db.execute('BEGIN IMMEDIATE')
    db.execute('CREATE TABLE IF NOT EXISTS history(id INTEGER PRIMARY KEY, study TEXT, '
               'action TEXT, payload TEXT, ts INTEGER, UNIQUE(study,action))')
    history = list(db.execute('SELECT action,payload,ts FROM history WHERE study=? ORDER BY id', (key,)))
    if action == 'seal':
        if key != digest(payload) or payload['start'] <= now + 300:
            raise ValueError('Seal before capture')
        for (item,) in db.execute("SELECT payload FROM history WHERE action='seal'"):
            prev = json.loads(item)
            if prev['symbol'] == payload['symbol'] and prev['end'] + DAY > payload['start']:
                raise ValueError('Reused data or cooldown')
    else:
        if not history or now < json.loads(history[0][1])['end'] + 3600:
            raise ValueError('Unknown or immature study')
        if now < history[-1][2]:
            raise ValueError('Clock moved backwards')
        if action == 'score' and len(history) == 1:
            p = json.loads(history[0][1])
            if digest(p) != key or p['evaluator'] != hashlib.sha256(Path(__file__).read_bytes()).hexdigest():
                raise ValueError('Seal mismatch')
            payload = evaluate(p, payload)
        elif (action in ('accept', 'reject') and history[-1][0] == 'score'
              and payload.strip() and (action == 'reject' or
              json.loads(history[-1][1])['recommendation'] == 'OWNER_REVIEW')):
            pass
        elif action == 'rollback' and history[-1][0] == 'accept' and payload.strip():
            pass
        else:
            raise ValueError('Invalid transition')
    db.execute('INSERT INTO history(study,action,payload,ts) VALUES(?,?,?,?)',
               (key, action, json.dumps(payload, allow_nan=False), now))
    db.commit()
    return payload


def fetch(symbol, start, end, selector=False):
    columns = 'snapshot,outcome,selection' if selector else 'snapshot,outcome'
    sql = f"""SELECT json_build_array({columns}) FROM forward_evidence
        WHERE symbol=:'symbol' AND entry_at>=to_timestamp(:start)
        AND entry_at<to_timestamp(:end) AND extract(epoch FROM entry_at)=(snapshot->>'entry')::bigint
        ORDER BY entry_at;"""
    result = subprocess.run(['psql', '-XqAt', '-v', 'ON_ERROR_STOP=1', '-v', 'symbol='+symbol,
                             '-v', 'start='+str(int(start)), '-v', 'end='+str(int(end))],
                            input='BEGIN READ ONLY;\n'+sql+'\nCOMMIT;', text=True,
                            capture_output=True, check=True)
    return [json.loads(line) for line in result.stdout.splitlines()]


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('ledger')
    sub = parser.add_subparsers(dest='action', required=True)
    seal = sub.add_parser('seal')
    seal.add_argument('symbol', choices=['BTCUSD', 'XAUTUSD'])
    seal.add_argument('start', type=int)
    seal.add_argument('days', type=int)
    seal.add_argument('champion')
    seal.add_argument('challenger')
    seal.add_argument('target', type=float)
    seal.add_argument('revision')
    sub.add_parser('history')
    for action in ('score', 'accept', 'reject', 'rollback'):
        command = sub.add_parser(action)
        command.add_argument('key')
        if action != 'score':
            command.add_argument('reference')
    args = vars(parser.parse_args())
    action = args.pop('action')
    ledger = args.pop('ledger')
    if action != 'seal' and not Path(ledger).is_file():
        parser.error('Existing ledger required')
    with sqlite3.connect(ledger) as db:
        if action == 'history':
            for row in db.execute('SELECT study,action,ts,payload FROM history ORDER BY id'):
                print(*row)
            return
        if action == 'seal':
            value = plan(**args)
            key = digest(value)
        else:
            key = args['key']
            value = args.get('reference')
            if action == 'score':
                p = json.loads(db.execute("SELECT payload FROM history WHERE study=? AND action='seal'",
                                          (key,)).fetchone()[0])
                if time.time() < p['end'] + 3600:
                    parser.error('Wait until holdout resolves')
                value = fetch(p['symbol'], p['start'], p['end'], p['challenger'] == 'selector')
        print(key, json.dumps(record(db, key, action, value, int(time.time())), indent=2))


if __name__ == '__main__':
    main()
