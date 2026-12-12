# Change-signature and member move review suggestions

Opened: 12-12-2026 14:24
On hold: found by the review and the worker of the change-signature and member move tickets; no `Done when` point is broken and no use has met it yet. Lifted when an agent meets one of these, or when the user wants jdtls to report a broken move instead of writing it.

An agent is not refused, misled or left with code that does not compile in the cases below (all in `modules/core` and `modules/cli` unless said).

Done when:
- jdtls is observed with the capability `moveRefactoringConfirmationSupport` declared, and either it is declared and its problems are relayed, or the help of the two moves says why not (`Operations`);
- the refusal with no reason does not blame the position when jdtls found the method and gave no edit (`LanguageServerException`; case: a file with no type named after it, `ChangeSignatureHandler`);
- an annotated parameter whose annotation has an attribute can be written (`SignatureParameter` splits at the first `=`; case `@Size(max=3) String s`);
- a field destination of `move-instance-method`, a constructor with `change-signature` and a static nested type with `move-static-member` each have a scenario replayed on jdtls;
- `no-such-target` lists a name once when a parameter and a field share it; `ShownErrors` relays only the error of the request it waits for; the help says that the `@param ... TODO` line of jdtls is added;
- `bin/ci` passes.
