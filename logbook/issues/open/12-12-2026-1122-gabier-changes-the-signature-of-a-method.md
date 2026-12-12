# gabier changes the signature of a method

Opened: 12-12-2026 11:22

An agent that adds, removes or reorders the parameters of a method does it with one `gabier` command, which rewrites the calls too, instead of editing each place by hand. Today the "Change signature" action of jdtls cannot be applied (`JdtlsCodeActions.codeActionEdit`, `not-applicable`) and `gabier help --for` abstains on the task.

Done when:
- jdtls is read and observed first (`.claude/rules/workflow.md`, "Value first"; the lead is `ChangeSignatureInfoHandler`, `ChangeSignatureHandler` and `GetRefactorEditHandler`): the resolution says which settings or client capabilities it needs, and what jdtls answers when it refuses and when the change leaves code that does not compile (a removed parameter that is still used).
- A command in the catalogue for what jdtls offers, with its refusals as problem objects, the daemon method, the cli command, the MCP tool, its help, the guide entry and the contract scenario scripted into the fake and replayed on the real jdtls (skills `add-daemon-method`, `add-scenario`, `extend-guide`). `gabier help --for` names it for the task.
- What jdtls gets wrong is relayed and documented in the help, not guessed in advance (workflow rule "jdtls is never fought").
- The native image of the cli stays built (`bin/ci --stage native` green).
