# Command line

`gabier --version` prints `gabier <version>` (`0.1.0`: the version of the release, `0.0.0-dev` in a build made with no version given, see the README) on the standard output and exits with 0. Every refusal of
gabier (a usage error: any other argument, or none; no daemon running, for `status` and `stop`; a daemon that does not start...) is reported as a **problem object** on the
standard error, never on the standard output: one line of text by default, one line of JSON with `--json` (the option
can come anywhere on the command line).

```text
$ gabier --bogus
Usage error: Unsupported arguments; run gabier help for the commands, and gabier help <command> for the usage of one (usage-error; arguments=--bogus)
Not sure which command? Ask for the task: gabier help --for="<task>"
$ gabier --json --bogus
{"type":"urn:gabier:error:usage-error","title":"Usage error","detail":"Unsupported arguments; run gabier help for the commands, and gabier help <command> for the usage of one","key":"usage-error","parameters":{"arguments":"--bogus"},"help":"Not sure which command? Ask for the task: gabier help --for=\\"<task>\\""}
```

A first word one typo away from a command (`gabier organise-imports x.java`) is refused with the command it meant, in the
detail (`did you mean organize-imports?`) and in the `suggestion` parameter; see help.

A refusal can end with a **pointer to the help**: after the problem on the standard error, one more line, and with `--json` a
last member `help` of the problem object (`"help":"..."`; the other members and the exit code are the same). A first word that
names no command gets `Not sure which command? Ask for the task: gabier help --for="<task>"`. A command whose operation the
language server declined or failed on (`language-server-not-extractable`, `language-server-not-movable`, `language-server-request-failed`, `editing-no-such-code-action`...)
gets `Usage and other ways: gabier help <command>`, with the command that was run.

`gabier help` lists the commands and `gabier help <command>` explains one, as does `gabier <command> --help` (or `-h`):
`gabier help agents` prints the lines to paste in the instructions of a coding agent; see help.
`gabier init-agent <skill|rule|snippet>` writes them into the project as a skill, a rule or a block of `AGENTS.md`, with no
daemon; see init-agent. Its refusals (`init-agent-file-exists`, `init-agent-unknown-command`...) end
with the same pointer line, `Usage and other ways: gabier help init-agent`.

