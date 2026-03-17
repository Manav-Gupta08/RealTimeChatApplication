package org.example.client;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.text.*;
import javafx.stage.Stage;

import java.io.*;
import java.net.Socket;
import java.net.UnknownHostException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * ChatClientGUI — JavaFX graphical client for the Real-Time Chat Application.
 *
 * Layout:
 * ┌──────────────────────────────────────────────────┬─────────────────┐
 * │  HEADER — server status, current room, username  │                 │
 * ├──────────────────────────────────────────────────│   USERS PANEL   │
 * │                                                  │  (online list)  │
 * │         MESSAGE AREA (scrollable)                │                 │
 * │   colour-coded: public / DM / system             ├─────────────────┤
 * │                                                  │  ROOMS PANEL    │
 * │                                                  │  (room list)    │
 * ├──────────────────────────────────────────────────┴─────────────────┤
 * │  INPUT BAR — text field + Send button + quick-command buttons      │
 * └────────────────────────────────────────────────────────────────────┘
 *
 * Threading:
 *  - JavaFX Application Thread owns all UI updates (Platform.runLater).
 *  - A single daemon thread (serverListener) reads the socket continuously.
 *  - sendMessage() is called from the FX thread — PrintWriter is thread-safe
 *    for single-writer scenarios (only FX thread ever writes).
 */
public class ChatClientGUI extends Application {

    // Constants
    private static final String DEFAULT_HOST    = "localhost";
    private static final int    DEFAULT_PORT    = 12345;
    private static final String APP_TITLE       = "RealTime Chat";
    private static final double WINDOW_WIDTH    = 900;
    private static final double WINDOW_HEIGHT   = 620;

    // Colour palette (dark terminal aesthetic)
    private static final String BG_PRIMARY      = "#1a1b26";   // deep navy
    private static final String BG_SECONDARY    = "#24253a";   // panel background
    private static final String BG_INPUT        = "#2a2b40";   // input area
    private static final String ACCENT          = "#7aa2f7";   // blue accent
    private static final String ACCENT_HOVER    = "#5a82d7";
    private static final String TEXT_PRIMARY    = "#c0caf5";   // light lavender
    private static final String TEXT_SECONDARY  = "#565f89";   // muted
    private static final String TEXT_DM         = "#bb9af7";   // purple for DMs
    private static final String TEXT_SYSTEM     = "#e0af68";   // amber for system
    private static final String TEXT_PUBLIC     = "#9ece6a";   // green for public
    private static final String BORDER_COLOR    = "#2f3163";

    private static final DateTimeFormatter TIME_FMT =
            DateTimeFormatter.ofPattern("HH:mm");

    private static final Logger LOGGER =
            Logger.getLogger(ChatClientGUI.class.getName());

    // Network State
    private Socket       socket;
    private BufferedReader serverReader;
    private PrintWriter    serverWriter;
    private volatile boolean connected = false;
    private String host = DEFAULT_HOST;
    private int    port = DEFAULT_PORT;

     
    // UI State
     
    private String  currentUsername = "";
    private String  currentRoom     = "General";

     
    // UI Controls
     
    private VBox        messageArea;
    private ScrollPane  messageScroll;
    private TextField   inputField;
    private Button      sendButton;
    private Label       statusLabel;
    private Label       roomLabel;
    private Label       usernameLabel;
    private VBox        userListBox;
    private VBox        roomListBox;
    private Stage       primaryStage;

     
    // JavaFX Entry Point
     

    @Override
    public void start(Stage stage) {
        this.primaryStage = stage;

        // Parse host/port from launch parameters if provided.
        Parameters params = getParameters();
        if (!params.getRaw().isEmpty()) host = params.getRaw().get(0);
        if (params.getRaw().size() > 1) {
            try { port = Integer.parseInt(params.getRaw().get(1)); }
            catch (NumberFormatException ignored) {}
        }

        Scene scene = buildScene();
        stage.setTitle(APP_TITLE);
        stage.setScene(scene);
        stage.setMinWidth(700);
        stage.setMinHeight(480);
        stage.show();

        // Kick off connection after window is visible.
        Platform.runLater(this::initiateConnection);
    }

