# test-changed says when it has not seen the changes

Opened: 12-12-2026 18:57

An agent that edited files before the daemon of its project was started (a new worktree) calls `test-changed` or `affected-tests-changed` and is told that no test ran or is affected, which reads as a green. The help of `test` says it (a daemon started by the call has seen nothing change), the answer does not. Found by the worker of `mcp-test-runs-on-the-callers-worktree`.

Done when:
- an answer of these calls that rests on a daemon which did not see the whole period of the edits cannot be read as "nothing to run": it says so, or the tests of the changes are run;
- a test shows the case, the helps say what the calls do, and `bin/ci` passes.