The JSON object follows the data model of [RFC 9457](https://www.rfc-editor.org/rfc/rfc9457) (problem details)
without its HTTP side: `type` (a URI that is not meant to be resolved, `urn:gabier:error:<key>`), `title`, `detail`,
and the extensions `key` and `parameters` (the machine-readable cause, as strings). It has no `status` member and
no `application/problem+json` media type. `title` and `detail` are English text. An error that gabier does not
know is reported as the generic `internal-server-error`, without its message, its cause or a stack trace (the daemon writes
its cause to its log, see [the daemon](daemon.md)).

**Starting ahead of the first command.** `gabier start` starts the daemon of the project and jdtls and answers at once;
`gabier start --wait [--timeout=<seconds>]` answers when jdtls is ready, writing where jdtls is on the standard error while
it waits (never on the standard output). Its refusals, `jdtls-start-failed` and `jdtls-start-timeout`, are problem
objects like the others, with exit code 1. See start.

## How the cli is built

An operation the daemon serves is declared once, in `eu.gabier.cli.domain.Operations`: its method, summary, notes,
refusals and typed parameters (`Operation`, `Parameter`; a position is counted from 1 there). The command line keeps only
what is its own, in the `Command` of the command (`eu.gabier.cli.infrastructure.primary`): the usage line, the example,
and the operations it runs (`rename` runs two). `gabier help` prints what the operations say; a test
(`OperationParametersTest`) fails when the parameters of an operation, those of the usage line and the row of
[the protocol](protocol.md) disagree. A new operation is declared in `Operations`
([add-daemon-method](../.claude/skills/add-daemon-method/SKILL.md), step 5).


The cli (`modules/cli`, package `eu.gabier.cli`) is a hexagon. The command line is its primary adapter, in
`eu.gabier.cli.infrastructure.primary` (`CommandLine`, the commands `Rename`, `Diagnostics`... and their tests); only `Gabier`,
the entry point and composition root, stays in `eu.gabier.cli`. The commands
read the command line (`Arguments`, `--json`) and print: a command is reduced to "words to named values" and "result to
output", and runs its operation through the one entry point of the application, `OperationRunner.run(operation, named
values)` (`eu.gabier.cli.application`), which an `Invocation` hands them with the arguments and the output. The runner
checks the values against the descriptor, sends the positions from 0, asks the port `Daemon` of `eu.gabier.cli.domain` (a
method with string parameters in, the members of its result out, a refusal thrown as a `DaemonRefusal`) and decodes the
answer into its `protocol` type (`OperationResult`). The adapter of the port,
`SocketDaemon`, is in `eu.gabier.cli.infrastructure.secondary` with what talks on the socket and starts the daemon
(`DaemonClient`, `DaemonLauncher`, `DaemonException`, `WaitNotice`); `Gabier` builds it and hands it to `CommandLine`, and no other class
outside that package names it (`HexagonalArchTest`). The text of a result (`ChangedFiles`, `FileDiagnostics`, `FoundReferences`,
`CodeActions`) is a pure function of the result, `ResultText` in `eu.gabier.cli.application`: the commands only print its
lines. A second front end takes the same port and the same text: the MCP server, `gabier mcp`, is a second primary adapter in
`eu.gabier.cli.infrastructure.primary.mcp` (JDK and `Json` only; one JSON-RPC message per line on the standard input and
output, nothing else on the output). `tools/list` generates one tool per descriptor of `Operations` except `start` and `stop`, which are operations of the
daemon and not tools (`Tools`, `NOT_TOOLS`: the server starts the daemon itself), so a parameter added to an operation shows in the schema of its tool with no other file edited; `tools/call`
(`ToolCalls`) runs the operation through the same `OperationRunner`, in the project of the file it names, or of the folder
given as `project` to an operation that names none: the server is not run in one folder, so `ProjectOperations`
(`eu.gabier.cli.application`) refuses a relative path, a call whose files are in two projects and a call that says neither a
file nor a `project`, finds the project with the port `Projects` (`eu.gabier.cli.domain`, adapter `SocketProjects`, the
nearest folder with a `.git`) and gives the runner the daemon of that project; `ToolCalls` then gives the text of `ResultText`
in `content` and the result of the daemon in `structuredContent`, a refusal being a result with `isError` that holds the problem and the pointer of
`Problems` (`eu.gabier.cli.application`, which the command line uses too); the page of
the command is [mcp](commands/mcp.md). The server tells the host how to use the tools in the `instructions` of its
handshake, the resource `mcp-instructions.md` (`McpInstructions`, beside `agents.md`, kept by the native image), and its
first handshake begins a `WarmUp`, which starts the daemon in a background thread (as `gabier start` does) so that jdtls
imports the project while the host loads the tools: a failure to start is logged on the standard error and fails neither
the handshake nor the call, which meets the same failure by itself, and a call waits for the start that runs so as not to
launch a second daemon. A call that asks the daemon runs in a thread of its own (`Calls`), so that the server goes on
reading while it waits: `ping` and `status` are answered meanwhile, a call that carries a `progressToken` is told where
jdtls is, a call that waits too long is a failed call (`daemon-timeout`) and `notifications/cancelled` ends one (see
[Calls that wait](commands/mcp.md#calls-that-wait)). The guide of the improvements
(`gabier help guide`, `docs/improve.md`) is below the command line too: `Guide`, `GuideSection`, `GuideSections` and the
`ranking` package are in `eu.gabier.cli.domain`, the answer to a question (`help --for`) is `AskTheGuide.answer` in
`eu.gabier.cli.application` (the text of the answer is `GuideText` there), and the command line only reads the resource
(`GuideTopic`) and adds its own pointer to the answer (`HelpText`). The MCP server asks it the same way for its tool
`guide`, which is no operation of the daemon: it is declared in the adapter (`Tools`), takes the guide as a
`McpServer.Backend` beside the runner of the operations, and asks no daemon; the domain and the application have no
descriptor for it and do not know the word MCP.

## Text in a terminal

In text, the file and the message are shown with the characters a terminal obeys or does not show written as `\uXXXX`
escapes (`\u{XXXXX}` beyond the basic plane) and each backslash doubled, so that a message quoting source text cannot
drive the terminal, fake a line or hide behind a blank. Escaped: the control characters (C0, DEL, C1), the line and
paragraph separators (U+2028, U+2029), the format characters (bidirectional controls, zero-width characters, tag
characters), every space separator but the space (the no-break space U+00A0, U+1680, U+2000 to U+200A, U+202F, U+205F,
U+3000), the Hangul fillers (U+115F, U+1160, U+3164, U+FFA0), the braille blank U+2800, the combining grapheme joiner
U+034F, the variation selectors (U+FE00 to U+FE0F, U+E0100 to U+E01EF) and an unpaired surrogate. Kept as they are: the
space (U+0020), and every other character, such as an accent, an ideograph or an emoji. The same goes for every text
the cli prints from what the daemon or the user gave: the problem of a refusal, and the whole line of `gabier status`.
With `--json` the text is the exact one, and JSON escapes only what it must plus DEL and U+0080 to U+009F (written
`\u007f`, `\u009b`...), so that the C0, DEL and C1 controls of the JSON do not drive a terminal (the other characters above are written as they are in `--json`).

The commands are in [Capabilities](../README.md#capabilities); the daemon they talk to is in [The daemon](daemon.md) and the language they use with it in [Protocol](protocol.md).

## Exit codes

The exit code is derived from the problem. These codes are stable, for `gabier` and for `gabier-daemon`.

| Code | Meaning                                                                                                   |
| ---- | --------------------------------------------------------------------------------------------------------- |
| 0    | Success.                                                                                                  |
| 1    | Internal error: gabier failed (a bug, or the environment), the request was not at fault.                  |
| 2    | Request refused: a usage error, no daemon running, a socket path too long, any refusal of a request.      |
| 3    | `gabier test` ran the tests and some failed: an answer, not a refusal, so no problem has this code.       |
