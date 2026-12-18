# change-signature changes the return type and the type of a parameter

Opened: 18-12-2026 08:57

An agent changes the return type of a method, or the type of a parameter it keeps, with `change-signature` instead of editing each declaration by hand. Met on a real change: `gabier help --for` answered that nothing matches, and removing the parameter to add it again writes the wrong arguments in the calls. jdtls already takes both in the request gabier sends (`ChangeSignatureHandler.getChangeSignatureRefactoring`; `JdtlsSignatures` sends them back unchanged).

Done when:
- `change-signature` changes the return type, a kept parameter's type, or both, alone or with an addition, a removal or a reordering, from the cli and the MCP tool;
- what jdtls writes and refuses is observed first (calls and uses that no longer fit, overrides and implementations, a type that is not imported), each answer the core relies on is a contract scenario replayed on jdtls, and the help says what is not rewritten;
- name, visibility and exceptions of the method stay out of scope;
- `gabier help --for` names `change-signature` for both tasks; the help of the command and the guide entry are true;
- `bin/ci` passes, `native` and `jdtls` included.

## Resolution

Done in `c75c2a6` (pull request 82).

- Choice reversed: the first ticket of `change-signature` kept the return type and the types of the kept parameters. jdtls took both already, so no workaround and no new setting.
- Syntax: `--return-type=<type>` (`returnType` for the daemon and the MCP tool, empty to keep it) and `<type> <name>` in the list for a kept parameter. A type and a name with no value used to be refused as `editing-not-a-parameter`; it is now a change of type.
- `returnType` is required from the daemon and the MCP tool, as every parameter is (`OperationsTest.requiresEveryParameter`).
- Calls, uses in bodies, `return` statements and uses of the result are not rewritten when they no longer fit: said in the help.
- `bin/ci` of the worker on the commit: format, build, test, native, jdtls passed, release-install and release-notes skipped (no changed file reaches them); tests: cli 1850, core 1003, daemon 1541, protocol 457, shared 236, architecture 24, 0 failures; coupling ceilings unchanged. The check of the pull request passed.
- Review: nothing blocking. The guide no longer named `change-signature` for "add an argument to every call": fixed by the supervisor in a pull request of its own. The required `returnType` over MCP is left as it is. The other suggestions are in `18-12-2026-1113-changed-types-review-suggestions.md`.

Tokens:
- worker: 303504
- reviewer: 124679
- supervisor (the session over the period from the launch of the worker to the closing, the analysis of GitHub issue 81 included; each message counted once): 37 calls, 31546 output, 191631 input + cache write, 4331444 cache read; exchanges with the user: 4 messages
