# GABIER_START_TIMEOUT is shown to reach jdtls, through the daemon's main

Opened: 28-11-2026 22:02
On hold: finding of the review of `28-11-2026-1801-jdtls-budget-15-minutes-and-settable`, no `Done when` point broken and no
real use yet (`.claude/rules/workflow.md`, "Value first"); the user lifts the hold.

A valid `GABIER_START_TIMEOUT` that is silently ignored would leave the budget at its default with no failing test.

Done when:
- [ ] A test starts the daemon through `Main` with a valid `GABIER_START_TIMEOUT` and shows that this value, not the
      default, is the budget `ProjectServer.jdtls` gives to jdtls (`Main.java:110`: `MainTest.StartTimeout` pins only
      the parse and the refusal).
- [ ] `ProjectServerTest.givesJdtlsFifteenMinutesToStartAndThenToAnswerEachRequestByDefault` asserts more than the constant
      (it is a tautology; the pass-through is in `givesJdtlsTheBudgetItWasGiven`), or is removed.
