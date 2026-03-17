package org.example.client;

import java.io.*;
import java.net.Socket;
import java.net.UnknownHostException;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * ChatClient — Terminal-based client for the Real-Time Chat Application.
 *
 * Responsibilities:
 *  - Establishes a TCP connection to ChatServer.
 *  - Spawns a dedicated listener thread that continuously reads
 *    incoming messages from the server and prints them to the console.
 *  - Reads user input from stdin on the main thread and sends it to the server.
 *  - Handles graceful disconnection on /quit or connection loss.
 *
 * Threading Model:
 *  ┌─────────────────────────┐     ┌──────────────────────────────┐
 *  │   Main Thread           │     │   Listener Thread            │
 *  │  (reads stdin,          │     │  (reads server socket,       │
 *  │   sends to server)      │     │   prints to console)         │
 *  └─────────────────────────┘     └──────────────────────────────┘
 *
 * Usage:
 *   java client.ChatClient [host] [port]
 *   Defaults: host=localhost, port=12345
 */
public class ChatClient {

    // Constants
    private static final String DEFAULT_HOST = "localhost";
    private static final int    DEFAULT_PORT = 12345;

    private static final Logger LOGGER = Logger.getLogger(ChatClient.class.getName());

    // Instance State
    private final String host;
    private final int    port;

    private Socket        socket;
    private BufferedReader serverReader;
    private PrintWriter    serverWriter;
    private BufferedReader consoleReader;

    private volatile boolean running = false;

    // Constructor
    public ChatClient(String host, int port) {
        this.host = host;
        this.port = port;
    }

    // Connection Lifecycle
    public void connect() {
        try {
            socket = new Socket(host, port);
            running = true;


            serverReader  = new BufferedReader(
                    new InputStreamReader(socket.getInputStream()));
            serverWriter  = new PrintWriter(
                    new OutputStreamWriter(socket.getOutputStream()), true);
            consoleReader = new BufferedReader(
                    new InputStreamReader(System.in));

            System.out.println("╔══════════════════════════════════════╗");
            System.out.println("║   Connected to RealTime Chat Server  ║");
            System.out.println("║   Host : " + host + "  Port : " + port + "     ║");
            System.out.println("╚══════════════════════════════════════╝");

            startListenerThread();

            readConsoleLoop();

        } catch (UnknownHostException e) {
            System.err.println("[ERROR] Unknown host: " + host);
            LOGGER.log(Level.SEVERE, "Unknown host: " + host, e);
        } catch (IOException e) {
            if (running) {
                System.err.println("[ERROR] Connection failed: " + e.getMessage());
                LOGGER.log(Level.SEVERE, "Connection error", e);
            }
        } finally {
            disconnect();
        }
    }

    // Listener Thread  (Server → Console)

    /**
     * Starts a daemon thread that continuously reads messages sent by the
     * server and prints them to the console.
     *
     * Daemon = true ensures this thread does not prevent JVM exit once the
     * main thread terminates.
     */
    private void startListenerThread() {
        Thread listenerThread = new Thread(this::listenToServer, "ServerListener");
        listenerThread.setDaemon(true);
        listenerThread.start();
    }

    /**
     * Blocking read loop executed on the listener thread.
     * Prints every line received from the server until the connection closes.
     */
    private void listenToServer() {
        try {
            String serverMessage;
            while (running && (serverMessage = serverReader.readLine()) != null) {
                // Print server message on its own line, then re-print the
                // input prompt so the UI doesn't look broken mid-type.
                System.out.println(serverMessage);
                System.out.print("> ");
            }
        } catch (IOException e) {
            if (running) {
                System.out.println("\n[SYSTEM] Lost connection to server.");
                LOGGER.log(Level.WARNING, "Server listener error", e);
            }
        } finally {
            disconnect();
        }
    }

    // Console Read Loop  (Stdin → Server)
    /**
     * Blocking loop on the main thread.
     * Reads each line the user types and forwards it to the server.
     *
     * Special cases:
     *  - "/quit" is sent to the server AND used to stop the local loop.
     *  - Empty lines are ignored.
     */
    private void readConsoleLoop() {
        try {
            String userInput;
            System.out.print("> ");

            while (running && (userInput = consoleReader.readLine()) != null) {
                String trimmed = userInput.trim();

                if (trimmed.isEmpty()) {
                    System.out.print("> ");
                    continue;
                }

                sendToServer(trimmed);

                if (trimmed.equalsIgnoreCase("/quit")) {
                    try { Thread.sleep(300); } catch (InterruptedException ignored) {}
                    break;
                }

                System.out.print("> ");
            }
        } catch (IOException e) {
            if (running) {
                System.err.println("[ERROR] Console read error: " + e.getMessage());
                LOGGER.log(Level.WARNING, "Console read error", e);
            }
        }
    }

    // Send Utility

    public void sendToServer(String message) {
        if (serverWriter != null && !socket.isClosed()) {
            serverWriter.println(message);
        }
    }

    // Disconnection

    public void disconnect() {
        if (!running) return;
        running = false;

        System.out.println("\n[SYSTEM] Disconnecting...");

        closeQuietly(consoleReader);
        closeQuietly(serverReader);
        closeQuietly(serverWriter);
        closeQuietly(socket);

        System.out.println("[SYSTEM] Disconnected. Goodbye!");
        LOGGER.info("Client disconnected from " + host + ":" + port);
    }

    // Internal Close Helper

    private void closeQuietly(Closeable c) {
        if (c != null) {
            try { c.close(); } catch (IOException ignored) {}
        }
    }

    // Overload for PrintWriter (not Closeable in older APIs)
    private void closeQuietly(PrintWriter pw) {
        if (pw != null) pw.close();
    }

    // Getters

    public boolean isRunning() { return running; }
    public String  getHost()   { return host; }
    public int     getPort()   { return port; }

    // Main — Entry Point

    /**
     * Starts the terminal chat client.
     *
     * Usage:
     *   java client.ChatClient              → connects to localhost:12345
     *   java client.ChatClient 192.168.1.5  → connects to given host on 12345
     *   java client.ChatClient myhost 9000  → connects to given host and port
     */
    public static void main(String[] args) {
        String host = DEFAULT_HOST;
        int    port = DEFAULT_PORT;

        if (args.length >= 1) host = args[0];
        if (args.length >= 2) {
            try {
                port = Integer.parseInt(args[1]);
            } catch (NumberFormatException e) {
                System.err.println("[WARN] Invalid port '" + args[1] +
                        "'. Using default " + DEFAULT_PORT);
            }
        }

        new ChatClient(host, port).connect();
    }
}