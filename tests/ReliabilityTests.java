import pocketchat.ConversationState;
import pocketchat.ConversationState.Attempt;
import pocketchat.ConversationState.Store;
import pocketchat.HistoryReadState;
import pocketchat.HistoryRows;
import pocketchat.HistoryRows.Row;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import static pocketchat.ConversationState.Delivery.*;

public final class ReliabilityTests {
    private static int passed;

    private static void test(String name, boolean result) {
        if (!result) throw new AssertionError(name);
        System.out.println("PASS " + name);
        passed++;
    }

    private static void mustReject(String name, Runnable operation) {
        try {
            operation.run();
        } catch (IllegalArgumentException expected) {
            test(name, true);
            return;
        }
        throw new AssertionError(name);
    }

    private static void drafts() {
        ConversationState chat = new ConversationState();
        chat.edit("  \t\n");
        test("Blank input", !chat.canBegin() && chat.begin() == null && chat.delivery() == READY);
        chat.edit("\u2003\u00a0\u202f");
        test("Unicode spaces alone cannot start a send", !chat.canBegin() && chat.begin() == null);
        chat.edit("\u0085");
        test("Unicode next line alone is blank", !chat.canBegin() && chat.begin() == null
                && !chat.appendDraft("\u0085"));
        chat.edit("first");
        Attempt first = chat.begin();
        test("One outstanding attempt", chat.begin() == null && chat.delivery() == SENDING);
        chat.edit("second");
        test("Edit while sending", first.text.equals("first") && chat.accepted(first)
                && chat.draft().equals("second"));
        Attempt second = chat.begin();
        chat.edit("intermediate");
        chat.edit("second");
        test("Equal text with a new revision", chat.accepted(second) && chat.draft().equals("second"));
        Attempt third = chat.begin();
        chat.uncertain(second);
        test("A null rejection cannot unlock an active attempt", !chat.rejected(null)
                && chat.delivery() == SENDING);
        test("Stale callbacks", !chat.accepted(first) && !chat.rejected(second)
                && chat.delivery() == SENDING);
        test("Acceptance clears unchanged text exactly once",
                chat.accepted(third) && chat.draft().isEmpty() && !chat.accepted(third));
        test("Null receipt is inert", !chat.accepted(null) && !chat.rejected(null));
    }

    private static void dictation() {
        ConversationState chat = new ConversationState();
        test("Empty dictation ignored", !chat.appendDraft(null) && !chat.appendDraft("")
                && !chat.appendDraft("\t\u00a0\u2003") && chat.draft().isEmpty());
        chat.edit("\u2003");
        test("First dictation replaces blank input", chat.appendDraft("first")
                && chat.draft().equals("first") && chat.canBegin());
        test("Dictation on its own line", chat.appendDraft("second")
                && chat.draft().equals("first\nsecond"));
        Attempt sent = chat.begin();
        test("Ignored input leaves revision untouched", !chat.canBegin()
                && !chat.appendDraft("\u202f") && chat.accepted(sent) && chat.draft().isEmpty());
        chat.edit("question");
        Attempt pending = chat.begin();
        test("Dictation before receipt", chat.appendDraft("detail")
                && !chat.canBegin() && pending.text.equals("question") && chat.accepted(pending)
                && chat.draft().equals("question\ndetail") && chat.canBegin());
        Attempt next = chat.begin();
        chat.uncertain(next);
        test("Dictation during timeout", chat.appendDraft("more") && !chat.canBegin()
                && chat.delivery() == UNCERTAIN && chat.begin() == null && chat.accepted(next)
                && chat.draft().equals("question\ndetail\nmore"));
        Attempt last = chat.begin();
        test("Dictation after receipt", chat.accepted(last) && chat.appendDraft("next")
                && chat.draft().equals("next") && chat.canBegin());
    }

