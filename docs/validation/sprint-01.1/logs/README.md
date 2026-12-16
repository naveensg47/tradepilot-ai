# Execution log inventory

[Evidence index](../README.md) · [Diagnostic dispositions](../results/diagnostics.csv)

Each file contains selected lines from one captured run in their original order. The extracts retain task outcomes, assertion names and totals where emitted. Paths, local machine identifiers, environment output, request and response bodies, application traces, stack traces, and build asset lists were excluded. The original logs were kept local. Baseline and intermediate backend counts were recorded from XML at run time. Only the final expanded backend XML was still available for a per-test export. The frontend runner emitted summary counts for successful runs.

| Extract | Scope | Outcome |
|---|---|---|
| [be](be.txt) | Clean backend baseline | Passed, 837 tests recorded at the time |
| [fe](fe.txt) | Frontend baseline | Passed, 220 tests |
| [focus](focus.txt) | Migration, good day, opening and swing fixtures | Passed |
| [probes](probes.txt) | Risk gate probes | Failed, two safety expectations and an incomplete fixture |
| [cross](cross.txt) | Cross-feature gate and manager checks | Passed after correcting the fixture |
| [fe2](fe2.txt) | Expanded frontend checks | Passed, 222 tests |
| [fmt](fmt.txt) | Java formatting | Passed |
| [final](final.txt) | Intermediate combined backend | Passed, 851 tests recorded at the time |
| [extra](extra.txt) | Session calendar and historical review probes | Failed, one safety expectation and one calendar expectation |
| [extra2](extra2.txt) | Caption, calendar and replay checks | Failed caption probe, corrected calendar expectation passed |
| [httpprobe](httpprobe.txt) | HTTP decode race | Failed stale-response probe |
| [finish](finish.txt) | Final expanded backend | Passed, 857 tests |
| [fe3](fe3.txt) | Final expanded frontend | Passed, 222 tests |
