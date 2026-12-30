import fcntl
import json
from pathlib import Path
import plistlib
import subprocess
import tempfile
import unittest
from unittest.mock import patch

import agent
import maintain as m


class MonitorTests(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.env = self.root/'config'
        self.env.write_text('DB_URL=jdbc:postgresql://localhost:5432/sample\nDB_USERNAME=test\n'
                            'DB_PASSWORD=private-fixture\nAI_KEY=unused\n')
        for name, value in [('HOME', self.root),('STATUS',self.root/'status.json')]:
            change = patch.object(m,name,value)
            change.start()
            self.addCleanup(change.stop)

    def test_credentials_and_loopback(self):
        env = m.connection(self.env)
        self.assertNotIn('AI_KEY',env)
        self.assertEqual(env['PGDATABASE'],'sample')
        for host in ('remote.example','localhost@remote.example','user@localhost','localhost?options=x'):
            self.env.write_text(f'DB_URL=jdbc:postgresql://{host}/sample\n')
            with self.assertRaises(ValueError):
                m.connection(self.env)

    def test_snapshot_and_schedule(self):
        folder = self.root/'code'
        folder.mkdir()
        agent.stage(folder)
        job = agent.config(self.env,'/usr/bin/psql')
        self.assertEqual(job['StartInterval'],300)
        self.assertTrue(job['RunAtLoad'])
        self.assertNotIn(b'private-fixture',plistlib.dumps(job))

    def test_no_overlap(self):
        with (self.root/'run.lock').open('a') as f, patch.object(m,'repair') as repair:
            fcntl.flock(f, fcntl.LOCK_EX)
            self.assertEqual(m.tick(self.env),3)
            repair.assert_not_called()

    def test_failure_redaction_recovery_and_stale(self):
        self.assertEqual(m.status(0)['state'],'STALE')
        with patch.object(m.time,'time',return_value=1000), patch.object(m,'notify') as notify, \
             patch.object(m,'repair',side_effect=[ValueError('secret'),dict(state='GAPS'),
                           subprocess.TimeoutExpired('secret',230),dict(state='OK')]):
            self.assertEqual(m.tick(self.env),2)
            self.assertNotIn('secret',m.STATUS.read_text())
            notify.assert_not_called()
            self.assertEqual(m.tick(self.env),2)
            self.assertEqual(m.tick(self.env),2)
            self.assertEqual(notify.call_count,1)
            self.assertEqual(m.tick(self.env),0)
            self.assertEqual(notify.call_count,2)
            self.assertEqual(m.status(1001)['state'],'OK')
            self.assertEqual(m.status(1661)['state'],'STALE')

    def test_worker_protocol(self):
        with patch.object(m.time,'time',return_value=300), patch.object(m.subprocess,'run') as run:
            data = dict(inserted=2, checked=290, missing={str(i):0 for i in range(6)})
            run.return_value = subprocess.CompletedProcess([],0,json.dumps(data))
            self.assertEqual(m.repair(self.env)['state'],'OK')
            data['missing']['0']=1
            run.return_value.stdout=json.dumps(data)
            with self.assertRaises(ValueError):
                m.repair(self.env)
            run.return_value.returncode=2
            self.assertEqual(m.repair(self.env)['state'],'GAPS')
