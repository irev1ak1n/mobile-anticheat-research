# Performance logs taken on a draining battery

Performance runs for Android 14, 15 and 16 from 7 December 2026, source commit `64e8e30`, finished between about
09:42 and 09:55. Windows had entered Modern Standby at 08:47 and reported a critical battery at 10:07; the Android 17
run in the same command then timed out and recorded nothing.

The logs are complete, but the host was probably throttled, so their timings are not used. All four versions were run
again on mains power into `../e1`. The `meta.json` files there list both invocations of `performance`.
