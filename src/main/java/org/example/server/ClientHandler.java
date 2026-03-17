package org.example.server;

import org.example.model.Message;
import org.example.util.ServerUtils;

import java.io.*;
import java.net.Socket;
import java.time.LocalDateTime;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * ClientHandler — Dedicated thread for each connected client.
 *
 * Responsibilities:
 *  - Handles the full lifecycle of one client connection:
 *      1. Username negotiation (on connect)
 *      2. Continuous message read loop
 *      3. Command parsing  (/pm, /join, /rooms, /users, /quit)
 *      4. Clean disconnection and deregistration
 *
 *  - Talks to ChatServer via its public API — never touches other
 *    ClientHandlers directly, keeping coupling minimal.
 *
 * Threading:
 *  - One instance per connected client, submitted to ChatServer's thread pool.
 *  - sendMessage() is synchronised on the output stream so concurrent
 *    broadcasts don't interleave bytes.
 */
public class ClientHandler implements Runnable {

    // Constants — Chat Commands
     
    private static final String CMD_PM       = "/pm";       // /pm <user> <msg>
    private static final String CMD_JOIN     = "/join";     // /join <room>
    private static final String CMD_ROOMS    = "/rooms";    // list all rooms
    private static final String CMD_USERS    = "/users";    // list online users
    private static final String CMD_QUIT     = "/quit";     // graceful disconnect
    private static final String CMD_HELP     = "/help";     // show command list

    private static final int    MAX_USERNAME_ATTEMPTS = 3;

    private static final Logger LOGGER = Logger.getLogger(ClientHandler.class.getName());

     
    // Instance State

    /** The raw TCP socket for this client. */
    private final Socket socket;

    /** Reference to the server — used for broadcast, room management, etc. */
    private final ChatServer server;

    /** Text-based streams wrapping the socket's byte streams. */
    private BufferedReader  reader;
    private PrintWriter     writer;

    /** Immutable once set after successful username negotiation. */
    private String username;

    /** The room the client is currently active in. */
    private volatile String currentRoom = "General";

    /** Tracks whether this handler is still active. */
    private volatile boolean connected = false;

     
    // Constructor

    public ClientHandler(Socket socket, ChatServer server) {
        this.socket = socket;
        this.server = server;
    }

     
    // Runnable Entry Point

    @Override
    public void run() {
        try {
            initStreams();
            if (!negotiateUsername()) {
                // Client failed to supply a valid username — close and bail out.
                disconnect();
                return;
            }
            sendWelcomeBanner();
            messageLoop();

        } catch (IOException e) {
            LOGGER.log(Level.WARNING,
                    "IO error for client " + username + ": " + e.getMessage());
        } finally {
            disconnect();
        }
    }

     
    // Initialisation

    private void initStreams() throws IOException {
        reader = new BufferedReader(
                new InputStreamReader(socket.getInputStream()));
        writer = new PrintWriter(
                new OutputStreamWriter(socket.getOutputStream()), true);
        connected = true;
    }


    private boolean negotiateUsername() throws IOException {
        writer.println(ServerUtils.systemMessage(
                "Welcome to RealTime Chat! Please enter your username:"));

        for (int attempt = 1; attempt <= MAX_USERNAME_ATTEMPTS; attempt++) {
            String input = reader.readLine();

            if (input == null) {
                // Client closed the connection before supplying a name.
                return false;
            }

            String candidate = input.trim();

            if (candidate.isEmpty()) {
                writer.println(ServerUtils.systemMessage(
                        "Username cannot be empty. Try again:"));
                continue;
            }

            if (candidate.contains(" ")) {
                writer.println(ServerUtils.systemMessage(
                        "Username cannot contain spaces. Try again:"));
                continue;
            }

            if (candidate.length() > 20) {
                writer.println(ServerUtils.systemMessage(
                        "Username too long (max 20 chars). Try again:"));
                continue;
            }

            if (server.isUsernameTaken(candidate)) {
                writer.println(ServerUtils.systemMessage(
                        "'" + candidate + "' is already taken. Try another:"));
                continue;
            }

            // All checks passed — register with server.
            username = candidate;
            boolean registered = server.registerClient(username, this);

            if (registered) {
                LOGGER.info("Username accepted: " + username);
                return true;
            } else {
                // Race condition: someone grabbed the name between check & register.
                writer.println(ServerUtils.systemMessage(
                        "'" + candidate + "' was just taken. Try another:"));
            }
        }

        writer.println(ServerUtils.systemMessage(
                "Too many failed attempts. Disconnecting."));
        return false;
    }

