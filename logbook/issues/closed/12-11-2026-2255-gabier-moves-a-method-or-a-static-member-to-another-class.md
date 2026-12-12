# gabier moves a method or a static member to another class

Opened: 12-11-2026 22:55

An agent that splits a large class (the ticket 12-11-2026-2245-jdtls-language-server-is-split-by-family-of-operations is the
case met) moves a method or a static member to another class with one `gabier` command, which rewrites the uses and the
imports, instead of editing text. Today `gabier help --for="move methods to a new class"` abstains and the guide
(`docs/improve.md`) has no entry for it. This ticket may end in a dead end: if jdtls does not offer the move, the result is the
guide entry that says so (`By hand:`, with the reason), and no command.

Done when:
- jdtls is read and observed first (`.claude/rules/workflow.md`, "Value first": the documentation of Eclipse JDT LS and the
  source, `ripwire`; the move kinds of `java/move` and the way to list the destinations are the lead): the resolution says which
  settings or client capabilities give the move, and what jdtls offers for an instance method, a static member and a
  destination class that does not exist yet.
- If jdtls offers it: a command in the catalogue for what it offers, with its refusals as problem objects, the daemon method,
  the cli command, the MCP tool, its help, the guide entry and the contract scenario scripted into the fake and replayed on
  the real jdtls (skills `add-daemon-method`, `add-scenario`, `extend-guide`). `gabier help --for` names it for the task above.
- If jdtls does not offer it, or only part of it: the guide entry says what is by hand and why; nothing in gabier guesses or
  sorts out in advance what jdtls would get wrong (workflow rule "jdtls is never fought").
- The native image of the cli stays built (`bin/ci --stage native` green).

## Resolution

Done in `b91506b` (pull request 74), as two commands, `move-static-member` and `move-instance-method`: jdtls has two move kinds with different destinations (a type name; a parameter or a field), and a request takes no optional parameter.

- jdtls: `java/move` with `moveStaticMember`, and `java/getMoveDestinations` then `java/move` with `moveInstanceMethod`; no setting or client capability is needed (`moveRefactoringSupport` only changes the list of actions). Static member: refused for a destination that is missing, the same type or a binary one. Instance method: the destinations are parameters, then fields, whose type is of the project; refused for a static, abstract or recursive method and a constructor. A destination class that does not exist is never created: the guide says it is by hand, with `create`.
- `moveRefactoringConfirmationSupport` is not declared: with it jdtls answers its error-level problems and a token instead of the edit; without it a broken move (the member is already in the target) is written with no warning.
- The ceiling of the edits that write an indented line goes from 26 to 29 (`JdtlsCouplingTest`): three scenarios write a moved member in its new class, and their effect cannot be stated otherwise. The replay checks that `member-not-movable` has a `reason`, not its words.
- `bin/ci` of the worker on `b91506b` (both tickets): format, build, test, native, jdtls (1206 s) passed, release-install and release-notes skipped (no changed file reaches them); tests: cli 1805, core 991, daemon 1533, protocol 457, shared 236, architecture 24, 0 failures. The check of the pull request passed.
- Review: nothing blocking. The capability above, the field destination and the nested type with no scenario are in `12-12-2026-1424-signature-and-move-review-suggestions.md`.

Tokens (one batch with the other ticket, the figures are for the two):
- worker: 585147
- reviewer: 216687
- supervisor (the session over the period from the launch of the worker to the closing, the delivery of the two tickets): 29 calls, 21863 output, 645084 input + cache write, 4932737 cache read; exchanges with the user: 1 message
