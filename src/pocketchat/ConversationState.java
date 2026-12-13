package pocketchat;

import java.util.HashMap;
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

    public synchronized void edit(String text) {
        draft = Objects.requireNonNull(text, "text");
        revision++;
    }

    public synchronized String draft() { return draft; }
    public synchronized Delivery delivery() { return delivery; }

    /** Returns null for a blank draft, an unresolved send or a second tap. */
    public synchronized Attempt begin() {
        if (delivery != Delivery.READY || blank(draft)) return null;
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
            if (cp > 0x20 && !Character.isWhitespace(cp) && !Character.isSpaceChar(cp)) {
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

    /** Allocate one store per authenticated account and server. */
    public static final class Store {
        private final Map<String, Map<String, ConversationState>> profiles = new HashMap<>();

        public synchronized ConversationState get(String profile, String session) {
            if (profile == null || !profile.matches("[A-Za-z0-9_-]{1,64}") || profile.equals("all")) {
                throw new IllegalArgumentException("Invalid profile");
            }
            if (session == null || blank(session)) {
                throw new IllegalArgumentException("Session required");
            }
            Map<String, ConversationState> sessions = profiles.get(profile);
            if (sessions == null) {
                sessions = new HashMap<>();
                profiles.put(profile, sessions);
            }
            ConversationState state = sessions.get(session);
            if (state == null) {
                state = new ConversationState();
                sessions.put(session, state);
            }
            return state;
        }

        /** Detach stored chats at logout. Callers must also discard their references. */
        public synchronized void clear() { profiles.clear(); }
    }
}
