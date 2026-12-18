#!/bin/sh
# Stop the gabier daemons nobody uses any more: the project a daemon serves is a folder that no longer exists, or a
# worktree of .claude/worktrees that no repository knows: neither its own nor the one that holds .claude, whatever the
# repository. A worker that is stopped, or whose worktree is removed, leaves its daemon (and the jdtls under it) running; the skills `ticket` and `gabier-ship` run this script.
# It looks at every socket in the folder of the default one and leaves alone a daemon whose project exists, the one of
# a main checkout and the ones of the workers in flight included, and one whose repository cannot be asked.
# bin/ci.d/37-stray-daemons checks it.
set -u

command -v gabier >/dev/null 2>&1 || exit 0
command -v jq >/dev/null 2>&1 || { echo "jq is needed to read the status of a daemon" >&2; exit 1; }
cd "$(dirname "$0")/.." || exit 1

folder="${XDG_RUNTIME_DIR:+$XDG_RUNTIME_DIR/gabier}"
folder="${folder:-/tmp/gabier-$(id -u)}"

# find, not a glob: zsh fails on a glob that matches nothing (a folder with no socket, or no folder at all)
find "$folder" -maxdepth 1 -type s -name '*.sock' 2>/dev/null | while IFS= read -r socket; do
  project=$(GABIER_SOCKET="$socket" gabier --json status 2>/dev/null | jq -r '.project // empty')
  [ -n "$project" ] || continue # nobody answers on this socket
  stray=false
  if [ ! -d "$project" ]; then
    stray=true
  else
    case "$project" in
      */.claude/worktrees/*)
        # The repository above .claude is the one to answer for a worktree that its own folder no longer leads to.
        if above=$(git -C "${project%/.claude/worktrees/*}" worktree list --porcelain 2>/dev/null); then
          own=$(git -C "$project" worktree list --porcelain 2>/dev/null)
          printf '%s\n%s\n' "$above" "$own" | grep -qxF "worktree $project" || stray=true
        fi
        ;;
    esac
  fi
  if [ "$stray" = true ]; then
    GABIER_SOCKET="$socket" gabier stop >/dev/null 2>&1
    echo "stopped the daemon of $socket, which served $project"
  fi
done
