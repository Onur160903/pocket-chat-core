import pocketchat.ConversationState;

public final class InterruptedSend {
    public static void main(String[] args) {
        ConversationState.Store store = new ConversationState.Store();
        ConversationState chat = store.get("personal", "chat-1");
        chat.edit("Summarize the report.");
        ConversationState.Attempt sent = chat.begin();
        chat.edit("Include the two biggest risks.");

        // Simulate transport loss after the request left the client.
        chat.uncertain(sent);
        System.out.println("After timeout: " + chat.delivery());
        System.out.println("Second send blocked: " + (chat.begin() == null));

        // A late receipt for this exact request arrives.
        chat.accepted(sent);
        System.out.println("After receipt: " + chat.delivery());
        System.out.println("New draft preserved: " + chat.draft());
    }
}
