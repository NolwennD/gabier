# Change-signature and member move review suggestions

Opened: 12-12-2026 14:24

An agent is not refused, misled or left with code that does not compile in the cases below (all in `modules/core` and `modules/cli` unless said).

Done when:
- jdtls is observed with the capability `moveRefactoringConfirmationSupport` declared, and either it is declared and its problems are relayed, or the help of the two moves says why not (`Operations`);
- the refusal with no reason does not blame the position when jdtls found the method and gave no edit (`LanguageServerException`; case: a file with no type named after it, `ChangeSignatureHandler`);
- an annotated parameter whose annotation has an attribute can be written (`SignatureParameter` splits at the first `=`; case `@Size(max=3) String s`);
- a field destination of `move-instance-method`, a constructor with `change-signature` and a static nested type with `move-static-member` each have a scenario replayed on jdtls;
- `no-such-target` lists a name once when a parameter and a field share it; `ShownErrors` relays only the error of the request it waits for; the help says that the `@param ... TODO` line of jdtls is added;
- `bin/ci` passes.

## Resolution

Done in `61fa987` (pull request 78). The hold was lifted by the user on 12-12-2026.

- `moveRefactoringConfirmationSupport` is not declared (`JdtlsCapabilities`). Declared, jdtls answers a move it finds wrong with its problems and no edit (observed for the two member moves on 1.64.0); but `MoveHandler.createMoveEdit` of jdtls is shared by every kind of move, so it would also change `move` and `move-type-to-file`. The helps of the two member moves say what is written without a warning.
- A refusal jdtls leaves unexplained no longer blames the position. `no-such-target` lists a name once. `ShownErrors` ignores an error shown after the answer, except when the answer is there before it is watched (`a-late-error-of-jdtls-is-not-taken-for-the-reason` issue).
- The annotated parameter is met only in part: gabier now reads `@Size(max=3) String s=x`, but jdtls 1.64.0 refuses an annotation or `final` before the type of an added parameter; only an annotation on an array (`String @Size(max=3) [] s=x`) is written. Relayed and said in the help, no workaround (workflow rule "jdtls is never fought").
- A bug of jdtls, worth reporting upstream: an added type with an annotated type argument (`java.util.List<@Size(max=3) String>`) answers an internal error (-32603). A scenario pins it, so a fix in jdtls turns its replay red.
- The ceiling of the edits that write an indented line goes from 29 to 31 (`JdtlsCouplingTest`): the scenarios of the field destination and of the nested type write a member into its new class.
- `bin/ci` of the worker: format, build, test, native, jdtls passed, release-install and release-notes skipped (no changed file reaches them); tests: cli 1842, core 1000, daemon 1538, protocol 457, shared 236, architecture 24, 0 failures. The check of the pull request passed.
- Review: nothing blocking. The late error of `ShownErrors` is in an issue of its own; the long Javadoc line of `Scenario` is fixed by the supervisor.

Tokens:
- worker: 274754
- reviewer: 95196
- supervisor (the session over the period from the launch of the worker to the closing): 16 calls, 13941 output, 32375 input + cache write, 4791243 cache read; exchanges with the user: 0 messages
