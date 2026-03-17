package org.example;

import org.example.server.ChatServer;

/**
 * Main — Single entry point for the Real-Time Chat Application.
 *
 * Responsibilities:
 *  - Parses optional CLI arguments (port number).
 *  - Prints a startup banner.
 *  - Instantiates and starts the ChatServer.
 *
 * Usage:
 *   Run with no arguments  → starts server on default port 12345
 *   Run with one argument  → starts server on the given port
 *
 * Examples:
 *   java main.Main          → localhost:12345
 *   java main.Main 9000     → localhost:9000
 *
 * Network scope:
 *   This application runs over TCP sockets on your LOCAL MACHINE (localhost).
 *   - Server binds to 0.0.0.0 (all interfaces) on the given port.
 *   - Clients connect to localhost:12345 by default.
 *   - To allow LAN connections: clients pass your machine's LAN IP (e.g. 192.168.1.x).
 *   - To allow internet connections: open the port in your firewall/router
 *     and clients connect using your public IP. No code changes needed.
 */
public class Main {

    private static final int DEFAULT_PORT = 12345;

    public static void main(String[] args) {
        printBanner();

        int port = DEFAULT_PORT;

        if (args.length > 0) {
            try {
                port = Integer.parseInt(args[0]);
                if (port < 1024 || port > 65535) {
                    System.err.println("[WARN] Port " + port +
                            " is outside the recommended range (1024-65535).");
                    System.err.println("[WARN] Using default port " + DEFAULT_PORT);
                    port = DEFAULT_PORT;
                }
            } catch (NumberFormatException e) {
                System.err.println("[WARN] Invalid port argument '" + args[0] +
                        "'. Using default port " + DEFAULT_PORT);
            }
        }

        System.out.println("[MAIN] Starting ChatServer on port " + port + " ...");
        System.out.println("[MAIN] Network scope: localhost / LAN / internet (see README)");
        System.out.println("[MAIN] Press Ctrl+C to stop the server.\n");

        // Hand off to the server — this call blocks until the server shuts down.
        ChatServer server = new ChatServer();
        server.start(port);
    }

    private static void printBanner() {
        System.out.println("╔══════════════════════════════════════════╗");
        System.out.println("║      RealTime Chat Application           ║");
        System.out.println("║      Java Socket  |  Multithreaded       ║");
        System.out.println("╠══════════════════════════════════════════╣");
        System.out.println("║  Server      ->  main.Main               ║");
        System.out.println("║  Terminal    ->  client.ChatClient        ║");
        System.out.println("║  GUI Client  ->  client.ChatClientGUI     ║");
        System.out.println("╚══════════════════════════════════════════╝");
        System.out.println();
    }
}