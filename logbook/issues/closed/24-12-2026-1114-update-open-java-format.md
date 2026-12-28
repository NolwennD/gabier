# Update open-java-format to its new numbering

Opened: 24-12-2026 11:14
Depends on: 24-12-2026-1114-update-build-and-library-versions.md (the reformatting touches the same Java files), and the
bump of hk and of the tools (same `mise.toml` and `hk.pkl`).

Tidying asked by the user: the formatter leaves 2.98.x for the latest release of its own numbering, whose output differs.

Done when:
- `mise.toml` pins the latest stable release and `mise install` installs it;
- every Java file is formatted by it (`hk fix --all`, then `hk check --all` passes), with no other change to the code;
- the documentation that names the formatter or its style stays true;
- `bin/ci` green.

## Resolution

Done in 573f238: open-java-format 21.2.0 (2.98.x before), 9 Java files reformatted. The differences are continuation indents
and adjacent string literals joined on one line. The version strings left in `MiseRuntimesTest` and `DatedLinesTest` are
test data.

Checked: `hk check --all` passed locally; check `bin-ci` of the pull request green. No local `bin/ci`: the user asked to
push straight to a pull request, and the worker was stopped.

Not reviewed: formatting only, no behaviour touched.

Tokens:
- worker: 86076 (up to its last notification, stopped before its report)
- reviewer: none
- supervisor (from the launch of the worker): 19 calls, 7324 output, 16305 input and cache write (2845711 cache read
  apart); exchanges with the user: 1 message
