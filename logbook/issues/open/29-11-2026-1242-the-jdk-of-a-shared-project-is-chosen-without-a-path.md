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
