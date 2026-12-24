# Update the build and library versions

Opened: 24-12-2026 11:14

Tidying asked by the user: Gradle (wrapper), the versions of `gradle/libs.versions.toml` and the plugins of
`build-logic/build.gradle.kts` and `settings.gradle.kts` are on their latest stable releases (no milestone, no release
candidate).

Done when:
- every such version that has a newer stable release, read from its repository on the day of the work, is updated, or left
  with its reason in the resolution (the release 25 of the modules stays: it has its own issue);
- what the new analyzers report is fixed in the code, with no rule dropped and no new suppression without a reason;
- `bin/ci` green, the `native` and `jdtls` stages run.
