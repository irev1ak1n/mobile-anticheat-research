# Aborted baseline run (6 December 2026)

**Not used in any result.** Kept as the evidence of a harness fault.

The harness read each log 1.5 s after pressing Home. When Android had not yet let the app save, `cat`'s
"No such file" message was stored as if it were the log, and the run reported no failure. The harness now waits
for each log and fails when it is missing (commit `41b6d25`). All experiments were repeated as `data/e1`.

Source commit `af209a5` (the detector was still called InputGuard). Android 14 and 15 only: the run was stopped
before Android 16.

Affected sessions:

- api34: `origin_rapidfire-toggle_120hz_1`, `origin_rapidfire-toggle_120hz_2`, `origin_rapidfire-toggle_120hz_3`
- api35: `origin_hardware_idle-none`, `origin_rapidfire-hold_120hz_3`, `origin_rapidfire-toggle_120hz_1`, `origin_rapidfire-toggle_120hz_3`, `origin_rapidfire-toggle_60hz_1`, `perf_burst_1`, `perf_burst_2`, `perf_burst_3`, `perf_memory`
