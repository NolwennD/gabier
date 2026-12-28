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

## Resolution

Done in a7e0c1a: Gradle 9.9.4, Error Prone 2.54.0, NullAway 0.14.4, Checkstyle 14.5.0, JaCoCo 0.8.16, Gson 2.15.0, GraalVM
native plugin 1.1.21, gradle-errorprone-plugin 5.2.0; the other versions had no newer stable release on 24-12-2026. The
release 25 of the modules stays (its own issue). The three new `MixedMutabilityReturnType` warnings are fixed by returning
unmodifiable collections; no rule dropped, no suppression added.

Checked on the rebased commit by the supervisor (the worker was stopped by the user during its second run):
`bin/ci --all`, format, build, test, release-install, release-notes, stray-daemons, native and jdtls passed; tests cli
1868, core 1003, daemon 1541, protocol 457, shared 236, architecture 24, no failure. Check `bin-ci` of the pull request
green.

Review: nothing blocking. Suggestion: Checkstyle 14.6.0, published 28-12-2026, after the commit: a follow-up bump.

Tokens:
- worker: 153589 (its first run; the stopped run reported none)
- reviewer: 99570
- supervisor (session from 24-12-2026 to 28-12-2026, the other lots included): 95 calls, 47990 output, 724070 input and
  cache write (10628946 cache read apart); exchanges with the user: 3 messages
