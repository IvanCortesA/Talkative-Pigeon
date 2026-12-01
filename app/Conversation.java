/*
This class manages the messages displayed on the left panel in the chat screen.
Displaying the most recent messages under the name of the sender.
*/

import java.util.ArrayList;
import java.util.List;

public class Conversation {

    private final int id;
    private final String name;
    private String lastMessage = "";

    // ChatPanel reads this list to draw outgoing and incoming message bubbles.
    private final List<Message> messages = new ArrayList<>();

    // Create a conversation from its database identifier and display name.
    public Conversation(int id, String name ){
        this.name = name;
        this.id = id;
    }

    public String getname(){
        return name;
    }

    public String getlastMessage(){
        return lastMessage;
    }

    public List<Message> getMessages() {
        return messages;
    }


        public int getId(){
        return id;
    }

    // Append a message and update the preview shown in the conversation sidebar.
    public void addMessage(Message m) {
        messages.add(m);
        lastMessage = m.getText();
    }
}