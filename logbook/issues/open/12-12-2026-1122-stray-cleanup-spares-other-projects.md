# The stray daemon cleanup spares other projects

Opened: 12-12-2026 11:22

`scripts/stop-stray-daemons.sh`, run by the skills `ticket` and `gabier-ship`, stops the daemon of a live worktree of another project: it asks the `git worktree list` of gabier about every project under `.claude/worktrees`. Met on 12-12-2026 on a locked worktree of another repository, present on disk.

Done when:
- the daemon of a worktree that its own repository knows is left running, whatever the repository;
- the daemon of a worktree that is gone, or that its own repository no longer knows, is still stopped;
- both cases are proven by a check that can be run again, and `bin/ci` passes.