    private static void recovery() {
        Store store = new Store();
        ConversationState a = store.get("work", "1");
        ConversationState b = store.get("work", "2");
        ConversationState c = store.get("home", "1");
        a.edit("request");
        Attempt sent = a.begin();
        a.uncertain(sent);
        b.edit("request");
        c.edit("request");
        Attempt bSent = b.begin();
        test("Foreign receipt rejected while sending", !b.accepted(sent) && b.delivery() == SENDING);
        test("Profile and session isolation", bSent != null && c.begin() != null
                && a.begin() == null && !a.accepted(bSent));
        test("Navigation cannot unlock", store.get("work", "1") == a && a.delivery() == UNCERTAIN);
        HistoryRows.visible(Arrays.asList(new Row(9, "user", "request", "message")));
        test("Matching history cannot confirm delivery", a.delivery() == UNCERTAIN);
        a.edit("new draft");
        test("Late receipt keeps later draft", a.accepted(sent) && a.delivery() == READY
                && a.draft().equals("new draft"));
        Attempt next = a.begin();
        a.uncertain(next);
        test("Definite rejection preserves text", a.rejected(next) && a.delivery() == READY
                && a.draft().equals("new draft"));
        Attempt retry = a.begin();
        test("Explicit retry gets new identity", retry != null && retry != next
                && !a.accepted(next) && a.delivery() == SENDING);
        a.uncertain(retry);
        test("Late acceptance clears unchanged draft", a.accepted(retry) && a.draft().isEmpty());
        a.edit("unsent");
        store.clear();
        test("Logout clears every profile and session",
                a.draft().isEmpty() && b.draft().isEmpty() && c.draft().isEmpty());
        b.edit("old callback");
        b.uncertain(bSent);
        test("Detached chat ignores input and callbacks", !b.appendDraft("late text")
                && b.draft().isEmpty() && !b.canBegin() && b.begin() == null && !b.rejected(bSent));
        test("Logout detaches old states", store.get("work", "2") != b
                && store.get("work", "2").draft().isEmpty());
        ConversationState reopened = store.get("work", "2");
        reopened.edit("new account draft");
        Attempt newAttempt = reopened.begin();
        test("Receipt after logout cannot affect another login",
                !reopened.accepted(bSent) && !b.accepted(bSent)
                && reopened.draft().equals("new account draft")
                && reopened.delivery() == SENDING && reopened.accepted(newAttempt));
        mustReject("Unicode blank session", () -> store.get("work", "\u2003\u00a0"));
        mustReject("Blank session", () -> store.get("work", "  "));
        mustReject("Reserved profile", () -> store.get("all", "1"));
    }

    private static void pendingSessions() {
        Store store = new Store();
        test("Unused profile has no pending sessions", store.pending("work").isEmpty());
        mustReject("Pending rejects null profile", () -> store.pending(null));
        mustReject("Pending rejects invalid profile", () -> store.pending("one/two"));
        mustReject("Pending rejects reserved profile", () -> store.pending("all"));
        ConversationState a = store.get("work", "z");
        ConversationState b = store.get("work", "a");
        store.get("home", "other").edit("hidden");
        store.get("home", "z").edit("hidden");
        a.edit("\u00a0\u0085\u202f");
        test("Pending skips blank drafts and other profiles", store.pending("work").isEmpty());
        b.edit("second");
        a.appendDraft("first");
        store.get("work", "z");
        List<String> snapshot = store.pending("work");
        test("Pending lists IDs once in first-open order", snapshot.equals(Arrays.asList("z", "a")));
        boolean immutable = false;
        try {
            snapshot.set(0, "changed");
        } catch (UnsupportedOperationException expected) {
            immutable = true;
        }
        test("Pending IDs are immutable", immutable);
        Attempt sent = a.begin();
        a.edit("");
        b.edit("");
        test("An in-flight send stays visible with an empty draft",
                store.pending("work").equals(Arrays.asList("z")) && a.delivery() == SENDING);
        a.uncertain(sent);
        test("An uncertain send stays visible without unlocking",
                store.pending("work").equals(Arrays.asList("z")) && a.delivery() == UNCERTAIN);
        test("Receipt removes a resolved send from pending",
                a.accepted(sent) && store.pending("work").isEmpty());
        b.edit("keep");
        Attempt rejected = b.begin();
        test("Rejected draft is still pending",
                b.rejected(rejected) && store.pending("work").equals(Arrays.asList("a")));
        store.clear();
        b.edit("stale");
        test("Clearing the store isolates the next account",
                store.pending("home").isEmpty() && store.pending("work").isEmpty()
                && snapshot.equals(Arrays.asList("z", "a")));
    }

