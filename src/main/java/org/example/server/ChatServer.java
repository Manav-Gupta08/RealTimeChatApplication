package org.example.server;

import org.example.util.ServerUtils;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.*;
import java.util.concurrent.*;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * ChatServer — Entry point of the Real-Time Chat Application.
 *
 * Responsibilities:
 *  - Binds to a TCP port and listens for incoming client connections.
 *  - Accepts clients in a loop and delegates each to a ClientHandler thread.
 *  - Maintains the shared, thread-safe state: active clients, usernames, chat rooms.
 *  - Provides broadcast and room-management utilities consumed by ClientHandler.
 *
 * Architecture Note:
 *  A fixed thread pool (ExecutorService) is used instead of raw Thread-per-client
 *  to cap resource usage and make the server production-safe.
 */
public class ChatServer {

    // Constants
     
    private static final int    DEFAULT_PORT        = 12345;
    private static final int    MAX_THREAD_POOL     = 100;
    private static final String DEFAULT_ROOM        = "General";

    private static final Logger LOGGER = Logger.getLogger(ChatServer.class.getName());

    // Shared Server State  (all accesses are synchronised)

    private final Map<String, ClientHandler> connectedClients = new ConcurrentHashMap<>();

    private final Map<String, Set<String>> chatRooms = new ConcurrentHashMap<>();

    /** Thread pool — limits concurrent client threads to MAX_THREAD_POOL. */
    private final ExecutorService threadPool =
            Executors.newFixedThreadPool(MAX_THREAD_POOL);

    /** The TCP server socket. */
    private ServerSocket serverSocket;

    /** Signals the accept loop to stop gracefully. */
    private volatile boolean running = false;

     
    // Startup
    /**
     * Initialises and starts the server.
     *
     * @param port TCP port to listen on.
     */
    public void start(int port) {
        try {
            serverSocket = new ServerSocket(port);
            running = true;

            // Always create the default "General" room on startup.
            createRoom(DEFAULT_ROOM);

            LOGGER.info("╔══════════════════════════════════════╗");
            LOGGER.info("║   Real-Time Chat Server  STARTED     ║");
            LOGGER.info("╠══════════════════════════════════════╣");
            LOGGER.info("║  Port      : " + port);
            LOGGER.info("║  Max Clients: " + MAX_THREAD_POOL);
            LOGGER.info("║  Default Room: " + DEFAULT_ROOM);
            LOGGER.info("╚══════════════════════════════════════╝");

            acceptClients();

        } catch (IOException e) {
            LOGGER.log(Level.SEVERE, "Failed to start server on port " + port, e);
        } finally {
            shutdown();
        }
    }

    /**
     * Blocking accept loop — runs until {@code running} is set to false.
     */
    private void acceptClients() {
        LOGGER.info("Waiting for client connections...");

        while (running) {
            try {
                Socket clientSocket = serverSocket.accept();    // blocks until a client connects
                LOGGER.info("New connection from: " + clientSocket.getInetAddress().getHostAddress());

                // Wrap the socket in a handler and submit to thread pool.
                ClientHandler handler = new ClientHandler(clientSocket, this);
                threadPool.execute(handler);

            } catch (IOException e) {
                if (running) {
                    LOGGER.log(Level.WARNING, "Error accepting client connection", e);
                }
                // If !running, server is shutting down — IOException is expected.
            }
        }
    }

     
    // Graceful Shutdown

    public void shutdown() {
        LOGGER.info("Shutting down Chat Server...");
        running = false;

        // Notify all connected clients.
        broadcastToAll(ServerUtils.systemMessage("Server is shutting down. Goodbye!"));

        // Close every ClientHandler.
        connectedClients.values().forEach(ClientHandler::disconnect);
        connectedClients.clear();

        // Shut down thread pool gracefully.
        threadPool.shutdown();
        try {
            if (!threadPool.awaitTermination(5, TimeUnit.SECONDS)) {
                threadPool.shutdownNow();
            }
        } catch (InterruptedException e) {
            threadPool.shutdownNow();
            Thread.currentThread().interrupt();
        }

        // Close the server socket.
        ServerUtils.closeQuietly(serverSocket);
        LOGGER.info("Server shut down cleanly.");
    }

     
    // Client Registration / Deregistration

