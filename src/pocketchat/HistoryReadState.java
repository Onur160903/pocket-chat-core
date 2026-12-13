package pocketchat;

/** Optional helper for servers which materialize history after the first turn. */
public final class HistoryReadState {
    private boolean awaitingPersistence;

    public HistoryReadState(boolean justCreated) {
        awaitingPersistence = justCreated;
    }

    public synchronized boolean expectedMissing(int status) {
        return awaitingPersistence && status == 404;
    }

    public synchronized void readSucceeded() { awaitingPersistence = false; }
}
