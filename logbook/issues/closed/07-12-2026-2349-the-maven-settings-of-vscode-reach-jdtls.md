# The Maven settings of .vscode/settings.json reach jdtls

Opened: 07-12-2026 23:49

An agent can keep jdtls from running part of a Maven build at import (a front-end build of `frontend-maven-plugin`, for
instance) from `.vscode/settings.json` alone, with no change to the `pom.xml` and none to the Maven build of the CI. Real
friction: on a Maven project whose build runs that plugin, the import took about three times longer than with its
executions skipped (measured by the user with a profile of the `pom.xml` that only m2e activates), for the same
diagnostics. jdtls has settings for this (`java.configuration.maven.*`: lifecycle mappings, the default action of a mojo
execution, the Maven settings files); gabier reads from `.vscode/settings.json` the imports and the JDKs only, and sends
jdtls nothing of them.

Start with the jdtls documentation and source (`.claude/rules/workflow.md`, "Value first": jdtls is configured, not
fought) and write in the issue which settings give the behaviour. jdtls has no inline form of a lifecycle mapping: the
expected shape is to relay its own `java.configuration.maven.*` keys, a path being read against the folder of the project.
If no setting gives the behaviour, stop and report to the supervisor.

Done when:
- the effect is observed on the real jdtls first, with a throwaway Maven project whose build has a plugin execution that
  m2e runs at import: with the mapping the execution does not run, without it it does;
- the `java.configuration.maven.*` keys that give it, written in `.vscode/settings.json`, reach jdtls at its start, and a
  scenario replays that effect on the real jdtls (`.claude/skills/add-scenario/SKILL.md`);
- a change of those settings counts at the next start of the daemon, shown on a workspace kept between two starts (jdtls
  may need more than a start to take it in: the page and the help say what an agent does, never a check made by gabier
  before the request);
- `gabier help status` or the help that already speaks of the settings of `.vscode/settings.json`, `docs/daemon.md` and
  the guide (`docs/improve.md`, skill `extend-guide`: an import that is slow because a plugin runs at import, and the two
  ways of keeping it from running, the profile of the `pom.xml` that only m2e activates and the lifecycle mapping) say it;
- `bin/ci` passes.

## Settings that give the behaviour (observed on jdtls 1.64.0, `JdtlsMavenReplayTest`)

Given in `initializationOptions.settings.java.configuration.maven`: `lifecycleMappings` (a mapping file of m2e, which
wins over what a plugin ships and over `defaultMojoExecutionAction`), `defaultMojoExecutionAction` (`execute` runs an
execution nothing describes), `userSettings` (read), `notCoveredPluginExecutionSeverity` and `globalSettings` (relayed,
not observed). The executions run in the build after `ServiceReady`. A change counts at the next start, on a kept
workspace too.

## Resolution

Merged as `a6120dd` (pull request 72). An agent keeps jdtls from running goals of a Maven plugin at import from
`.vscode/settings.json` alone: gabier relays the five `java.configuration.maven.*` keys to jdtls at its start
(`MavenSettings`, merged by `JdtlsSettings.javaPreferences`, read at each start by `JdtlsSession`). A relative path is read
against the project folder, a value that is not text is left out and shown as a warning in the log and in `gabier status`.

Why a relay and not an inline form: jdtls has no inline form of a lifecycle mapping, so the keys are given as they are,
and gabier checks no value and no path ("jdtls is never fought", `.claude/rules/workflow.md`). The first ticket of the
design question was answered by observation on the real jdtls 1.64.0 (no stop condition was hit): the mapping wins over what
a plugin ships and over `defaultMojoExecutionAction`; a restart is enough on a kept workspace; sending the mapping later
with `workspace/didChangeConfiguration` to a jdtls that had imported did not stop the execution (observed once, not
replayed, said in `docs/daemon.md`), so only the start-time route is used. `notCoveredPluginExecutionSeverity` and
`globalSettings` are relayed and not observed; the help makes no claim about their effect.

Proofs (worker's full `bin/ci --all`: format 21s, build 18s, test 377s, release-install 2s, release-notes 2s, native 195s,
jdtls 1193s, no stage skipped; check `bin-ci` of the pull request green in 19m4s):
- `JdtlsMavenReplayTest` on the real jdtls (four replays: the mapping keeps an execution from running and runs the one it
  names, on a kept workspace over three starts; the default action runs an undescribed execution; `userSettings` read from
  a relative path; a profile that only m2e activates applies to the import). It needs the network (Maven Central).
- `MavenSettingsTest` (reading), `JdtlsSettingsTest` (merge), `JdtlsSessionTest` (keys in the initialization options, log
  line and `warnings` of `status`), `GuideQuestionsTest` (the new guide entry).
- The help of `status` (`Operations.STATUS`), `docs/daemon.md` ("The Maven settings of the project") and `docs/improve.md`
  ("An import that is slow because a Maven plugin runs": the profile of the `pom.xml` that only m2e activates, and the
  lifecycle mapping) say it. That `frontend-maven-plugin` 1.15.1 describes its goals as to be run was read in its jar, and no
  test of the repository covers it.

Review (one pass, no blocking finding). Suggestions, opened as one issue on hold,
`08-12-2026-0055-the-maven-settings-read-edge-cases-and-checks`: a blank value of a path key is sent as the project folder;
a JSON `null` gives a misleading warning; the warning prints the value of the project as it is; two checks of the replay that an
execution did not run are made before the later phase, so jdtls running it would still pass; the field `maven` of
`JdtlsSession` has no comment.

Left: `docs/daemon.md` still says "jdtls 1.63.0" in the older JDK paragraph, a measurement date, not touched. In the
shell of the worker `GABIER_JDTLS` pointed to 1.63.0; `mise exec -- ./gradlew jdtlsProbe` gives the pinned 1.64.0.

Tokens:
- worker: 228151 (the last notification of its two)
- reviewer: 69955
- supervisor: 24 calls, output 14702, input + cache_write 559478 (cache read 3610172), over the period of the ticket (from
  the launch of the worker), the opening of the issue of the suggestions and the exchanges before the launch not included;
  exchanges with the user: 2 messages