    @Override
    public void stop() {
        disconnect();
    }

     
    // Scene Construction
     

    private Scene buildScene() {
        BorderPane root = new BorderPane();
        root.setStyle("-fx-background-color: " + BG_PRIMARY + ";");

        root.setTop(buildHeader());
        root.setCenter(buildMessagePanel());
        root.setRight(buildSidePanel());
        root.setBottom(buildInputBar());

        Scene scene = new Scene(root, WINDOW_WIDTH, WINDOW_HEIGHT);
        return scene;
    }

    // ── Header ────────────────────────────────────────────────────────────────

    private HBox buildHeader() {
        HBox header = new HBox(16);
        header.setPadding(new Insets(12, 20, 12, 20));
        header.setAlignment(Pos.CENTER_LEFT);
        header.setStyle(
                "-fx-background-color: " + BG_SECONDARY + ";" +
                        "-fx-border-color: " + BORDER_COLOR + ";" +
                        "-fx-border-width: 0 0 1 0;"
        );

        // App name
        Label appName = new Label("⬡ " + APP_TITLE);
        appName.setStyle(
                "-fx-text-fill: " + ACCENT + ";" +
                        "-fx-font-size: 16px;" +
                        "-fx-font-weight: bold;" +
                        "-fx-font-family: monospace;"
        );

        // Spacer
        Region spacer1 = new Region();
        HBox.setHgrow(spacer1, Priority.ALWAYS);

        // Room indicator
        roomLabel = new Label("# General");
        roomLabel.setStyle(
                "-fx-text-fill: " + TEXT_PRIMARY + ";" +
                        "-fx-font-size: 13px;" +
                        "-fx-font-family: monospace;" +
                        "-fx-background-color: " + BG_INPUT + ";" +
                        "-fx-padding: 4 10 4 10;" +
                        "-fx-background-radius: 4;"
        );

        // Spacer
        Region spacer2 = new Region();
        HBox.setHgrow(spacer2, Priority.ALWAYS);

        // Status + username
        statusLabel = new Label("● Disconnected");
        statusLabel.setStyle(
                "-fx-text-fill: #f7768e;" +
                        "-fx-font-size: 12px;" +
                        "-fx-font-family: monospace;"
        );

        usernameLabel = new Label("");
        usernameLabel.setStyle(
                "-fx-text-fill: " + TEXT_SECONDARY + ";" +
                        "-fx-font-size: 12px;" +
                        "-fx-font-family: monospace;"
        );

        header.getChildren().addAll(
                appName, spacer1, roomLabel, spacer2, statusLabel, usernameLabel
        );
        return header;
    }

    // ── Message Panel ─────────────────────────────────────────────────────────

    private ScrollPane buildMessagePanel() {
        messageArea = new VBox(4);
        messageArea.setPadding(new Insets(12, 16, 12, 16));
        messageArea.setStyle("-fx-background-color: " + BG_PRIMARY + ";");

        // Stretch messages to full width
        messageArea.setFillWidth(true);

        messageScroll = new ScrollPane(messageArea);
        messageScroll.setFitToWidth(true);
        messageScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        messageScroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        messageScroll.setStyle(
                "-fx-background: " + BG_PRIMARY + ";" +
                        "-fx-background-color: " + BG_PRIMARY + ";" +
                        "-fx-border-color: transparent;"
        );

        // Auto-scroll to bottom when new content is added.
        messageArea.heightProperty().addListener(
                (obs, oldVal, newVal) -> messageScroll.setVvalue(1.0)
        );

        return messageScroll;
    }

    // ── Side Panel (Users + Rooms) ────────────────────────────────────────────