    public synchronized boolean registerClient(String username, ClientHandler handler) {
        if (connectedClients.containsKey(username)) {
            return false;   // username already taken
        }
        connectedClients.put(username, handler);

        // Auto-join the default room.
        joinRoom(username, DEFAULT_ROOM);

        // Announce to everyone.
        broadcastToAll(ServerUtils.systemMessage(username + " has joined the chat! 👋"));
        broadcastUserList();

        LOGGER.info("Client registered: " + username +
                " | Total connected: " + connectedClients.size());
        return true;
    }

    /**
     * Removes a client from the server state after disconnection.
     *
     * @param username the username of the departing client.
     */
    public synchronized void deregisterClient(String username) {
        if (!connectedClients.containsKey(username)) return;

        connectedClients.remove(username);

        // Remove from every room they were in.
        chatRooms.values().forEach(members -> members.remove(username));

        broadcastToAll(ServerUtils.systemMessage(username + " has left the chat. 👋"));
        broadcastUserList();

        LOGGER.info("Client deregistered: " + username +
                " | Total connected: " + connectedClients.size());
    }

     
    // Messaging

    public void broadcastToAll(String message) {
        connectedClients.values().forEach(client -> client.sendMessage(message));
    }

    public void broadcastToRoom(String roomName, String message, String senderName) {
        Set<String> members = chatRooms.get(roomName);
        if (members == null) return;

        members.stream()
                .filter(name -> !name.equals(senderName))
                .map(connectedClients::get)
                .filter(Objects::nonNull)
                .forEach(client -> client.sendMessage(message));
    }

    public void sendPrivateMessage(String senderName, String recipientName, String message) {
        ClientHandler recipient = connectedClients.get(recipientName);

        if (recipient == null) {
            // Inform the sender the user was not found.
            ClientHandler sender = connectedClients.get(senderName);
            if (sender != null) {
                sender.sendMessage(ServerUtils.systemMessage(
                        "User '" + recipientName + "' is not online."));
            }
            return;
        }

        String formatted = ServerUtils.privateMessage(senderName, recipientName, message);
        recipient.sendMessage(formatted);

        // Echo the DM back to the sender so they see it in their window.
        ClientHandler sender = connectedClients.get(senderName);
        if (sender != null) sender.sendMessage(formatted);
    }

     
    // Room Management

    public void createRoom(String roomName) {
        chatRooms.putIfAbsent(roomName,
                Collections.synchronizedSet(new HashSet<>()));
        LOGGER.info("Room created / ensured: " + roomName);
    }

    public synchronized void joinRoom(String username, String roomName) {
        // Create the room if it doesn't exist yet.
        createRoom(roomName);

        // Remove from any room the user is currently in.
        chatRooms.values().forEach(members -> members.remove(username));

        // Add to new room.
        chatRooms.get(roomName).add(username);

        broadcastToRoom(roomName,
                ServerUtils.systemMessage(username + " joined room: " + roomName),
                username);

        // Confirm to the joining user.
        ClientHandler handler = connectedClients.get(username);
        if (handler != null) {
            handler.sendMessage(ServerUtils.systemMessage(
                    "You joined room: " + roomName));
            handler.setCurrentRoom(roomName);
        }

        LOGGER.info(username + " joined room: " + roomName);
    }

    public void broadcastUserList() {
        String users = String.join(", ", connectedClients.keySet());
        broadcastToAll(ServerUtils.systemMessage("Online users [" +
                connectedClients.size() + "]: " + users));
    }

    public Set<String> getOnlineUsers() {
        return Collections.unmodifiableSet(connectedClients.keySet());
    }

    public Set<String> getRoomNames() {
        return Collections.unmodifiableSet(chatRooms.keySet());
    }

    public boolean isUsernameTaken(String username) {
        return connectedClients.containsKey(username);
    }
}