Gabier changes Java through the language server of the project. Use its tools instead of editing Java as text.

- Before editing Java by hand, ask `guide` which tool does the change, with the task in English: it names the tool, or
  says that the language server does not offer it. The tools that change code: `rename`, `rename-token`, `move`,
  `inline`, `create`, `cleanup`, `organize-imports`, `extract-variable`, `extract-method`, `extract-constant`,
  `extract-field`, `move-type-to-file`,
  `change-signature`,
  `move-static-member`, `move-instance-method`, `apply-action`. A text edit is the last resort.
- A file is given by its absolute path (a relative path is refused: the server does not know the folder you work in), and
  the call acts on the project of that file, the worktree you entered included; the files of one call must be in one
  project. Every line and column is counted from 1, as an editor shows them.
- `status`, `diagnostics-all`, `affected-tests-changed`, `test` and `test-changed` name no file: give each of them
  project, the absolute path of the folder you work in (the root of the worktree you entered, if you entered one). The
  call is answered for the project that holds that folder, and is refused without it.
- Try a change that crosses files with dryRun set to true: it answers the change and writes nothing. Call it again with
  dryRun false to write.
- After a change, call `diagnostics` once with all the files that changed, and `organize-imports` after adding or
  removing a usage. `diagnostics-all` gives the Java files of the project that have a problem, the tests included, with no
  file to name: use it to see every error of the project, not after each change.
  No tool follows the errors while you edit, since a tool answers once: call `diagnostics` after each edit instead.
- To fix an error, or to rewrite code, list what the language server offers on a range with `actions`, then apply one by its
  title with `apply-action`. `references` lists where a symbol is used.
  `affected-tests` lists the test classes to run again after a change to Java files; it runs none.
  `affected-tests-changed` does it for what changed on disk since its last answer, with no file to name: call it after
  your edits (it answers once; a second call with no new edit lists nothing).
  `test` runs test classes you name, and `test-changed` runs the tests that what changed on disk affects, each in a JVM
  of its own with no Maven or Gradle, within the seconds you give as timeout: the answer is how many tests ran,
  passed, failed and were skipped, and for each failed test its class, method, message and the place in the project.
  Failing tests are an answer, not an error; a project whose class path has no JUnit Platform launcher is refused.
- The server starts the daemon of the project it was started in when it connects, and jdtls imports that project
  meanwhile. Another project, such as a worktree, gets its daemon from the first call that asks it. A call waits for the
  import, about a minute for a Gradle project; the server goes on answering meanwhile, and `status` answers at once with
  where jdtls is and what it is importing. `status` starts no daemon: for the project the server was started in,
  the connection has started one already, and a `status` that comes while that daemon is not listening yet fails with the
  key daemon-starting (call it again in a moment); for another project that no daemon serves it fails with the key
  daemon-not-running. A call that the daemon does not answer in 31 minutes ends as a failed call (the key daemon-timeout).
- `affected-tests-changed` and `test-changed` see only what changed since the daemon of the project started its language
  server. In a worktree you just entered, call `diagnostics-all` before you edit: it starts that daemon.
- A call that fails answers why (isError): read it before calling again.
