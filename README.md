# Pocket Chat Core

Java building blocks for mobile chat clients. If a phone loses its connection just after sending a request, a second tap could start the same job twice. The client can block another send for that conversation while keeping the next draft intact.

The three classes in `src/pocketchat` use the Java standard library. The included checks and example run offline without an Android SDK, account or model.

## Run locally

From the directory containing this file, use a JDK such as OpenJDK 21. In PowerShell, Bash or Command Prompt run the following commands in order.

```sh
mkdir build
javac -encoding UTF-8 -d build "@sources.txt"
java -cp build ReliabilityTests
java -cp build InterruptedSend
```

Skip the first command if the directory exists. A successful test run ends with `Checks passed: 27`. The example simulates a dropped connection and a late receipt.

```text
After timeout: UNCERTAIN
Second send blocked: true
After receipt: READY
New draft preserved: Include the two biggest risks.
```

## Example

A customer types a follow-up before the first receipt arrives. Keep the attempt with the outgoing request and pass it back only when that request receives an authoritative answer.

```java
ConversationState.Store store = new ConversationState.Store();
ConversationState chat = store.get("work", "issue-42");
chat.edit("Review the patch.");
ConversationState.Attempt attempt = chat.begin();
if (attempt != null) {
    chat.edit("Include a regression test.");
    chat.uncertain(attempt);  // Connection drops.
    chat.accepted(attempt);   // The server later acknowledges this exact request.
    System.out.println(chat.draft());  // Include a regression test.
}
```

See the [complete runnable example](examples/InterruptedSend.java).

## Integrate a send

Create one `ConversationState.Store` per signed-in account and server. Share it across views. Use a stable profile key (1–64 ASCII letters, digits, underscores or hyphens, excluding the reserved value `all`) and a nonblank session key. Acquire the chat through `store.get(profile, session)`. Call `edit` when the user changes the text. Keep the attempt object with the outbound request until that request is resolved.

| Client event | Method | State and effect |
| --- | --- | --- |
| Tap send | `begin()` | A nonblank draft in READY becomes SENDING. Send the returned attempt's text only if the result is non-null. |
| Connection lost | `uncertain(attempt)` | UNCERTAIN blocks retries in that chat. Other chats stay usable. |
| Server confirms acceptance | `accepted(attempt)` | READY. Clears only the exact draft revision sent. |
| Server confirms rejection | `rejected(attempt)` | READY. Retains the current draft. A new send requires explicit action. |
| Another chat or an old request replies | Pass its own attempt to the matching chat | Each state ignores unrelated attempt objects. |

A late receipt must identify the original request reliably. An identical line in a transcript provides no such evidence. If there is no trustworthy receipt, keep the attempt unresolved and explain the uncertainty in the UI. Acceptance says nothing about whether an agent finished a task.

## Read history

- `HistoryRows.visible` expects rows from one conversation. It keeps user and assistant messages with kind empty, `message` or `conversation`. For positive, monotonic server IDs it keeps the first visible occurrence and orders by ID. With any missing ID it preserves input order and keeps all unkeyed rows. Supply finalized rows because streaming edits need their own merge logic.
- `HistoryReadState` is optional for servers that create history lazily. It treats HTTP 404 as expected only for a newly created session before its first successful history read. Use a bounded retry policy in the caller.

## Limits and testing

The state is local to one process. It cannot provide exactly-once delivery across restarts, devices or independent clients. Use server-side idempotency and reconciliation where available. On logout detach the store with `clear()`, discard outstanding references and close transport callbacks. Stored conversations consume memory until detached. No networking, logging or storage is built in.

Tests cover concurrent taps, late and stale receipts, edits during sends, profile isolation, new sessions and repeated history. For a useful bug report, provide a minimal event sequence, expected and actual state, and Java version. Use invented text and identifiers only.

## Using the library

Copy the three files from [src/pocketchat](src/pocketchat) into the matching package in your Java source directory. Use `import pocketchat.ConversationState;` for the example above. To build a local library JAR with a JDK, run these commands from the repository root.

```sh
javac -encoding UTF-8 -d build "@library.txt"
jar --create --file pocket-chat-core.jar -C build pocketchat -C . LICENSE
```

This builds only library classes and the license. For Android, compile the sources with your project's toolchain.

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md) for reproduction steps and test expectations. Changes are listed in [CHANGELOG.md](CHANGELOG.md).

## License

[MIT](LICENSE)
