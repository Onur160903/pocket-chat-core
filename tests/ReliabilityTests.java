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
        test("Blank input", chat.begin() == null && chat.delivery() == READY);
        chat.edit("\u2003\u00a0\u202f");
        test("Unicode spaces alone cannot start a send", chat.begin() == null);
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
        store.clear();
        test("Logout detaches old states", store.get("work", "2") != b
                && store.get("work", "2").draft().isEmpty());
        ConversationState reopened = store.get("work", "2");
        reopened.edit("new account draft");
        Attempt newAttempt = reopened.begin();
        test("Receipt after logout cannot affect another login",
                !reopened.accepted(bSent) && b.accepted(bSent)
                && reopened.draft().equals("new account draft")
                && reopened.delivery() == SENDING && reopened.accepted(newAttempt));
        mustReject("Unicode blank session", () -> store.get("work", "\u2003\u00a0"));
        mustReject("Blank session", () -> store.get("work", "  "));
        mustReject("Reserved profile", () -> store.get("all", "1"));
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
        recovery();
        history();
        concurrency();
        System.out.println("Checks passed: " + passed);
    }
}
