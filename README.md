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

Skip the first command if the directory exists. A successful test run ends with `Checks passed: 52`. The example simulates a dropped connection and a late receipt.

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

## Android integration

Use `chat.canBegin()` to enable the send button. Always call `begin()` on tap and check its result because the state may have changed.

Capture the chat object when dictation starts. Pass the final transcript to that same object's `appendDraft(text)`, even if the user switches chats. Update the editor only if it still displays that chat. Avoid feeding programmatic UI updates back into `edit`.

- A null or blank result returns false and leaves the draft unchanged.
- A valid result replaces a blank draft or adds a new line to the existing text. It never triggers a send.
- An acknowledgement arriving first clears the unchanged sent draft. If dictation arrives first, the full edited draft survives the acknowledgement. Let the user review it before sending again.

On logout, stop callbacks and call `store.clear()`. This discards stored drafts and active attempts. Old chat objects ignore edits and receipts, `canBegin()` returns false and `begin()` returns null. A new lookup creates a fresh chat. Keep callbacks tied to their original chat object so a late callback cannot acquire a fresh one.

## Find unfinished conversations

Use `store.pending("work")` to build a local list of conversations that might be missing from the current page of server history. The result contains only session IDs for that profile, in the order they were first opened in this store. A session qualifies when it has a nonblank draft or an unresolved send. Even if the user clears the editor after a timeout, the session remains listed until its delivery is resolved.

The list is immutable. Refresh it after edits and receipts, and discard it on logout. The store serializes this lookup with `clear()` and samples each chat separately. Individual chats may change as the list is built. Check the current chat state before acting. Listing a session never resends a message, unlocks a chat or contacts a server.

## Read history

- `HistoryRows.visible` expects rows from one conversation. It keeps user and assistant messages with kind empty, `message` or `conversation`. For positive, monotonic server IDs it keeps the first visible occurrence and orders by ID. With any missing ID it preserves input order and keeps all unkeyed rows. Supply finalized rows because streaming edits need their own merge logic.
- `HistoryReadState` is optional for servers that create history lazily. It treats HTTP 404 as expected only for a newly created session before its first successful history read. Use a bounded retry policy in the caller.

## Limits and testing

The state is local to one process. It cannot provide exactly-once delivery across restarts, devices or independent clients. Use server-side idempotency and reconciliation where available. No networking, logging or persistent storage is built in.

Each chat serializes draft changes, send attempts, receipts and invalidation on one lock. During `clear()`, the store blocks lookups and invalidates each chat under its lock. When the call returns, all previous chats are inactive. Requests already handed to a transport can still arrive. Release any copies of drafts and attempt objects kept by the UI or transport.

Tests cover concurrent taps, late and stale receipts, edits during sends, profile isolation, new sessions and repeated history. For a useful bug report, provide a minimal event sequence, expected and actual state, and Java version. Use invented text and identifiers only.

For offline CI with JDK 17 and 21 already installed, set `JAVA17_HOME` and `JAVA21_HOME` and run the following in a POSIX shell.

```sh
set -eu
mkdir -p build
for jdk in "$JAVA17_HOME" "$JAVA21_HOME"; do
    classes=$(mktemp -d build/check.XXXXXX)
    "$jdk/bin/java" -m jdk.compiler/com.sun.tools.javac.Main -Xlint:all -Werror -encoding UTF-8 -d "$classes" @sources.txt
    "$jdk/bin/java" -cp "$classes" ReliabilityTests
    "$jdk/bin/java" -cp "$classes" InterruptedSend
done
```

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
