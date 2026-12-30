"""No provider, stored account records, or database required."""
from hashlib import sha256
import json
import unittest

from verify import lesson_ranges, restore, verify


class VerificationTest(unittest.TestCase):
    def setUp(self):
        self.brief = ('- costs\n- what you learned from your last closed trades on BTCUSD:\n'
                      '  - original ⚖\n- what keeps repeating in your closed trades on BTCUSD:\n'
                      '  - pattern\n- lessons you wrote in your review of yesterday:\n'
                      '  - original 漢字\n- unrelated context')
        self.text = "Your limits (from the trader's settings):\n" + self.brief + '\n\nNews'
        self.payload = json.dumps({
            'max_tokens': 80, 'model': 'requested', 'fallbacks': 'default',
            'system': [{'text': 'test', 'cache_control': {'type': 'ephemeral'}}],
            'messages': [{'role': 'user', 'content': self.text}],
            'output_config': {'effort': 'medium', 'format': {'type': 'json_schema',
                               'schema': {'properties': {'decision': {}}}}}
        }, ensure_ascii=False, indent=2)
        candle = '2025-01-01T00:00:00Z'
        self.attempt = dict(lane='standard', started=candle, responseModel='answered',
                            beta='structured-outputs-2025-12-15,server-side-fallback-2026-07-01',
                            body=self.payload)
        self.doc = dict(format=1, endpoint='/v1/messages', anthropicVersion='2026-10-21',
                        symbol='BTCUSD', timeframe='5m', candle=candle, promptVersion='test',
                        judged=True, attempts=[self.attempt])

    def row(self):
        raw = json.dumps(self.doc)
        return dict(envelope=raw, sha256=sha256(raw.encode()).hexdigest(), model='answered',
                    symbol='BTCUSD', timeframe='5m', candle=self.doc['candle'],
                    version='test', brief=self.brief)

    def test_preserve_utf8_and_ordered_lanes(self):
        self.doc['attempts'].insert(0, dict(self.attempt, lane='strong'))
        judged, attempts = restore(self.row())
        self.assertTrue(judged)
        self.assertEqual(len(attempts), 2)
        self.assertEqual(attempts[-1][2], self.payload.encode())
        self.assertEqual(verify([json.dumps(self.row())]),
                         dict(verified=1, attempts=2, lesson_blocks=1))

    def test_lesson_boundaries(self):
        ranges = lesson_ranges(self.text, self.brief)
        self.assertEqual(list(ranges), ['closed', 'patterns', 'daily'])
        start, end = ranges['daily']
        self.assertIn('original 漢字', self.text[start:end])
        self.assertNotIn('unrelated', self.text[start:end])
        self.assertRaises(ValueError, lesson_ranges, self.text*2, self.brief)
        self.assertRaises(ValueError, lesson_ranges, self.text, self.brief+' later')

    def test_wrong_identity_or_checksum(self):
        for k in ('symbol', 'timeframe', 'model', 'version', 'sha256', 'candle'):
            self.assertRaises(ValueError, restore, dict(self.row(), **{k: 'wrong'}))

    def test_unknown_lanes_and_different_prompt(self):
        self.doc['attempts'].append(dict(self.attempt))
        self.assertRaises(ValueError, restore, self.row())
        self.attempt.update(lane='strong', body=self.payload.replace('original', 'changed'))
        self.assertRaises(ValueError, restore, self.row())

    def test_missing_schema_and_private_errors(self):
        self.attempt['body'] = '{"secret": "synthetic"}'
        self.assertEqual(verify([json.dumps(self.row()), '{"envelope":null}', 'secret']),
                         dict(invalid=2, missing=1))

    def test_no_verdict_is_never_lesson_evidence(self):
        self.doc['judged'] = False
        del self.attempt['responseModel']
        self.assertEqual(verify([json.dumps(self.row())]),
                         dict(verified=1, attempts=1, no_verdict=1))
