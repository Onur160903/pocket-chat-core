package pocketchat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * One live conversation. State is in memory only. Use the same Store for all
 * views in one signed-in account on one server. Keep the attempt with the RPC.
 */
public final class ConversationState {
    public enum Delivery { READY, SENDING, UNCERTAIN }

    /** Opaque identity for one send. Tokens from other sends cannot resolve it. */
    public static final class Attempt {
        public final String text;
        private final long revision;
        private Attempt(String text, long revision) {
            this.text = text;
            this.revision = revision;
        }
    }

    private String draft = "";
    private long revision;
    private Delivery delivery = Delivery.READY;
    private Attempt active;
    private boolean invalidated;

    public synchronized void edit(String text) {
        if (invalidated) return;
        draft = Objects.requireNonNull(text, "text");
        revision++;
    }

    /** Append a dictation as one edit. Blank results leave the revision unchanged. */
    public synchronized boolean appendDraft(String text) {
        if (invalidated || text == null || blank(text)) return false;
        draft = blank(draft) ? text : draft + "\n" + text;
        revision++;
        return true;
    }

    public synchronized String draft() { return draft; }
    public synchronized Delivery delivery() { return delivery; }

    /** A UI hint only. The send action must still check the result of begin(). */
    public synchronized boolean canBegin() {
        return !invalidated && delivery == Delivery.READY && !blank(draft);
    }

    /** Returns null for a detached chat, a blank draft or an unresolved send. */
    public synchronized Attempt begin() {
        if (!canBegin()) return null;
        active = new Attempt(draft, revision);
        delivery = Delivery.SENDING;
        return active;
    }

    /** Use only for a correlated acknowledgement. This includes late replies. */
    public synchronized boolean accepted(Attempt attempt) {
        if (active == null || active != attempt) return false;
        if (revision == attempt.revision) {
            draft = "";
            revision++;
        }
        finish();
        return true;
    }

    /** Use only when the server definitely rejected this specific attempt. */
    public synchronized boolean rejected(Attempt attempt) {
        if (active == null || active != attempt) return false;
        finish();
        return true;
    }

    /** A timeout alone cannot establish whether the message reached the server. */
    public synchronized void uncertain(Attempt attempt) {
        if (active == attempt && delivery == Delivery.SENDING) {
            delivery = Delivery.UNCERTAIN;
        }
    }

    private static boolean blank(String text) {
        for (int i = 0; i < text.length();) {
            int cp = text.codePointAt(i);
            // Unicode NEXT LINE is absent from both Java whitespace predicates.
            if (cp > 0x20 && cp != 0x85 && !Character.isWhitespace(cp) && !Character.isSpaceChar(cp)) {
                return false;
            }
            i += Character.charCount(cp);
        }
        return true;
    }

    private void finish() {
        active = null;
        delivery = Delivery.READY;
    }

    // Store takes the store lock first, then one chat lock. No chat calls back into Store.
    private synchronized boolean hasPendingWork() {
        return delivery != Delivery.READY || !blank(draft);
    }

    private synchronized void invalidate() {
        invalidated = true;
        draft = "";
        finish();
    }

    /** Allocate one store per authenticated account and server. */
    public static final class Store {
        private final Map<String, Map<String, ConversationState>> profiles = new HashMap<>();

        private static void validateProfile(String profile) {
            if (profile == null || !profile.matches("[A-Za-z0-9_-]{1,64}") || profile.equals("all")) {
                throw new IllegalArgumentException("Invalid profile");
            }
        }

        public synchronized ConversationState get(String profile, String session) {
            validateProfile(profile);
            if (session == null || blank(session)) {
                throw new IllegalArgumentException("Session required");
            }
            Map<String, ConversationState> sessions = profiles.get(profile);
            if (sessions == null) {
                sessions = new LinkedHashMap<>();
                profiles.put(profile, sessions);
            }
            ConversationState state = sessions.get(session);
            if (state == null) {
                state = new ConversationState();
                sessions.put(session, state);
            }
            return state;
        }

        /**
         * Immutable list of session IDs with drafts or unresolved sends, in first-open order.
         * Each chat is sampled under its own lock. Discard old lists when switching accounts.
         */
        public synchronized List<String> pending(String profile) {
            validateProfile(profile);
            Map<String, ConversationState> sessions = profiles.get(profile);
            if (sessions == null) return Collections.emptyList();
            List<String> ids = new ArrayList<>();
            for (Map.Entry<String, ConversationState> entry : sessions.entrySet()) {
                if (entry.getValue().hasPendingWork()) ids.add(entry.getKey());
            }
            return Collections.unmodifiableList(ids);
        }

        /** Invalidate every stored instance before allowing another lookup. */
        public synchronized void clear() {
            for (Map<String, ConversationState> sessions : profiles.values()) {
                for (ConversationState chat : sessions.values()) chat.invalidate();
            }
            profiles.clear();
        }
    }
}