    private static void races() throws Exception {
        ExecutorService workers = Executors.newFixedThreadPool(3);
        try {
            int preservedEdits = 0;
            int invalidatedChats = 0;
            int isolatedLists = 0;
            for (int i = 0; i < 100; i++) {
                Store store = new Store();
                ConversationState chat = store.get("home", "1");
                chat.edit("sent");
                Attempt sent = chat.begin();
                CountDownLatch start = new CountDownLatch(1);
                Future<Boolean> ack = workers.submit(() -> {
                    start.await();
                    return chat.accepted(sent);
                });
                Future<Boolean> voice = workers.submit(() -> {
                    start.await();
                    return chat.appendDraft("voice");
                });
                Future<Boolean> typed = workers.submit(() -> {
                    start.await();
                    return chat.appendDraft("second");
                });
                start.countDown();
                boolean accepted = ack.get(5, TimeUnit.SECONDS);
                boolean appendedVoice = voice.get(5, TimeUnit.SECONDS);
                boolean appendedSecond = typed.get(5, TimeUnit.SECONDS);
                if (accepted && appendedVoice && appendedSecond && chat.canBegin()
                        && Arrays.asList("sent\nvoice\nsecond", "sent\nsecond\nvoice",
                                "voice\nsecond", "second\nvoice").contains(chat.draft())) {
                    preservedEdits++;
                }

                Attempt last = chat.begin();
                store.get("work", "1").edit("one");
                store.get("work", "2").edit("two");
                CountDownLatch logout = new CountDownLatch(1);
                Future<?> clear = workers.submit(() -> {
                    logout.await();
                    store.clear();
                    return null;
                });
                Future<?> callback = workers.submit(() -> {
                    logout.await();
                    chat.uncertain(last);
                    chat.accepted(last);
                    chat.edit("late edit");
                    chat.appendDraft("late dictation");
                    chat.begin();
                    return null;
                });
                Future<List<String>> listing = workers.submit(() -> {
                    logout.await();
                    return store.pending("work");
                });
                logout.countDown();
                clear.get(5, TimeUnit.SECONDS);
                callback.get(5, TimeUnit.SECONDS);
                List<String> ids = listing.get(5, TimeUnit.SECONDS);
                if ((ids.isEmpty() || ids.equals(Arrays.asList("1", "2")))
                        && store.pending("work").isEmpty()) isolatedLists++;
                if (last != null && chat.draft().isEmpty() && !chat.canBegin() && chat.begin() == null
                        && !chat.accepted(last) && !chat.rejected(last) && store.get("home", "1") != chat) {
                    invalidatedChats++;
                }
            }
            test("Concurrent dictations and receipt preserve both edits", preservedEdits == 100);
            test("Racing logout prevents stale callbacks from restoring a draft", invalidatedChats == 100);
            test("Pending cannot observe a partial logout", isolatedLists == 100);
        } finally {
            workers.shutdownNow();
        }
    }

    private static void history() {
        Row one = new Row(1, "assistant", "ok", "");
        Row two = new Row(2, "assistant", "ok", "conversation");
        Row hidden = new Row(1, "user", "internal", "internal_notification");
        Row system = new Row(3, "system", "note", "message");
        Row unknown = new Row(0, "user", "ok", "message");
        List<Row> ordered = HistoryRows.visible(Arrays.asList(two, hidden, one, two, system));
        test("Stable IDs, filtering and equal text", ordered.equals(Arrays.asList(one, two)));
        List<Row> mixed = HistoryRows.visible(Arrays.asList(two, unknown, unknown, one, two));
        test("Unknown IDs preserve order and repeats", mixed.equals(Arrays.asList(two, unknown, unknown, one)));
        HistoryReadState fresh = new HistoryReadState(true);
        test("Missing first history", fresh.expectedMissing(404) && !fresh.expectedMissing(401)
                && !fresh.expectedMissing(500) && !new HistoryReadState(false).expectedMissing(404));
        fresh.readSucceeded();
        test("Missing history after first read", !fresh.expectedMissing(404));
    }

    private static void concurrency() throws Exception {
        Store store = new Store();
        store.get("home", "1").edit("once");
        ExecutorService workers = Executors.newFixedThreadPool(8);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Attempt>> results = new ArrayList<>();
        try {
            for (int i = 0; i < 100; i++) {
                results.add(workers.submit(() -> {
                    start.await();
                    return store.get("home", "1").begin();
                }));
            }
            start.countDown();
            int sends = 0;
            for (Future<Attempt> result : results) {
                if (result.get(5, TimeUnit.SECONDS) != null) sends++;
            }
            test("One of 100 competing sends starts", sends == 1);
        } finally {
            workers.shutdownNow();
        }
    }

    public static void main(String[] args) throws Exception {
        drafts();
        dictation();
        recovery();
        pendingSessions();
        history();
        concurrency();
        races();
        System.out.println("Checks passed: " + passed);
    }
}
