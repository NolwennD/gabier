# The launch folder named as project reaches the daemon of the launch

Opened: 12-12-2026 19:22
On hold: found by the review of `mcp-test-runs-on-the-callers-worktree`; no `Done when` point is broken and no use has met it. Lifted when a server is launched with `GABIER_PROJECT` on a folder that has no `.git`.

An MCP server launched for a folder without `.git` inside a clone (`GABIER_PROJECT`) sends a call naming that folder as `project` to the daemon of the clone, not to the one started at the handshake; with `GABIER_SOCKET` it refuses it (`SocketProjects`).

Done when:
- a call whose `project` is the launch folder, or a folder of it, reaches the daemon of the launch, with and without `GABIER_SOCKET`;
- a test shows both, and `bin/ci` passes.
