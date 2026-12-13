# Contributing to Pocket Chat Core

Run the offline checks in [README.md](README.md) before submitting a change.

## Report a problem

Use synthetic messages and session names. Include the Java version, a minimal sequence of calls, the state you expected, and the state you observed. Describe whether an acknowledgement identified the exact request. Keep account details, real transcripts and server addresses private.

For instance, a useful scenario is to send a message, edit the draft, lose the connection, and then receive a late acknowledgement for the first message. The edited draft should survive.

## Propose a change

1. Reproduce the behavior in `tests/ReliabilityTests.java` and confirm the check fails before the fix.
2. Keep the library independent of UI frameworks and network transports.
3. Run the tests and the example. Update the documented check count and behavior when needed.
4. Explain the user-visible impact and any changes to public methods.

When changing concurrency behavior, use explicit coordination and bounded waits. Keep the checks independent of network timing.
