# Changed types of a signature: review suggestions

Opened: 18-12-2026 11:13
On hold: found by the review of `change-signature-changes-types`; no `Done when` point is broken and no use has met them. Lifted when an agent is misled by one of them.

An agent that changes a type with `change-signature` is not told to use it for something else, and is not surprised by a case nothing shows.

Done when:
- `gabier help --for="change the type of a field"` does not answer first with `change-signature`, which cannot do it (`GuideQuestionsTest`);
- what jdtls writes or refuses for `--return-type=void` on a method that returns a value, its `@return` line included, is a contract scenario, and the help says it;
- a call of the MCP tool with an empty `returnType` is shown by a test to keep the return type;
- `String` retyped to `java.lang.String` is observed (the worker saw an edit that changes no line, not a refusal), then relayed or said in the help;
- `bin/ci` passes.
