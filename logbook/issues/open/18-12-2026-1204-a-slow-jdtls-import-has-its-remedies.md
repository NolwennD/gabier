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