    private VBox buildSidePanel() {
        VBox side = new VBox(0);
        side.setPrefWidth(180);
        side.setMinWidth(150);
        side.setStyle(
                "-fx-background-color: " + BG_SECONDARY + ";" +
                        "-fx-border-color: " + BORDER_COLOR + ";" +
                        "-fx-border-width: 0 0 0 1;"
        );

        // — Users section —
        Label usersHeader = sectionHeader("ONLINE");
        userListBox = new VBox(2);
        userListBox.setPadding(new Insets(6, 10, 10, 10));

        ScrollPane userScroll = new ScrollPane(userListBox);
        userScroll.setFitToWidth(true);
        userScroll.setPrefHeight(240);
        userScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        userScroll.setStyle(
                "-fx-background: " + BG_SECONDARY + ";" +
                        "-fx-background-color: " + BG_SECONDARY + ";" +
                        "-fx-border-color: transparent;"
        );

        // — Rooms section —
        Label roomsHeader = sectionHeader("ROOMS");
        roomListBox = new VBox(2);
        roomListBox.setPadding(new Insets(6, 10, 10, 10));

        ScrollPane roomScroll = new ScrollPane(roomListBox);
        roomScroll.setFitToWidth(true);
        roomScroll.setFitToHeight(true);
        roomScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        roomScroll.setStyle(
                "-fx-background: " + BG_SECONDARY + ";" +
                        "-fx-background-color: " + BG_SECONDARY + ";" +
                        "-fx-border-color: transparent;"
        );
        VBox.setVgrow(roomScroll, Priority.ALWAYS);

        // Seed default room
        addRoomToList("General");

        side.getChildren().addAll(
                usersHeader, userScroll,
                roomsHeader, roomScroll
        );
        return side;
    }

    private Label sectionHeader(String title) {
        Label lbl = new Label(title);
        lbl.setMaxWidth(Double.MAX_VALUE);
        lbl.setPadding(new Insets(10, 10, 6, 10));
        lbl.setStyle(
                "-fx-text-fill: " + TEXT_SECONDARY + ";" +
                        "-fx-font-size: 10px;" +
                        "-fx-font-weight: bold;" +
                        "-fx-font-family: monospace;" +
                        "-fx-border-color: " + BORDER_COLOR + ";" +
                        "-fx-border-width: 0 0 1 0;"
        );
        return lbl;
    }

    // ── Input Bar ─────────────────────────────────────────────────────────────

