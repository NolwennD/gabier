# MCP calls that name no file act on the caller's worktree

Opened: 12-12-2026 17:44

An agent that entered a worktree after `gabier mcp` was launched gets a false green: `test` answers for the launch project, not for the worktree, and does not say so. Met on real work, and reproduced on 12-12-2026: a test that fails in the worktree was answered "passed", `gabier test` run in the worktree failed it. Every call that names no file is sent to the launch project (`ProjectOperations.projectOf`); it comes with the design of the closed issue `a-gabier-mcp-call-acts-on-the-project-of-its-file`.

Done when:
- each MCP tool whose call names no file acts on the project the caller works in, a worktree entered after the launch included, or refuses; it never answers for another project as if it were the caller's;
- a test with two project folders and two scripted daemons shows it for each of these tools;
- what `mcp-instructions.md`, `docs/commands/mcp.md` and the helps say about the project of a call is true;
- `bin/ci` passes.

## Resolution

Done in `99a4522` (pull request 76).

- `status`, `diagnostics-all`, `affected-tests-changed`, `test` and `test-changed` require `project`, the folder the caller works in (decision of the user, 12-12-2026). It reverses, for these tools, the fallback to the launch project of `a-gabier-mcp-call-acts-on-the-project-of-its-file`. An empty list of files is refused too: it went to the launch project the same way.
- Why a parameter: the daemon gets nothing about its caller, and the server keeps the folder it was launched in while a session or a sub-agent moves to a worktree. MCP roots are deprecated by the specification (SEP-2577) and `CLAUDE_PROJECT_DIR` is fixed at the launch.
- Not taken: `project` optional while the repository has no linked worktree; a caller working in another repository would still be answered for the launch project.
- The next `docs/releases/<version>.md` says that these five tools require `project`.
- `bin/ci` of the worker on the commit before the rebase over two issue files: format, build, test, native, jdtls passed, release-install and release-notes skipped (no changed file reaches them); tests: cli 1842, core 991, daemon 1533, protocol 457, shared 236, architecture 24, 0 failures. The check of the pull request passed. Some tests were written after their code and not seen red.
- Review: nothing blocking. The launch folder without `.git` is in `12-12-2026-2005-mcp-project-under-the-launch-folder.md`; the misplaced Javadoc of `ToolsTest` is fixed by the supervisor.

Tokens:
- worker: 324676
- reviewer: 120304
- supervisor (the session over the period from the launch of the worker to the closing): 37 calls, 34131 output, 54978 input + cache write, 9754094 cache read; exchanges with the user: 2 messages
