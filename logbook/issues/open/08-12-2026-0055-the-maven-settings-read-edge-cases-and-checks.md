# The Maven settings of .vscode/settings.json handle unset and odd values

Opened: 08-12-2026 00:55
On hold: found by the review of `the-maven-settings-of-vscode-reach-jdtls`; no `Done when` point is broken and no use has met it yet. Lifted when an agent writes a blank or a null value of these keys, or when the weak checks matter.

An agent that leaves a `java.configuration.maven.*` key unset, blank or `null` in `.vscode/settings.json` gets no misleading warning and no wrong path sent to jdtls, and the replay of the Maven settings can fail when an execution it says must not run does run.

Done when:
- a blank value of `userSettings`, `globalSettings` or `lifecycleMappings` (`""`) is left out like an unset key, not sent as the folder of the project (`MavenSettings`, the resolution of a relative path);
- a JSON `null` for one of the keys is left out with no warning (VS Code gives `null` to a setting that is unset), and a test says so;
- the warning for a value that is not a path does not print the value as it is: a control character of the project reaches neither `gabier status` nor the log; a value such as `${workspaceFolder}/m.xml` is either said in the help as sent against the project folder, as any relative path, or left out, one of the two decided and tested;
- the checks of `JdtlsMavenReplayTest` that an execution did not run (the undescribed one by default, the described one with the default action) are made after the later phase has run, so that jdtls running it would fail the test;
- the field `maven` of `JdtlsSession` has the comment its neighbours have;
- `bin/ci` passes.
