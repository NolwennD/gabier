# jdtls renames a component of a record

Opened: 04-11-2026 00:28

An agent renames a component of a record, with its accessor and its uses, with one command, from the component, its
accessor or the parameter of its canonical constructor. The fix is merged upstream
([eclipse.jdt.ls#3966](https://github.com/eclipse-jdtls/eclipse.jdt.ls/pull/3966), 09-11-2026); v1.63.0 does not hold
it. gabier drops what it says and tests about the limit of 1.63.0.

Done when:
- `jdtls_version` and `jdtls_sha256` of `mise.toml` are bumped together to a milestone that holds the fix;
- the renames of a component, from each of those positions and on a record with a compact, an explicit canonical
  constructor or an explicit accessor, have scenarios (effects that compile), observed on the real jdtls first; they
  replace the record refusals of `FailedRenameScenarios`;
- `gabier help rename`, the guide (`docs/improve.md`), and the comments and tests that state the limit say what the new
  jdtls does;
- an internal error of jdtls is still relayed as `language-server-request-failed` (`JdtlsWatch.stopped`): it serves
  every request, and `RENAME_THE_NAME_OF_A_MODULE` still covers it;
- `bin/ci` passes.
