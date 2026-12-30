"""Install a pinned local snapshot, or remove its per-user launchd job."""
import argparse
import os
from pathlib import Path
import plistlib
import shutil
import subprocess
import sys
import tempfile

from maintain import HOME, INTERVAL, connection

LABEL = 'ai.tradepilot.research-maintenance'
DOMAIN = f'gui/{os.getuid()}'
PLIST = Path.home() / 'Library/LaunchAgents' / (LABEL+'.plist')
TOOLS = Path(__file__).resolve().parents[1]
FILES = {
    'input-coverage': 'maintain refresh audit',
    'decision-study': 'countertrend direction_study entry_evidence opportunity_rank accepted matched_entry exit_paths level_accuracy',
    'strategy-evidence': 'forward study',
}


def stage(folder):
    for directory, names in FILES.items():
        (folder/directory).mkdir()
        for name in names.split():
            rel = Path(directory)/(name+'.py')
            shutil.copyfile(TOOLS/rel, folder/rel)
    subprocess.run([sys.executable,'-E','-s','-B','-c','import refresh, maintain'],
                   cwd=folder/'input-coverage', check=True)


def config(env, psql):
    return dict(Label=LABEL, RunAtLoad=True, StartInterval=INTERVAL, ProcessType='Background',
                EnvironmentVariables=dict(PATH=str(Path(psql).parent)+':/usr/bin:/bin'),
                ProgramArguments=[sys.executable,'-E','-s','-B',
                                  str(HOME/'code/input-coverage/maintain.py'),'--run',str(env)])


def install(env):
    connection(env)
    psql = shutil.which('psql')
    if not psql or PLIST.exists() or (HOME/'code').exists():
        raise SystemExit('Check psql and uninstall any existing research agent first.')
    HOME.mkdir(mode=0o700, parents=True, exist_ok=True)
    PLIST.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=HOME) as tmp:
        stage(Path(tmp))
        Path(tmp).rename(HOME/'code')
    try:
        with PLIST.open('xb') as f:
            plistlib.dump(config(env, psql), f)
        subprocess.run(['launchctl','bootstrap',DOMAIN,str(PLIST)],check=True)
    except Exception:
        PLIST.unlink(missing_ok=True)
        shutil.rmtree(HOME/'code')
        raise


def uninstall():
    if not PLIST.exists():
        raise SystemExit('No installed research agent found.')
    job = DOMAIN+'/'+LABEL
    if subprocess.run(['launchctl','print',job], capture_output=True).returncode == 0:
        subprocess.run(['launchctl','bootout',job],check=True)
    PLIST.unlink()
    shutil.rmtree(HOME/'code', ignore_errors=True)


if __name__ == '__main__':
    os.umask(0o077)
    parser = argparse.ArgumentParser(description=__doc__)
    group = parser.add_mutually_exclusive_group(required=True)
    group.add_argument('--install',type=Path,metavar='LOCAL_ENV')
    group.add_argument('--uninstall',action='store_true')
    args = parser.parse_args()
    if args.install:
        install(args.install.resolve(strict=True))
    else:
        uninstall()
