# The JDK sources of mise.toml and .sdkmanrc keep their warnings true and their inputs safe

Opened: 29-11-2026 13:49
On hold: findings of the review of the issue `the-jdk-of-a-shared-project-is-chosen-without-a-path` that break no `Done when` point; lift when one of them is met in use.

Seen in review of the sources `MiseRuntimes` and `SdkmanRuntimes` (module `daemon`). Each point below is a case that shows it.

Done when:
- `.vscode/settings.json` choosing JavaSE-25 while `mise.toml` names another JDK for it: decided and tested whether that is a disagreement warning at every start or silence (an explicit per-user entry over a shared file is the intended use of the first source).
- `mise.toml` naming a JDK 25 and `.sdkmanrc` a JDK 21 on a project of JavaSE-21: the one bound is tested and matches what the docs say ("the first wins").
- The warning "no project is bound to JavaSE-N ... so jdtls draws their JDKs" is true when the project is bound through the settings source (`JdtlsRuntimes.describe`), tested.
- A `.sdkmanrc` line `java=25\0x` (a NUL in the name) gives a warning, not an exception from `read` (`InstalledJdks`, the `resolve` outside the `try` of `realPlaceOf`), tested.
