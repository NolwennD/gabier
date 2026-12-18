# The stray daemon cleanup spares other projects

Opened: 12-12-2026 11:22

`scripts/stop-stray-daemons.sh`, run by the skills `ticket` and `gabier-ship`, stops the daemon of a live worktree of another project: it asks the `git worktree list` of gabier about every project under `.claude/worktrees`. Met on 12-12-2026 on a locked worktree of another repository, present on disk.

Done when:
- the daemon of a worktree that its own repository knows is left running, whatever the repository;
- the daemon of a worktree that is gone, or that its own repository no longer knows, is still stopped;
- both cases are proven by a check that can be run again, and `bin/ci` passes.

## Resolution

Done in `738f6f7` (pull request 86), by the supervisor, at the request of the user (18-12-2026), with no worker.

- A project under `.claude/worktrees` is now asked to the repository above `.claude` and to its own: it is stray when neither lists it, and left alone when there is no repository above to ask.
- The new stage `stray-daemons` of `bin/ci` runs the script on temporary repositories with a fake `gabier`. It failed on the old script for the worktrees of another repository. `bin/ci`: format, build, test, stray-daemons passed, the other stages skipped (no changed file reaches them). The check of the pull request passed.
- Review: nothing blocking. Both suggestions fixed before the commit: a worktree of a third repository kept under `.claude/worktrees`, and the temporary folders the check left behind.
- `ci.yml` (`e46dd26`, same pull request) no longer lists what runs without `bin/ci` but what runs it (decision of the user, which replaces the one of 12-12-2026): a change of the script alone does not run its stage on GitHub.
- Met again on 18-12-2026 on a live, locked worktree of another repository, whose daemon the old script stopped.

Tokens:
- reviewer: 74696
- supervisor (the session from the request to handle it to the closing; each message counted once): 19 calls, 24157 output, 51456 input + cache write, 4882926 cache read; exchanges with the user: 1 message
