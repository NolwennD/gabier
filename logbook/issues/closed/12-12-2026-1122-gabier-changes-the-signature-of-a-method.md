# gabier changes the signature of a method

Opened: 12-12-2026 11:22

An agent that adds, removes or reorders the parameters of a method does it with one `gabier` command, which rewrites the calls too, instead of editing each place by hand. Today the "Change signature" action of jdtls cannot be applied (`JdtlsCodeActions.codeActionEdit`, `not-applicable`) and `gabier help --for` abstains on the task.

Done when:
- jdtls is read and observed first (`.claude/rules/workflow.md`, "Value first"; the lead is `ChangeSignatureInfoHandler`, `ChangeSignatureHandler` and `GetRefactorEditHandler`): the resolution says which settings or client capabilities it needs, and what jdtls answers when it refuses and when the change leaves code that does not compile (a removed parameter that is still used).
- A command in the catalogue for what jdtls offers, with its refusals as problem objects, the daemon method, the cli command, the MCP tool, its help, the guide entry and the contract scenario scripted into the fake and replayed on the real jdtls (skills `add-daemon-method`, `add-scenario`, `extend-guide`). `gabier help --for` names it for the task.
- What jdtls gets wrong is relayed and documented in the help, not guessed in advance (workflow rule "jdtls is never fought").
- The native image of the cli stays built (`bin/ci --stage native` green).

## Resolution

Done in `a7ab121` (pull request 74), as the command `change-signature`.

- jdtls: `java/getChangeSignatureInfo`, then `java/getRefactorEdit` with the command `changeSignature`; no setting or client capability is needed. It gives no signature for a position on a call, in a body, on a field or on a class, and an `errorMessage` on an implementation or an override. A duplicate name, an unchanged list, an invalid name or expression get no edit, only a `window/showMessage` error. It writes without a warning code that does not compile: a removed parameter still used, a type not imported, a clash with an overload, a method reference that no longer fits (said in the help).
- A workaround in the adapter (`ShownErrors`, workflow rule "jdtls is never fought"): the error jdtls only shows is relayed as the reason of the refusal, so that the failure has the shape of the other refusals. The replay checks that a `reason` is given, not its words.
- `bin/ci` of the worker on `b91506b` (both tickets): format, build, test, native, jdtls passed, release-install and release-notes skipped (no changed file reaches them); 0 failures. On `a7ab121` alone: `--fast`, `native` and `ScenarioReplayTest`. The check of the pull request passed.
- Review: nothing blocking. The broken Javadoc of `LanguageServerException.invalidName` is fixed by the supervisor; the no-reason text of the refusal, the annotated parameters and the constructor with no scenario are in `12-12-2026-1424-signature-and-move-review-suggestions.md`.

Tokens (one batch with the other ticket, the figures are for the two):
- worker: 585147
- reviewer: 216687
- supervisor (the session over the period from the launch of the worker to the closing, the delivery of the two tickets): 29 calls, 21863 output, 645084 input + cache write, 4932737 cache read; exchanges with the user: 1 message
