"""User-local research maintenance. Never start the application or load trading keys."""
import argparse
import fcntl
import json
import os
from pathlib import Path
import subprocess
import sys
import time
from urllib.parse import urlsplit

HOME = Path.home() / 'Library/Application Support/TradePilot/Research'
STATUS = HOME / 'status.json'
INTERVAL = 300


def connection(path):
    values = {}
    with path.open() as stream:
        for line in stream:
            name, _, value = line.rstrip('\r\n').partition('=')
            if name in ('DB_URL', 'DB_USERNAME', 'DB_PASSWORD'):
                values[name] = value
    url = urlsplit(values['DB_URL'].removeprefix('jdbc:'))
    if (url.scheme != 'postgresql' or url.hostname not in ('localhost', '127.0.0.1', '::1')
            or url.netloc.count('@') or url.query or url.fragment or not url.path[1:]
            or any(c in url.path[1:] for c in '/= %')):
        raise ValueError('Expected a plain local PostgreSQL URL')
    return dict(PGHOST=url.hostname, PGPORT=str(url.port or 5432), PGDATABASE=url.path[1:],
                PGUSER=values['DB_USERNAME'], PGPASSWORD=values['DB_PASSWORD'],
                PGCONNECT_TIMEOUT='5', PATH=os.environ['PATH'], HOME=str(Path.home()))


def repair(path):
    worker = Path(__file__).with_name('refresh.py')
    result = subprocess.run([sys.executable, '-E', '-s', '-B', str(worker), '--apply', '--json'],
                            env=connection(path), capture_output=True, text=True, timeout=230)
    if result.returncode not in (0, 2):
        return dict(state='ERROR')
    report = json.loads(result.stdout)
    missing = report['missing']
    if (not isinstance(missing, dict) or len(missing) != 6
            or any(type(n) is not int or n < 0 for n in missing.values())
            or bool(sum(missing.values())) != bool(result.returncode)
            or type(report['inserted']) is not int or type(report['checked']) is not int
            or not 0 <= time.time()-report['checked'] <= 240):
        raise ValueError('Invalid coverage report')
    return dict(state='GAPS' if result.returncode else 'OK', checked=report['checked'],
                inserted=report['inserted'], missing=missing)


def read_status():
    try:
        data = json.loads(STATUS.read_text())
        if (isinstance(data, dict) and data.get('state') in ('OK','GAPS','ERROR')
                and type(data.get('finished')) is int and type(data.get('failures')) is int):
            return data
    except (OSError, ValueError):
        pass
    return {}


def status(now):
    data = read_status()
    if not data or not 0 <= now-data['finished'] <= 2*INTERVAL+60:
        return dict(data, state='STALE')
    return data


def notify(message):
    # Only fixed messages, no credentials, query output or exception text.
    try:
        subprocess.run(['/usr/bin/osascript','-e',
                        f'display notification "{message}" with title "TradePilot research"'],
                       timeout=10, capture_output=True, check=True)
        return True
    except (OSError, subprocess.SubprocessError):
        return False


def tick(path):
    HOME.mkdir(mode=0o700, parents=True, exist_ok=True)
    with (HOME/'run.lock').open('a') as lock:
        try:
            fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except BlockingIOError:
            return 3
        previous = read_status()
        try:
            data = repair(path)
        except (OSError, ValueError, KeyError, IndexError, TypeError, subprocess.SubprocessError):
            data = dict(state='ERROR')
        now = int(time.time())
        ok = data['state']=='OK'
        failures = 0 if ok else previous.get('failures', 0)+1
        data.update(finished=now, failures=failures,
                    last_success=now if ok else previous.get('last_success'))
        pending = HOME/'status.tmp'
        pending.write_text(json.dumps(data, sort_keys=True)+'\n')
        pending.replace(STATUS)
        if failures == 2 or failures and failures % 72 == 0:
            notify('Research history needs attention. Check the local maintenance status.')
        elif ok and previous.get('failures',0) >= 2:
            notify('Research history coverage has recovered.')
        return 0 if ok else 2


if __name__ == '__main__':
    os.umask(0o077)
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--run', type=Path, metavar='LOCAL_ENV')
    args = parser.parse_args()
    if args.run:
        raise SystemExit(tick(args.run))
    current = status(int(time.time()))
    print(json.dumps(current, indent=2))
    raise SystemExit(0 if current['state']=='OK' else 2)
