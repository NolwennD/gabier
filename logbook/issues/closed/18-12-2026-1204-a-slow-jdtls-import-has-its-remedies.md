# A slow jdtls import is explained with its remedies

Opened: 18-12-2026 12:04

An agent, or a person, whose project is long to import asks `gabier help --for` and learns what to change. Today the guide covers Maven plugins that run at import only; the choice of the JDK and the caches are in `docs/daemon.md`.

Done when:
- `gabier help --for` leads from "jdtls is slow to start" and "the import takes long" to the remedies (`GuideQuestionsTest`);
- pinning the JDK of the project is one of them;
- a Maven project that runs `frontend-maven-plugin` with corepack is covered: the front end is not installed nor built at import;
- the Gradle counterpart is looked for, on the plugins that install Node or run corepack, and the guide says what to do, or that there is nothing to do;
- the caches are covered: what gabier and the build tool already keep between two starts, and what a user can set up;
- the remedies are explained, not measured (decision of the user, 18-12-2026: they are known to work); names of goals, settings and tasks are read in the documentation or the source of their tool;
- `bin/ci` passes.

## Resolution

Done in `cfb870d` (pull request 85): the guide entry "An import that takes long, or jdtls that is slow to start", and the Maven plugin entry completed.

- The lifecycle mapping of the guide ignored the goal `npm` only, so a corepack project still installed Node at import (`install-node-and-corepack`). The goals and the `skip.*` properties were checked by the supervisor in the jar of `frontend-maven-plugin` 2.0.2.
- The Gradle and corepack remedies rest on reading documentation and sources: none was run, as decided. A choice of `extend-guide` ("observe before writing") was set aside for this ticket only.
- `bin/ci` of the worker on the commit: format, build, test, native, jdtls passed, release-install and release-notes skipped (no changed file reaches them). The check of the pull request passed.
- Not reviewed: small ticket, no production code (the guide and its tests).

Tokens:
- worker: 207680
- supervisor (the session over the period from the launch of the worker to the closing; each message counted once): 11 calls, 4977 output, 13417 input + cache write, 2254651 cache read; exchanges with the user: 0 messages
