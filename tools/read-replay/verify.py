"""ADR 0185. Private offline verification only. No network client or payload output."""
from collections import Counter
from datetime import datetime
from hashlib import sha256
import json
import re
import sys


def require(condition):
    if not condition:
        raise ValueError('unverified capture')


def timestamp(text):
    result = datetime.fromisoformat(text.replace('Z', '+00:00'))
    require(result.tzinfo is not None)
    return result


def lesson_ranges(text, brief):
    """Locate original rendered evidence only. Do not consult later review tables.

    Return Unicode offsets into the original user message. Reject ambiguous blocks
    for later study, even when the full request can be restored exactly.
    """
    if not brief or not brief.strip():
        return {}
    section = brief.strip()
    prefix = "Your limits (from the trader's settings):\n"
    marker = prefix + section + '\n\n'
    require(text.count(marker) == 1)
    start = text.index(marker) + len(prefix)
    headers = {
        'closed': '- what you learned from your last closed trades on ',
        'patterns': '- what keeps repeating in your closed trades on ',
        'daily': '- lessons you wrote in your review of ',
    }
    ranges = {}
    for kind, header in headers.items():
        if header not in section:
            continue
        require(section.count(header) == 1)
        block = re.search('^' + re.escape(header) + r'[^\n]+:\n(?:  - [^\n]+(?:\n|$))+',
                          section, re.MULTILINE)
        require(block is not None)
        require(not section[block.end():] or section[block.end():].startswith('- '))
        ranges[kind] = (start + block.start(), start + block.end())
    return ranges


def restore(row):
    """Return byte-exact local request bodies and only inference-specific headers."""
    raw = row['envelope'].encode('utf-8')
    require(sha256(raw).hexdigest() == row['sha256'])
    doc = json.loads(raw)
    require(doc['format'] == 1 and doc['endpoint'] == '/v1/messages')
    require(doc['anthropicVersion'] == '2026-10-21')
    require(doc['symbol'] == row['symbol'] and doc['timeframe'] == row['timeframe'])
    require(timestamp(doc['candle']) == timestamp(row['candle']))
    require(doc['promptVersion'] == row['version'] and bool(row['version']))
    attempts = doc['attempts']
    lanes = [a['lane'] for a in attempts]
    require(lanes in (['standard'], ['strong'], ['strong', 'standard']))
    require(type(doc['judged']) is bool)
    if doc['judged']:
        require(row['model'] and attempts[-1]['responseModel'] == row['model'])
    requests = []
    original = None
    for attempt in attempts:
        timestamp(attempt['started'])
        require(attempt['beta'] == 'structured-outputs-2025-12-15,server-side-fallback-2026-07-01')
        payload = attempt['body'].encode('utf-8')
        body = json.loads(payload)
        require(body['model'] and body['max_tokens'] > 0 and body['fallbacks'] == 'default')
        output = body['output_config']
        require(output['effort'] and output['format']['type'] == 'json_schema')
        require(output['format']['schema']['properties'])
        require(len(body['system']) == 1 and body['system'][0]['text'])
        message, = body['messages']
        require(message['role'] == 'user' and isinstance(message['content'], str) and message['content'])
        prompts = body['system'][0]['text'], message['content']
        require(original is None or prompts == original)
        original = prompts
        headers = {'anthropic-version': doc['anthropicVersion'], 'anthropic-beta': attempt['beta'],
                   'content-type': 'application/json'}
        requests.append((doc['endpoint'], headers, payload))
    return doc['judged'], requests


def verify(lines):
    counts = Counter()
    for line in lines:
        try:
            row = json.loads(line)
            if row['envelope'] is None:
                counts['missing'] += 1
                continue
            judged, requests = restore(row)
            counts['verified'] += 1
            counts['attempts'] += len(requests)
            if not judged:
                counts['no_verdict'] += 1
                continue
            text = json.loads(requests[-1][2])['messages'][0]['content']
            try:
                ranges = lesson_ranges(text, row['brief'])
                counts['lesson_blocks' if ranges else 'no_lessons'] += 1
            except ValueError:
                counts['ambiguous_lessons'] += 1
        except (KeyError, ValueError, TypeError, IndexError, AttributeError, OverflowError, RecursionError):
            counts['invalid'] += 1
    return counts


if __name__ == '__main__':
    counts = verify(sys.stdin)
    print(json.dumps(counts, sort_keys=True))
    sys.exit(1 if counts['invalid'] or not counts['verified'] else 0)
