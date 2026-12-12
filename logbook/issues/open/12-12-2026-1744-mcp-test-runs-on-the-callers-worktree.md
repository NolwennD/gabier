# MCP calls that name no file act on the caller's worktree

Opened: 12-12-2026 17:44

An agent that entered a worktree after `gabier mcp` was launched gets a false green: `test` answers for the launch project, not for the worktree, and does not say so. Met on real work, and reproduced on 12-12-2026: a test that fails in the worktree was answered "passed", `gabier test` run in the worktree failed it. Every call that names no file is sent to the launch project (`ProjectOperations.projectOf`); it comes with the design of the closed issue `a-gabier-mcp-call-acts-on-the-project-of-its-file`.

Done when:
- each MCP tool whose call names no file acts on the project the caller works in, a worktree entered after the launch included, or refuses; it never answers for another project as if it were the caller's;
- a test with two project folders and two scripted daemons shows it for each of these tools;
- what `mcp-instructions.md`, `docs/commands/mcp.md` and the helps say about the project of a call is true;
- `bin/ci` passes.
