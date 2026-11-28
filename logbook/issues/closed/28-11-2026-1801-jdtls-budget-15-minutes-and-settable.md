# The jdtls budget is 15 minutes and can be set

Opened: 28-11-2026 18:01

Real bug met while using gabier on theano: jdtls imports the project for longer than 5 minutes, so the start fails with
`Timed out after 300.0 seconds`. An agent can use gabier on a project whose import is slow, and the user can raise the
budget without a rebuild.

Done when:
- [x] The default budget of a start and of a request (`ProjectServer.TIMEOUT`) is 15 minutes, and the daemon gives that
      budget to jdtls (`JdtlsSettings.of`), proven by a test.
- [x] An environment variable of the daemon, `GABIER_START_TIMEOUT`, in minutes, sets it, read like `GABIER_IDLE_TIMEOUT`
      (`Main`); a value that is not valid is refused with `usage-error` (`UsageException`), each case tested.
- [x] The default timeout of `gabier start --wait` is checked against the new budget and kept coherent with it; the
      decision is written in the resolution.
- [x] `docs/daemon.md` and the helps that name the old budget stay true.

Found while reading the open issue `25-11-2026-2136` (same constant): its second point is done by this one.

## Resolution

Fixed in `a7288e8` (PR 68, check `bin-ci` green). `ProjectServer.TIMEOUT` is 15 minutes; `Main.startTimeout` reads
`GABIER_START_TIMEOUT` (whole minutes, at least 1, `usage-error` otherwise) with the same parser as `GABIER_IDLE_TIMEOUT`
(`wholeMinutes`), and `ProjectServer.jdtls` takes the budget and gives it to `JdtlsSettings.of`. 0 is refused, unlike the
idle timeout, because it would mean no budget.

- **Checked**: `bin/ci` of the worker, exit 0: format, build, test, native and jdtls passed; `release-install` and
  `release-notes` skipped (no changed file reaches them). An earlier full run failed on `WaitingCallsTest` (it pinned 660 s),
  fixed. Proofs: `ProjectServerTest.OfJdtls` (the default, and a real launcher script that sleeps with a 3 s budget),
  `MainTest.StartTimeout` (default, 40, 1, and ten invalid values through `run()` and `Main.startTimeout`),
  `StartingJdtlsTest.waitsByDefaultAsLongAsTheDaemonGivesJdtlsToStart`.
- **`gabier start --wait`** (decision asked by the third point): its default (`Start.DEFAULT_TIMEOUT`) is 15 minutes, equal
  to the daemon's, with no margin, as the old 5/5 pair. It does not follow `GABIER_START_TIMEOUT`: with a larger value it
  ends with `jdtls-start-timeout` and jdtls keeps starting, as the help already says. The cli's clock starts before the daemon's,
  so `jdtls-start-timeout` (with the last state of jdtls) can come just before the daemon's `jdtls-start-failed`.
- **Beyond the points, confirmed by the review**: `Pacing.BOUND` (the `daemon-timeout` of `gabier mcp`) goes from 11 to 31
  minutes, above 15 + 15 minutes + 20 s, or it would give up before the daemon's own refusal. It stays fixed; it does not
  follow the variable (`docs/commands/mcp.md`). Pages and helps updated: `docs/daemon.md`, `Operations`, `Mcp`,
  `mcp-instructions.md`, the skill `verify`.
- **Review** (once, neutral): no blocking finding. Suggestions: no test shows that a valid `GABIER_START_TIMEOUT` reaches
  `ProjectServer.jdtls` through `Main`, and one test asserts the constant only: opened on hold as
  `28-11-2026-2202-start-timeout-wiring-is-tested.md`. The third suggestion (the `start --wait` decision) is written above.
- **Not done**: the integration tests keep their own 5-minute constants (test timeouts, not the daemon's budget).
- **Process**: the worker did not ask `gabier help --for` before its Java edits and used scripts for text and constant edits.
  Issue `25-11-2026-2136` now depends on this one, which is closed.

Tokens:
- worker: 171,917 (`subagent_tokens`).
- reviewer: 81,446 (`subagent_tokens`).
- supervisor: 41 calls, output 20,277, input + cache_write 236,951 (cache reads 3,954,299 apart), over the session period from the launch of
  the worker, other work included (the release in progress, the discussion of the 15 minutes); exchanges with the user: 2 messages.