    private void sendWelcomeBanner() {
        writer.println(ServerUtils.systemMessage(
                "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
        writer.println(ServerUtils.systemMessage(
                "  Hello, " + username + "! You're in room: " + currentRoom));
        writer.println(ServerUtils.systemMessage(
                "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"));
        writer.println(ServerUtils.systemMessage(printHelp()));
    }

     
    // Main Message Loop

    private void messageLoop() throws IOException {
        String line;
        while (connected && (line = reader.readLine()) != null) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;

            if (trimmed.startsWith("/")) {
                handleCommand(trimmed);
            } else {
                handlePublicMessage(trimmed);
            }
        }
    }

     
    // Command Handling

    private void handleCommand(String input) {
        // Split into at most 3 tokens: [command, arg1, rest-of-line]
        String[] parts = input.split("\\s+", 3);
        String command = parts[0].toLowerCase();

        switch (command) {

            case CMD_PM:
                handlePrivateMessage(parts);
                break;

            case CMD_JOIN:
                handleJoinRoom(parts);
                break;

            case CMD_ROOMS:
                handleListRooms();
                break;

            case CMD_USERS:
                handleListUsers();
                break;

            case CMD_QUIT:
                handleQuit();
                break;

            case CMD_HELP:
                sendMessage(ServerUtils.systemMessage(printHelp()));
                break;

            default:
                sendMessage(ServerUtils.systemMessage(
                        "Unknown command: " + command +
                                ". Type /help for available commands."));
        }
    }

    /**
     * Handles: /pm &lt;recipient&gt; &lt;message&gt;
     */
    private void handlePrivateMessage(String[] parts) {
        if (parts.length < 3) {
            sendMessage(ServerUtils.systemMessage(
                    "Usage: /pm <username> <message>"));
            return;
        }
        String recipient = parts[1];
        String text      = parts[2];

        if (recipient.equalsIgnoreCase(username)) {
            sendMessage(ServerUtils.systemMessage(
                    "You cannot send a private message to yourself."));
            return;
        }

        server.sendPrivateMessage(username, recipient, text);
    }

    /**
     * Handles: /join &lt;roomName&gt;
     */
    private void handleJoinRoom(String[] parts) {
        if (parts.length < 2) {
            sendMessage(ServerUtils.systemMessage(
                    "Usage: /join <room-name>"));
            return;
        }
        String roomName = parts[1];
        server.joinRoom(username, roomName);
    }

    /**
     * Handles: /rooms — lists all existing rooms with their member count.
     */
    private void handleListRooms() {
        StringBuilder sb = new StringBuilder("Available rooms:\n");
        server.getRoomNames().forEach(room ->
                sb.append("  • ").append(room).append("\n"));
        sendMessage(ServerUtils.systemMessage(sb.toString().trim()));
    }

    /**
     * Handles: /users — lists all currently online users.
     */
    private void handleListUsers() {
        String userList = String.join(", ", server.getOnlineUsers());
        sendMessage(ServerUtils.systemMessage(
                "Online users [" + server.getOnlineUsers().size() + "]: " + userList));
    }

    /**
     * Handles: /quit — sends a goodbye and triggers a clean disconnect.
     */
    private void handleQuit() {
        sendMessage(ServerUtils.systemMessage(
                "Goodbye, " + username + "! See you next time. 👋"));
        disconnect();
    }

     
    // Public Message Handling

    private void handlePublicMessage(String text) {
        Message msg = new Message(username, currentRoom, text, LocalDateTime.now());
        String formatted = ServerUtils.formatMessage(msg);

        LOGGER.fine("[" + currentRoom + "] " + username + ": " + text);

        // Broadcast to room (excludes sender).
        server.broadcastToRoom(currentRoom, formatted, username);

        // Echo back to sender so they see their own message.
        sendMessage(formatted);
    }

     
    // Outbound Messaging
     

    public synchronized void sendMessage(String message) {
        if (writer != null && !socket.isClosed()) {
            writer.println(message);
        }
    }

     
    // Disconnection

    public void disconnect() {
        if (!connected) return;     // Already disconnected — nothing to do.
        connected = false;

        // Deregister from server state FIRST so leave message fires correctly.
        if (username != null) {
            server.deregisterClient(username);
        }

        // Close I/O resources.
        ServerUtils.closeQuietly(reader);
        ServerUtils.closeQuietly(writer);
        ServerUtils.closeQuietly(socket);

        LOGGER.info("Client disconnected: " + (username != null ? username : "unknown"));
    }

     
    // Getters / Setters
     

    public String getUsername()    { return username; }
    public String getCurrentRoom() { return currentRoom; }

    /**
     * Called by ChatServer.joinRoom() after moving the user into a new room.
     */
    public void setCurrentRoom(String room) { this.currentRoom = room; }

     
    // Help Text

    private String printHelp() {
        return """
                Available commands:
                  /pm <username> <message>  — Send a private message
                  /join <room>              — Join or create a chat room
                  /rooms                    — List all active rooms
                  /users                    — List all online users
                  /quit                     — Disconnect from the server
                  /help                     — Show this help message""";
    }
}