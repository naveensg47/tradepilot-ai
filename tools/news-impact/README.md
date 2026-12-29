# Past effect of US news

Makes the two files behind Autopilot › News (ADR-0167): how far bitcoin and gold moved after each US
release since January 2024.

- `releases.csv`: when each release came out (UTC) and its kind, as in `NewsKind`. Dates are from BLS,
  BEA, the Census Bureau, the Federal Reserve and ALFRED; ISM, consumer confidence and consumer
  sentiment follow their publishing rule (first and third working day, last Tuesday, second Friday).
- `measure.py`: downloads one-minute prices and writes `news-impact.csv` and
  `news-impact-normal.csv` into the backend's `context` module.

To add newer releases, append them to `releases.csv` and run:

```sh
python3 -m pip install numpy
python3 tools/news-impact/measure.py /tmp/news-prices
```

About 130 MB of prices from Binance's public archive, no key. Gold is PAXG, a token backed by one
ounce of gold, because Delta's own gold prices do not go back three years.
