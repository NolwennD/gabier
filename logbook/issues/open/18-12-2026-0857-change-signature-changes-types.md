# change-signature changes the return type and the type of a parameter

Opened: 18-12-2026 08:57

An agent changes the return type of a method, or the type of a parameter it keeps, with `change-signature` instead of editing each declaration by hand. Met on a real change: `gabier help --for` answered that nothing matches, and removing the parameter to add it again writes the wrong arguments in the calls. jdtls already takes both in the request gabier sends (`ChangeSignatureHandler.getChangeSignatureRefactoring`; `JdtlsSignatures` sends them back unchanged).

Done when:
- `change-signature` changes the return type, a kept parameter's type, or both, alone or with an addition, a removal or a reordering, from the cli and the MCP tool;
- what jdtls writes and refuses is observed first (calls and uses that no longer fit, overrides and implementations, a type that is not imported), each answer the core relies on is a contract scenario replayed on jdtls, and the help says what is not rewritten;
- name, visibility and exceptions of the method stay out of scope;
- `gabier help --for` names `change-signature` for both tasks; the help of the command and the guide entry are true;
- `bin/ci` passes, `native` and `jdtls` included.