    private VBox buildInputBar() {
        // Quick-command buttons row
        HBox quickCommands = new HBox(6);
        quickCommands.setPadding(new Insets(8, 16, 4, 16));
        quickCommands.setAlignment(Pos.CENTER_LEFT);
        quickCommands.setStyle("-fx-background-color: " + BG_SECONDARY + ";");

        Label cmdLabel = new Label("Quick:");
        cmdLabel.setStyle("-fx-text-fill: " + TEXT_SECONDARY + "; -fx-font-size: 11px; -fx-font-family: monospace;");

        String[] quickCmds = {"/users", "/rooms", "/help"};
        for (String cmd : quickCmds) {
            Button btn = quickButton(cmd);
            btn.setOnAction(e -> sendMessage(cmd));
            quickCommands.getChildren().add(btn);
        }

        // DM shortcut
        Button dmBtn = quickButton("/pm <user> <msg>");
        dmBtn.setOnAction(e -> {
            inputField.setText("/pm ");
            inputField.requestFocus();
            inputField.positionCaret(inputField.getText().length());
        });
        quickCommands.getChildren().addAll(new Label("  ") {{
            setStyle("-fx-text-fill: " + TEXT_SECONDARY + ";");
        }}, dmBtn);

        // Join room shortcut
        Button joinBtn = quickButton("/join <room>");
        joinBtn.setOnAction(e -> {
            inputField.setText("/join ");
            inputField.requestFocus();
            inputField.positionCaret(inputField.getText().length());
        });
        quickCommands.getChildren().add(joinBtn);

        quickCommands.getChildren().add(0, cmdLabel);

        // Input row
        HBox inputRow = new HBox(8);
        inputRow.setPadding(new Insets(4, 16, 12, 16));
        inputRow.setAlignment(Pos.CENTER);
        inputRow.setStyle("-fx-background-color: " + BG_SECONDARY + ";");

        inputField = new TextField();
        inputField.setPromptText("Type a message or /command ...");
        inputField.setStyle(
                "-fx-background-color: " + BG_INPUT + ";" +
                        "-fx-text-fill: " + TEXT_PRIMARY + ";" +
                        "-fx-prompt-text-fill: " + TEXT_SECONDARY + ";" +
                        "-fx-font-family: monospace;" +
                        "-fx-font-size: 13px;" +
                        "-fx-padding: 8 12 8 12;" +
                        "-fx-background-radius: 6;" +
                        "-fx-border-color: " + BORDER_COLOR + ";" +
                        "-fx-border-radius: 6;" +
                        "-fx-border-width: 1;"
        );
        HBox.setHgrow(inputField, Priority.ALWAYS);

        // Send on Enter
        inputField.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ENTER) sendCurrentInput();
        });

        sendButton = new Button("Send");
        sendButton.setStyle(
                "-fx-background-color: " + ACCENT + ";" +
                        "-fx-text-fill: #1a1b26;" +
                        "-fx-font-weight: bold;" +
                        "-fx-font-family: monospace;" +
                        "-fx-font-size: 13px;" +
                        "-fx-padding: 8 20 8 20;" +
                        "-fx-background-radius: 6;" +
                        "-fx-cursor: hand;"
        );
        sendButton.setOnAction(e -> sendCurrentInput());
        sendButton.setOnMouseEntered(e -> sendButton.setStyle(
                sendButton.getStyle().replace(ACCENT, ACCENT_HOVER)
        ));
        sendButton.setOnMouseExited(e -> sendButton.setStyle(
                sendButton.getStyle().replace(ACCENT_HOVER, ACCENT)
        ));

        inputRow.getChildren().addAll(inputField, sendButton);

        VBox inputBar = new VBox(0);
        inputBar.setStyle(
                "-fx-border-color: " + BORDER_COLOR + ";" +
                        "-fx-border-width: 1 0 0 0;"
        );
        inputBar.getChildren().addAll(quickCommands, inputRow);
        return inputBar;
    }

    private Button quickButton(String label) {
        Button btn = new Button(label);
        btn.setStyle(
                "-fx-background-color: " + BG_INPUT + ";" +
                        "-fx-text-fill: " + TEXT_SECONDARY + ";" +
                        "-fx-font-family: monospace;" +
                        "-fx-font-size: 10px;" +
                        "-fx-padding: 3 8 3 8;" +
                        "-fx-background-radius: 4;" +
                        "-fx-cursor: hand;" +
                        "-fx-border-color: " + BORDER_COLOR + ";" +
                        "-fx-border-radius: 4;" +
                        "-fx-border-width: 1;"
        );
        return btn;
    }

     
    // Connection Logic
    private void initiateConnection() {
        // Ask for host/port if not already confirmed
        Dialog<ButtonType> connDialog = new Dialog<>();
        connDialog.setTitle("Connect to Server");
        connDialog.setHeaderText("RealTime Chat — Server Connection");

        DialogPane dp = connDialog.getDialogPane();
        dp.setStyle(
                "-fx-background-color: " + BG_SECONDARY + ";" +
                        "-fx-font-family: monospace;"
        );

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(10);
        grid.setPadding(new Insets(20));

        TextField hostField = styledField(host);
        TextField portField = styledField(String.valueOf(port));

        Label hostLbl = styledLabel("Host:");
        Label portLbl = styledLabel("Port:");

        grid.add(hostLbl,  0, 0); grid.add(hostField, 1, 0);
        grid.add(portLbl,  0, 1); grid.add(portField, 1, 1);

        dp.setContent(grid);
        dp.getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        // Style dialog buttons
        Platform.runLater(() -> {
            Button okBtn = (Button) dp.lookupButton(ButtonType.OK);
            okBtn.setText("Connect");
            okBtn.setStyle(
                    "-fx-background-color: " + ACCENT + ";" +
                            "-fx-text-fill: #1a1b26;" +
                            "-fx-font-weight: bold;" +
                            "-fx-font-family: monospace;"
            );
        });

        connDialog.showAndWait().ifPresent(result -> {
            if (result == ButtonType.OK) {
                host = hostField.getText().trim().isEmpty() ? DEFAULT_HOST : hostField.getText().trim();
                try {
                    port = Integer.parseInt(portField.getText().trim());
                } catch (NumberFormatException e) {
                    port = DEFAULT_PORT;
                }
                connectToServer();
            } else {
                Platform.exit();
            }
        });
    }

    /**
     * Opens the TCP socket and starts the server listener thread.
     */
    private void connectToServer() {
        new Thread(() -> {
            try {
                socket       = new Socket(host, port);
                serverReader = new BufferedReader(new InputStreamReader(socket.getInputStream()));
                serverWriter = new PrintWriter(new OutputStreamWriter(socket.getOutputStream()), true);
                connected    = true;

                Platform.runLater(() -> {
                    setStatus(true);
                    appendSystemMessage("Connected to " + host + ":" + port);
                });

                // Start listening for server messages.
                listenToServer();

            } catch (UnknownHostException e) {
                Platform.runLater(() -> showError("Unknown host: " + host));
            } catch (IOException e) {
                Platform.runLater(() -> showError("Connection failed: " + e.getMessage()));
            }
        }, "ServerConnector").start();
    }

     
    // Server Listener Thread
    private void listenToServer() {
        try {
            String line;
            while (connected && (line = serverReader.readLine()) != null) {
                final String msg = line;
                Platform.runLater(() -> processIncomingMessage(msg));
            }
        } catch (IOException e) {
            if (connected) {
                Platform.runLater(() -> {
                    appendSystemMessage("Lost connection to server.");
                    setStatus(false);
                });
                LOGGER.log(Level.WARNING, "Server listener error", e);
            }
        } finally {
            Platform.runLater(() -> setStatus(false));
        }
    }

     
    // Message Processing
    private void processIncomingMessage(String raw) {
        if (raw == null || raw.isBlank()) return;

        if (raw.contains("[DM]")) {
            appendPrivateMessage(raw);

        } else if (raw.contains("***")) {
            // System / notification message
            handleSystemMessage(raw);
            appendSystemMessage(raw);

        } else {
            appendPublicMessage(raw);
        }
    }

    /**
     * Inspects system messages to keep local state (room, user list) in sync.
     */
    private void handleSystemMessage(String raw) {
        // Detect room join confirmation: "*** You joined room: dev ***"
        if (raw.contains("You joined room:")) {
            String room = extractAfter(raw, "You joined room:");
            if (!room.isEmpty()) {
                currentRoom = room;
                Platform.runLater(() -> roomLabel.setText("# " + currentRoom));
                // Add to room list panel if not present
                addRoomToList(currentRoom);
            }
        }

        // Detect user list update: "*** Online users [N]: alice, bob ***"
        if (raw.contains("Online users")) {
            String usersSection = extractAfter(raw, "]: ");
            if (!usersSection.isEmpty()) {
                String[] users = usersSection
                        .replaceAll("\\*\\*\\*", "")
                        .trim()
                        .split(",\\s*");
                refreshUserList(users);
            }
        }

        // Detect username from welcome banner: "Hello, alice!"
        if (raw.contains("Hello,") && currentUsername.isEmpty()) {
            String name = extractAfter(raw, "Hello,")
                    .replaceAll("!.*", "")
                    .trim();
            if (!name.isEmpty()) {
                currentUsername = name;
                Platform.runLater(() ->
                        usernameLabel.setText("  @" + currentUsername)
                );
            }
        }
    }

     
    // UI Message Rendering
     

    private void appendPublicMessage(String raw) {
        TextFlow flow = buildMessageRow(raw, TEXT_PUBLIC, false);
        messageArea.getChildren().add(flow);
    }

    private void appendPrivateMessage(String raw) {
        // Add a subtle left-border highlight for DMs
        HBox dmWrapper = new HBox();
        dmWrapper.setStyle(
                "-fx-border-color: " + TEXT_DM + ";" +
                        "-fx-border-width: 0 0 0 3;" +
                        "-fx-padding: 0 0 0 8;" +
                        "-fx-background-color: rgba(187,154,247,0.06);" +
                        "-fx-background-radius: 4;"
        );
        TextFlow flow = buildMessageRow(raw, TEXT_DM, false);
        HBox.setHgrow(flow, Priority.ALWAYS);
        dmWrapper.getChildren().add(flow);
        messageArea.getChildren().add(dmWrapper);
    }

    private void appendSystemMessage(String raw) {
        TextFlow flow = buildMessageRow(raw, TEXT_SYSTEM, true);
        messageArea.getChildren().add(flow);
    }

    /**
     * Builds a TextFlow for a single message line with styled spans.
     *
     * @param raw       the raw message string from the server
     * @param color     CSS hex color for the main text
     * @param italic    true for system messages
     */
    private TextFlow buildMessageRow(String raw, String color, boolean italic) {
        TextFlow flow = new TextFlow();
        flow.setPadding(new Insets(2, 4, 2, 4));
        flow.setMaxWidth(Double.MAX_VALUE);

        // Try to split: [timestamp] rest
        if (raw.startsWith("[") && raw.contains("]")) {
            int bracket = raw.indexOf(']');
            String timestamp = raw.substring(0, bracket + 1);
            String rest      = raw.substring(bracket + 1).trim();

            Text tsText = new Text(timestamp + " ");
            tsText.setStyle(
                    "-fx-fill: " + TEXT_SECONDARY + ";" +
                            "-fx-font-family: monospace;" +
                            "-fx-font-size: 11px;"
            );

            Text bodyText = new Text(rest);
            bodyText.setStyle(
                    "-fx-fill: " + color + ";" +
                            "-fx-font-family: monospace;" +
                            "-fx-font-size: 13px;" +
                            (italic ? "-fx-font-style: italic;" : "")
            );

            flow.getChildren().addAll(tsText, bodyText);
        } else {
            Text t = new Text(raw);
            t.setStyle(
                    "-fx-fill: " + color + ";" +
                            "-fx-font-family: monospace;" +
                            "-fx-font-size: 13px;" +
                            (italic ? "-fx-font-style: italic;" : "")
            );
            flow.getChildren().add(t);
        }
        return flow;
    }

     
    // Side Panel Updates
    private void refreshUserList(String[] users) {
        Platform.runLater(() -> {
            userListBox.getChildren().clear();
            for (String u : users) {
                String name = u.trim().replaceAll("\\*\\*\\*", "").trim();
                if (name.isEmpty()) continue;
                Label lbl = new Label("● " + name);
                boolean isMe = name.equals(currentUsername);
                lbl.setStyle(
                        "-fx-text-fill: " + (isMe ? ACCENT : TEXT_PRIMARY) + ";" +
                                "-fx-font-family: monospace;" +
                                "-fx-font-size: 12px;" +
                                "-fx-cursor: hand;"
                );
                // Click a username to start a /pm
                lbl.setOnMouseClicked(e -> {
                    if (!isMe) {
                        inputField.setText("/pm " + name + " ");
                        inputField.requestFocus();
                        inputField.positionCaret(inputField.getText().length());
                    }
                });
                userListBox.getChildren().add(lbl);
            }
        });
    }

    private void addRoomToList(String roomName) {
        Platform.runLater(() -> {
            // Avoid duplicates
            boolean exists = roomListBox.getChildren().stream()
                    .anyMatch(n -> n instanceof Label &&
                            ((Label) n).getText().equals("# " + roomName));
            if (exists) return;

            Label lbl = new Label("# " + roomName);
            lbl.setStyle(
                    "-fx-text-fill: " + TEXT_PRIMARY + ";" +
                            "-fx-font-family: monospace;" +
                            "-fx-font-size: 12px;" +
                            "-fx-cursor: hand;" +
                            "-fx-padding: 2 4 2 4;"
            );
            lbl.setOnMouseClicked(e -> {
                sendMessage("/join " + roomName);
            });
            lbl.setOnMouseEntered(e -> lbl.setStyle(
                    lbl.getStyle() + "-fx-background-color: " + BG_INPUT + ";"
            ));
            roomListBox.getChildren().add(lbl);
        });
    }

     
    // Sending Messages
    private void sendCurrentInput() {
        String text = inputField.getText().trim();
        if (text.isEmpty() || !connected) return;

        sendMessage(text);
        inputField.clear();

        // If user typed /join, add to room list locally
        if (text.startsWith("/join ")) {
            String room = text.substring(6).trim();
            if (!room.isEmpty()) addRoomToList(room);
        }
    }

    /**
     * Sends a pre-formed string to the server.
     * Must be called from the FX thread (or synchronised externally).
     */
    private void sendMessage(String message) {
        if (serverWriter != null && connected) {
            serverWriter.println(message);
        }
    }

     
    // Status & Error Helpers
    private void setStatus(boolean online) {
        if (online) {
            statusLabel.setText("● Connected");
            statusLabel.setStyle(
                    "-fx-text-fill: #9ece6a;" +
                            "-fx-font-size: 12px;" +
                            "-fx-font-family: monospace;"
            );
        } else {
            statusLabel.setText("● Disconnected");
            statusLabel.setStyle(
                    "-fx-text-fill: #f7768e;" +
                            "-fx-font-size: 12px;" +
                            "-fx-font-family: monospace;"
            );
            connected = false;
        }
    }

    private void showError(String msg) {
        appendSystemMessage("[ERROR] " + msg);
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle("Connection Error");
        alert.setHeaderText(null);
        alert.setContentText(msg);
        alert.getDialogPane().setStyle(
                "-fx-background-color: " + BG_SECONDARY + ";" +
                        "-fx-font-family: monospace;"
        );
        alert.showAndWait();
    }

     
    // Disconnection
    private void disconnect() {
        if (!connected) return;
        connected = false;
        if (serverWriter != null) {
            serverWriter.println("/quit");
            serverWriter.close();
        }
        try { if (serverReader != null) serverReader.close(); } catch (IOException ignored) {}
        try { if (socket     != null) socket.close();         } catch (IOException ignored) {}
        LOGGER.info("GUI client disconnected.");
    }

     
    // Utility Helpers
    private String extractAfter(String source, String marker) {
        int idx = source.indexOf(marker);
        if (idx < 0) return "";
        return source.substring(idx + marker.length())
                .replaceAll("\\*\\*\\*", "")
                .trim();
    }

    private TextField styledField(String initial) {
        TextField tf = new TextField(initial);
        tf.setStyle(
                "-fx-background-color: " + BG_INPUT + ";" +
                        "-fx-text-fill: " + TEXT_PRIMARY + ";" +
                        "-fx-font-family: monospace;" +
                        "-fx-font-size: 13px;" +
                        "-fx-padding: 6 10 6 10;" +
                        "-fx-background-radius: 4;"
        );
        tf.setPrefWidth(200);
        return tf;
    }

    private Label styledLabel(String text) {
        Label l = new Label(text);
        l.setStyle(
                "-fx-text-fill: " + TEXT_SECONDARY + ";" +
                        "-fx-font-family: monospace;" +
                        "-fx-font-size: 12px;"
        );
        return l;
    }
}