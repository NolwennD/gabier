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
