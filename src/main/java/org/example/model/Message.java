package org.example.model;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Objects;

/**
 * Message — Immutable data model representing a single chat event.
 *
 * Every message flowing through the system — public, private, or system —
 * is represented by this class. Being immutable means it is inherently
 * thread-safe: ClientHandler threads can hold references without locking.
 *
 * MessageType drives how ServerUtils formats and routes the message:
 *
 *   PUBLIC  → "[HH:mm] sender [room]: text"
 *   PRIVATE → "[HH:mm] [DM] sender → recipient: text"
 *   SYSTEM  → "[HH:mm] *** text ***"
 */
public final class Message {

    // Message Type Enum
    /**
     * Classifies a message so the formatting and routing logic
     * can branch cleanly without instanceof checks or string parsing.
     */
    public enum MessageType {

        PUBLIC,

        PRIVATE,

        SYSTEM
    }

    // Formatting

    private static final DateTimeFormatter TIME_FMT =
            DateTimeFormatter.ofPattern("HH:mm");

    
    // Fields  (all final — immutable after construction)
    

    private final MessageType   type;
    private final String        sender;       // null for SYSTEM messages
    private final String        recipient;    // non-null only for PRIVATE messages
    private final String        room;         // non-null for PUBLIC messages
    private final String        text;
    private final LocalDateTime timestamp;

    
    // Constructors

    public Message(MessageType   type,
                   String        sender,
                   String        recipient,
                   String        room,
                   String        text,
                   LocalDateTime timestamp) {
        this.type      = Objects.requireNonNull(type,      "type must not be null");
        this.text      = Objects.requireNonNull(text,      "text must not be null");
        this.timestamp = Objects.requireNonNull(timestamp, "timestamp must not be null");
        this.sender    = sender;
        this.recipient = recipient;
        this.room      = room;
    }

    
    // Convenience Constructors

    public Message(String sender, String room, String text, LocalDateTime timestamp) {
        this(MessageType.PUBLIC, sender, null, room, text, timestamp);
    }

    
    // Static Factory Methods

    public static Message privateMessage(String sender, String recipient, String text) {
        return new Message(
                MessageType.PRIVATE,
                sender,
                recipient,
                null,
                text,
                LocalDateTime.now()
        );
    }

    /**
     * Creates a SYSTEM notification message.
     *
     * @param text the server notification or event description
     * @return a new Message of type SYSTEM, timestamped now
     */
    public static Message systemMessage(String text) {
        return new Message(
                MessageType.SYSTEM,
                null,
                null,
                null,
                text,
                LocalDateTime.now()
        );
    }

    
    // Rendering

    @Override
    public String toString() {
        String time = timestamp.format(TIME_FMT);

        return switch (type) {
            case PUBLIC  -> String.format("[%s] %s [%s]: %s",
                    time, sender, room, text);

            case PRIVATE -> String.format("[%s] [DM] %s → %s: %s",
                    time, sender, recipient, text);

            case SYSTEM  -> String.format("[%s] *** %s ***",
                    time, text);
        };
    }

    
    // Getters

    public MessageType   getType()      { return type;      }
    public String        getSender()    { return sender;    }
    public String        getRecipient() { return recipient; }
    public String        getRoom()      { return room;      }
    public String        getText()      { return text;      }
    public LocalDateTime getTimestamp() { return timestamp; }

    
    // equals / hashCode

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Message m)) return false;
        return type      == m.type
                && Objects.equals(sender,    m.sender)
                && Objects.equals(recipient, m.recipient)
                && Objects.equals(room,      m.room)
                && Objects.equals(text,      m.text)
                && Objects.equals(timestamp, m.timestamp);
    }

    @Override
    public int hashCode() {
        return Objects.hash(type, sender, recipient, room, text, timestamp);
    }
}