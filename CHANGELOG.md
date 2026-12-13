# Changelog

## Unreleased

- Add `canBegin()` so a send button follows the same checks as `begin()`.
- Add `appendDraft(text)` to append dictation atomically without sending. Blank input leaves the draft revision unchanged.
- Invalidate old chat objects on `Store.clear()`. Late edits and receipts can no longer update them after logout.
- Extend the offline suite to 38 checks, including races between dictation, receipts and logout.

## 0.1.0

First standalone version of the Java conversation state helpers extracted from a mobile chat client.

- Track drafts by revision, profile and conversation.
- Block overlapping sends and keep uncertain requests pending until a reliable outcome arrives.
- Resolve late acknowledgements and definitive rejections by attempt identity.
- Filter repeated history rows by stable ID and preserve independent messages with identical text.
- Handle temporarily missing history for newly created conversations.
- Reject blank Unicode space sequences in drafts and session identifiers.
- Include 27 offline checks and a runnable interrupted-send example.

The library keeps state in memory. Server-side reconciliation remains the responsibility of the integrating client.
