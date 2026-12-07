# jdtls renames a component of a record

Opened: 04-11-2026 00:28

An agent renames a component of a record, with its accessor and its uses, with one command, from the component, its
accessor or the parameter of its canonical constructor. The fix is merged upstream
([eclipse.jdt.ls#3966](https://github.com/eclipse-jdtls/eclipse.jdt.ls/pull/3966), 09-11-2026); v1.63.0 does not hold
it. gabier drops what it says and tests about the limit of 1.63.0.

Done when:
- `jdtls_version` and `jdtls_sha256` of `mise.toml` are bumped together to a milestone that holds the fix;
- the renames of a component, from each of those positions and on a record with a compact, an explicit canonical
  constructor or an explicit accessor, have scenarios (effects that compile), observed on the real jdtls first; they
  replace the record refusals of `FailedRenameScenarios`;
- `gabier help rename`, the guide (`docs/improve.md`), and the comments and tests that state the limit say what the new
  jdtls does;
- an internal error of jdtls is still relayed as `language-server-request-failed` (`JdtlsWatch.stopped`): it serves
  every request, and `RENAME_THE_NAME_OF_A_MODULE` still covers it;
- `bin/ci` passes.

## Resolution

Merged as `7a27f2c` (pull request 71). jdtls is pinned to the milestone 1.64.0 (`mise.toml`: version and sha256 bumped
together, the sha256 equal to the `.sha256` Eclipse publishes next to the archive), which holds the upstream fix: an agent
renames a component of a record with `gabier rename`, with its accessor and its uses.

Why the two record refusals went: `FailedRenameScenarios` kept the renames of a record with a compact or an explicit
canonical constructor as `language-server-request-failed`, the limit of 1.63.0. The first replay on 1.64.0 failed on exactly
those two scenarios (a change set instead of `-32603`), so they were replaced, not kept. The refusal of the name of a module
stays (`RENAME_THE_NAME_OF_A_MODULE`, still `REQUEST_FAILED` on 1.64.0), and `JdtlsWatch.stopped` is untouched.

Observed on the real jdtls 1.64.0 before the scenarios were written: the component, the accessor call, the explicit
accessor (its header and its name) and the parameter of a canonical constructor all rename; an explicit accessor `label()`
becomes `caption()`, no longer `getCaption()`. A component named `file` with a compact constructor still leaves
`IllegalArgumentException(file)` unrenamed (issue 11-11-2026-0413, still on hold, updated with this observation).

Proofs (worker's full `bin/ci --all`: format 20s, build 4s, test 425s, release-install 3s, release-notes 2s, native 238s,
jdtls 1635s, no stage skipped; check `bin-ci` of the pull request green in 20m57s):
- Six scenarios in the new `RecordRenameScenarios`, compared as effects (applied to a copy, compiled with javac) and
  replayed on the real jdtls: compact constructor (header), call of the accessor, explicit canonical constructor (header),
  parameter of the explicit canonical constructor, explicit accessor (header), explicit accessor (name).
- The help of `rename` (`Operations.RENAME`) and the guide (`docs/improve.md`) say what jdtls does now:
  `OperationsTest.tellsThatAComponentOfARecordIsRenamedWithItsAccessorAndItsConstructors` and
  `GuideTest.aRecordComponentSaysWhatJdtlsRenamesWithAConstructorAndAnAccessor`.
- `JdtlsCouplingTest` ceilings did not move (170 scenarios, 6 compared exactly).

Not reviewed: small ticket (the production diff is the text of one help in `Operations.java`, about 17 lines, no input
parsing, I/O, process or security-relevant code; the rest is tests, fixtures, docs and `mise.toml`). No finding.

Left open: not every position x shape combination has a scenario (the union is covered); the `show()` of the guide example
has no scenario of its own; the places of `docs/improve.md` that state a 1.63.0 limit of code actions and "convert to
record" were not observed on 1.64.0 and are not part of this ticket; `FailedRenameScenarios` is now about the module name only
(the Javadoc point of issue 11-11-2026-0415 is partly moot).

Tokens:
- worker: 165302 (one notification)
- reviewer: none (not reviewed, small ticket)
- supervisor: 30 calls, output 12986, input + cache_write 320516 (cache read 3347946), over the period of the ticket (from the
  launch of the worker), the research of the milestone, the 0.9.1 release notes and the install talk included; exchanges
  with the user: 1 message
