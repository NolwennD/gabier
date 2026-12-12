# The Maven replay does not fail at random on CI

Opened: 12-12-2026 10:04

A red `bin-ci` blocks the merge of a request that did not cause it. Met on 12-12-2026, run 48951136772, attempt 1: four tests of `JdtlsMavenReplayTest` failed, two on the wait for `ServiceReady` (300 s), two with "jdtls is ready but did not import" (`JdtlsSession`). Attempt 2 passed on the same commit, which changed only `ci.yml` and a rule. The cause is not known.

Second time on 12-12-2026, on the release of 0.10.0 (run 49034404515, attempt 1): the same four tests, again two on the wait and two on the import. The caches of the run were all restored.

Done when:
- the resolution says what made each of the two failures, with the evidence (log of the run: `gh run view 48951136772 --attempt 1 --log`, or a reproduction);
- `JdtlsMavenReplayTest` no longer fails for that cause, or, when the cause is outside the repository, the failure names it;
- `bin/ci` passes.
