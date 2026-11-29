# The JDK of a project shared by several contributors is chosen without an absolute path

Opened: 29-11-2026 12:42

Friction met on a Maven project that several people work on. `java.configuration.runtimes` of `.vscode/settings.json`
is the only way to choose the JDK jdtls binds to an environment (issue `the-jdk-of-an-environment-can-be-chosen`), and its
`path` is absolute (`/home/<user>/...`): committed, it is ignored with a warning on every other machine, so the choice
cannot be shared and each contributor gets jdtls's draw again, which changes from one start to the next and rebuilds the
project whole.

An agent working on a project whose JDK is named in a file the project commits (a version, not a path: `mise.toml` or `.sdkmanrc`) gets that JDK bound
to the environment, on any machine that has it installed, with nothing written per user.

That project commits both `mise.toml` (`java = "temurin-25"`) and `.sdkmanrc` (`java=25.0.2-tem`), and the contributors use one
tool or the other, so the issue covers the two files, as two sources behind `RuntimeSource` (skill `add-runtime-source`).
The version name is resolved to a folder by the tool's own answer (`mise where java`, the folders of SDKMAN!
`candidates/java/<id>`) or by the folders the tool installs to; the worker says which, and answers in the resolution the
earlier rejection of a tool lookup (previous issue: it ties gabier to those tools). Order: `.vscode/settings.json` first (an
explicit entry wins), then `mise.toml`, then `.sdkmanrc`. When both name a JDK and they resolve to different folders, the
first wins and the warning says that they disagree (logged and in `gabier status`).

Done when:
- A project that commits the name of its JDK in the chosen file, with no `.vscode/settings.json` entry, has that JDK bound
  to its environment at a first start and at a restart, shown by `gabier status` (the source named) and by the Java builder
  trace (one full build at the first start, none at the restart).
- A project with both files that name the same JDK binds it with no warning; two that disagree bind the first and warn.
- A name that no installed JDK matches, or a JDK of another version than the environment, is reported with its cause as for
  the other sources, and jdtls's draw is used.
- `docs/daemon.md` ("Choosing the JDK") and the help of `status` say where the JDK is read from; the release notes of the
  next version say it.

## Resolution

Commit bc6099e (pull request 69, check `bin-ci` green in 22 min 49 s).

- **Mechanism**: two sources behind `RuntimeSource`, `MiseRuntimes` (`mise.toml`, tool `java`) and `SdkmanRuntimes`
  (`.sdkmanrc`, `java=`), sharing `InstalledJdks`. Order in `RuntimeSources.STANDARD`: `.vscode/settings.json`, `mise.toml`,
  `.sdkmanrc`. Two sources that choose different folders for one environment: the first wins, the warning says they disagree.
- **Chosen**: the install folders of the tools (`$MISE_DATA_DIR`, `$XDG_DATA_HOME/mise`, `~/.local/share/mise/installs/java/<name>`;
  `$SDKMAN_CANDIDATES_DIR`, `$SDKMAN_DIR/candidates`, `~/.sdkman/candidates/java/<id>`), links followed to the real folder, no
  process started. **Rejected**: the tool's own answer (`mise where java`, `sdk home java`): it needs the tool on the daemon's
  PATH (an agent's shell often has not activated it), can answer from another configuration than the project's file, and
  costs a process at each start. Answer to the earlier rejection of a tool lookup (issue
  `the-jdk-of-an-environment-can-be-chosen`): that was a JDK taken from the machine (`JAVA_HOME`, a default); here it is a
  file the project commits, as `.vscode/settings.json` is. The tie to the install layout of each tool remains and is visible:
  a name found nowhere warns, naming the folder looked in. Limits written in `docs/daemon.md`: only `mise.toml` at the root.
- **Checked** (worker's `bin/ci`, full, green after a first run that missed two branches, fixed): format, build, test (cli
  1703, core 954, daemon 1473, architecture 24, 0 failures, coverage 100%), native, jdtls; release-install and
  release-notes skipped (no changed file reaches them). Real run on a temporary Maven project: first start bound the JDK of
  `mise.toml`, `gabier status` named the source, restart declared nothing again; disagreeing files warned.
- **Not proven, said plainly**: the count of full builds in the Java builder trace (one at the first start, none at the
  restart) was not re-measured; the 0 re-declaration at restart and `JdtlsRuntimesReplayTest` (the same
  `java.configuration.runtimes` path as the settings source) stand for it.
- **Release notes**: not written, the version of the next tag is not decided (0.8.0 is the last). The last `Done when` point
  is met at the tag: `docs/releases/<version>.md` must say it. Text proposed by the worker: "The JDK of an execution
  environment can also be chosen in `mise.toml` and `.sdkmanrc`. A project that commits the name of its JDK gets that JDK
  bound on any machine that has it installed, with no path written per user. Order: `.vscode/settings.json`, `mise.toml`,
  `.sdkmanrc`. `gabier status` names the source and warns when two places choose different JDKs for one environment, or
  when the JDK named is of a version no project is bound to." The review called this missing release file BLOCKING; it is not
  a gap of the code (the file exists at the tag, `AGENTS.md`, "Releasing"), so it was not sent back.
- **Review**: one finding BLOCKING (release notes, above). Suggestions (a disagreement warning for an explicit settings
  entry over a shared file, two whole-project choices of different versions, a warning wording that is false when the
  settings bind the project, a NUL in a name of `.sdkmanrc` throwing instead of warning) opened on hold as
  `jdk-source-files-review-suggestions`. A JDK 27 named for a project of release 25 is a legitimate setup (user, 29-11-2026,
  information only); the code leaves it to jdtls's draw with the warning that no project is bound to JavaSE-27: no action asked.

Tokens:
- worker: 212378
- reviewer: 82228
- supervisor: 26 calls, 20240 output, 222183 input + cache write (2481313 cache read), over the session from the launch of the
  worker to the merge, other work included; exchanges with the user: 1 message (a floor)
