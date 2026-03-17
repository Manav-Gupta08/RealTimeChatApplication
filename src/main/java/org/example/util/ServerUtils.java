package org.example.util;

import org.example.model.Message;

import java.io.Closeable;
import java.io.IOException;
import java.io.PrintWriter;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.logging.Logger;

/**
 * ServerUtils — Static utility class for the Real-Time Chat Application.
 *
 * Responsibilities:
 *  - Message formatting: PUBLIC, PRIVATE, SYSTEM
 *  - Room-scoped broadcast message construction
 *  - Timestamp generation
 *  - Safe resource cleanup (closeQuietly overloads)
 *  - Input validation helpers
 */
public final class ServerUtils {

    // -------------------------------------------------------------------------
    // Constants
    // -------------------------------------------------------------------------

    /** Timestamp shown in every message: e.g. "14:32" */
    private static final DateTimeFormatter TIME_FMT =
            DateTimeFormatter.ofPattern("HH:mm");

    /** Timestamp with date, used in server-side log entries. */
    private static final DateTimeFormatter FULL_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final Logger LOGGER =
            Logger.getLogger(ServerUtils.class.getName());

    // -------------------------------------------------------------------------
    // Private Constructor — utility class, not instantiable
    // -------------------------------------------------------------------------

    private ServerUtils() {
        throw new UnsupportedOperationException(
                "ServerUtils is a static utility class.");
    }

    // -------------------------------------------------------------------------
    // Message Formatting
    // -------------------------------------------------------------------------

    /**
     * Formats a {@link Message} into the string that gets sent over the socket.
     * Delegates to {@code Message.toString()} so the model owns its rendering.
     *
     * Example outputs:
     *   PUBLIC  → "[14:32] alice [General]: hey everyone!"
     *   PRIVATE → "[14:32] [DM] alice → bob: meet me in #dev"
     *   SYSTEM  → "[14:32] *** alice has joined the chat! 👋 ***"
     *
     * @param message the message to format
     * @return the formatted, socket-ready string
     */
    public static String formatMessage(Message message) {
        return message.toString();
    }

    /**
     * Builds a SYSTEM notification string directly from text.
     * Shorthand so callers don't need to construct a {@link Message} object
     * just for a one-off server notice.
     *
     * Format: "[HH:mm] *** text ***"
     *
     * @param text the notification content
     * @return formatted system message string
     */
    public static String systemMessage(String text) {
        return String.format("[%s] *** %s ***",
                LocalDateTime.now().format(TIME_FMT), text);
    }

    /**
     * Builds a PRIVATE message string for delivery over the socket.
     * Used by {@code ChatServer.sendPrivateMessage()} to format DMs
     * before pushing them to the sender and recipient handlers.
     *
     * Format: "[HH:mm] [DM] sender → recipient: text"
     *
     * @param senderName    the username of the sender
     * @param recipientName the username of the recipient
     * @param text          the message body
     * @return formatted private message string
     */
    public static String privateMessage(String senderName,
                                        String recipientName,
                                        String text) {
        return String.format("[%s] [DM] %s \u2192 %s: %s",
                LocalDateTime.now().format(TIME_FMT),
                senderName,
                recipientName,
                text);
    }

    /**
     * Builds a room-scoped broadcast header, used when a user sends a
     * public message to their current room.
     *
     * Format: "[HH:mm] sender [roomName]: text"
     *
     * @param senderName the sender's username
     * @param roomName   the name of the room
     * @param text       the message body
     * @return formatted room message string
     */
    public static String roomMessage(String senderName,
                                     String roomName,
                                     String text) {
        return String.format("[%s] %s [%s]: %s",
                LocalDateTime.now().format(TIME_FMT),
                senderName,
                roomName,
                text);
    }

    /**
     * Builds a join-notification string broadcast to a room when a user enters.
     *
     * Format: "[HH:mm] *** username joined room: roomName ***"
     *
     * @param username the user who joined
     * @param roomName the room they joined
     * @return formatted join notification string
     */
    public static String joinRoomNotification(String username, String roomName) {
        return systemMessage(username + " joined room: " + roomName);
    }

    /**
     * Builds a leave-notification string broadcast to a room when a user exits.
     *
     * Format: "[HH:mm] *** username left room: roomName ***"
     *
     * @param username the user who left
     * @param roomName the room they left
     * @return formatted leave notification string
     */
    public static String leaveRoomNotification(String username, String roomName) {
        return systemMessage(username + " left room: " + roomName);
    }

    /**
     * Formats the list of active rooms for display to a requesting client.
     *
     * Example output:
     *   [14:32] *** Available rooms (3): General | dev | random ***
     *
     * @param roomNames iterable of room name strings
     * @return formatted room-list system message
     */
    public static String formatRoomList(Iterable<String> roomNames) {
        StringBuilder sb = new StringBuilder();
        int count = 0;
        for (String room : roomNames) {
            if (count > 0) sb.append(" | ");
            sb.append(room);
            count++;
        }
        return systemMessage("Available rooms (" + count + "): " + sb);
    }

    /**
     * Formats the list of online users for display to a requesting client.
     *
     * Example output:
     *   [14:32] *** Online users (3): alice, bob, carol ***
     *
     * @param usernames iterable of username strings
     * @return formatted user-list system message
     */
    public static String formatUserList(Iterable<String> usernames) {
        StringBuilder sb = new StringBuilder();
        int count = 0;
        for (String user : usernames) {
            if (count > 0) sb.append(", ");
            sb.append(user);
            count++;
        }
        return systemMessage("Online users (" + count + "): " + sb);
    }

    // -------------------------------------------------------------------------
    // Timestamp Utilities
    // -------------------------------------------------------------------------

    /**
     * Returns the current time as a short display string (e.g. "14:32").
     * Used when building ad-hoc strings outside the Message model.
     */
    public static String nowShort() {
        return LocalDateTime.now().format(TIME_FMT);
    }

    /**
     * Returns the current timestamp as a full log-safe string
     * (e.g. "2024-11-15 14:32:07").
     * Used in server-side logging and diagnostics.
     */
    public static String nowFull() {
        return LocalDateTime.now().format(FULL_FMT);
    }

    // -------------------------------------------------------------------------
    // Input Validation
    // -------------------------------------------------------------------------

    /**
     * Validates a proposed username against the server's rules.
     *
     * Rules:
     *  - Not null or blank
     *  - No spaces (usernames are single tokens in the command protocol)
     *  - Length between 2 and 20 characters
     *  - Only alphanumeric characters, underscores, and hyphens
     *
     * @param username the candidate username to validate
     * @return {@code true} if the username is valid
     */
    public static boolean isValidUsername(String username) {
        if (username == null || username.isBlank()) return false;
        if (username.length() < 2 || username.length() > 20)  return false;
        return username.matches("[a-zA-Z0-9_\\-]+");
    }

    /**
     * Validates a proposed room name.
     *
     * Rules:
     *  - Not null or blank
     *  - No spaces
     *  - Length between 2 and 30 characters
     *  - Alphanumeric, underscores, hyphens, and hash prefix allowed
     *
     * @param roomName the candidate room name to validate
     * @return {@code true} if the room name is valid
     */
    public static boolean isValidRoomName(String roomName) {
        if (roomName == null || roomName.isBlank()) return false;
        if (roomName.length() < 2 || roomName.length() > 30) return false;
        return roomName.matches("[#a-zA-Z0-9_\\-]+");
    }

    /**
     * Validates message text before broadcast.
     *
     * Rules:
     *  - Not null or blank
     *  - Does not exceed 500 characters (prevents buffer flooding)
     *
     * @param text the message body to validate
     * @return {@code true} if the message text is acceptable
     */
    public static boolean isValidMessage(String text) {
        if (text == null || text.isBlank()) return false;
        return text.length() <= 500;
    }

    // -------------------------------------------------------------------------
    // Safe Resource Cleanup
    // -------------------------------------------------------------------------

    /**
     * Closes any {@link Closeable} without throwing.
     * Logs a warning if closure fails — never propagates the exception.
     * Null-safe.
     *
     * @param resource the resource to close (may be null)
     */
    public static void closeQuietly(Closeable resource) {
        if (resource != null) {
            try {
                resource.close();
            } catch (IOException e) {
                LOGGER.warning("Failed to close resource: " + e.getMessage());
            }
        }
    }

    /**
     * Closes a {@link PrintWriter} without throwing.
     * {@code PrintWriter} does not implement {@code Closeable} in all contexts,
     * so this overload handles it explicitly.
     * Null-safe.
     *
     * @param writer the PrintWriter to close (may be null)
     */
    public static void closeQuietly(PrintWriter writer) {
        if (writer != null) {
            writer.close();
        }
    }

    /**
     * Closes a {@link java.net.Socket} without throwing.
     * Null-safe.
     *
     * @param socket the socket to close (may be null)
     */
    public static void closeQuietly(java.net.Socket socket) {
        if (socket != null && !socket.isClosed()) {
            try {
                socket.close();
            } catch (IOException e) {
                LOGGER.warning("Failed to close socket: " + e.getMessage());
            }
        }
    }

    /**
     * Closes a {@link java.net.ServerSocket} without throwing.
     * Null-safe.
     *
     * @param serverSocket the server socket to close (may be null)
     */
    public static void closeQuietly(java.net.ServerSocket serverSocket) {
        if (serverSocket != null && !serverSocket.isClosed()) {
            try {
                serverSocket.close();
            } catch (IOException e) {
                LOGGER.warning("Failed to close server socket: " + e.getMessage());
            }
        }
    }
}