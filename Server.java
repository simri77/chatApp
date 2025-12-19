import java.io.BufferedReader;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * A simple multi-client TCP chat server.
 *
 * Core features:
 * - Uses ServerSocket / Socket (TCP).
 * - Handles multiple clients concurrently (one thread per client).
 * - Broadcasts messages to all connected clients (two-way communication).
 *
 * Optional feature:
 * - MySQL logging using JDBC (server-side only) in a background thread so chat never blocks.
 */
public class Server {

    private static final int DEFAULT_PORT = 12345;
    private final Set<ClientHandler> clients = ConcurrentHashMap.newKeySet();
    private final DatabaseLogger dbLogger;

    public Server(int port) {
        this.dbLogger = DatabaseLogger.fromSystemProperties();
        start(port);
    }

    public static void main(String[] args) {
        int port = DEFAULT_PORT;
        if (args.length >= 1) {
            try {
                port = Integer.parseInt(args[0]);
            } catch (NumberFormatException ignored) {
                System.out.println("Invalid port provided, using default: " + DEFAULT_PORT);
            }
        }
        new Server(port);
    }

    private void start(int port) {
        System.out.println("Chat server started on port " + port);
        System.out.println("MySQL logging: " + (dbLogger.isEnabled() ? "ENABLED" : "DISABLED"));

        try (ServerSocket serverSocket = new ServerSocket(port)) {
            while (true) {
                Socket socket = serverSocket.accept();
                socket.setTcpNoDelay(true);

                ClientHandler handler = new ClientHandler(this, socket);
                clients.add(handler);

                Thread t = new Thread(handler);
                t.setName("client-" + socket.getRemoteSocketAddress());
                t.start();
            }
        } catch (IOException e) {
            System.err.println("Server error: " + e.getMessage());
        } finally {
            try {
                dbLogger.close();
            } catch (IOException ignored) {
            }
        }
    }

    private void broadcast(String message) {
        for (ClientHandler client : clients) {
            if (!client.sendLine(message)) {
                clients.remove(client);
                client.closeQuietly();
            }
        }
    }

    private void onClientJoined(ClientHandler client) {
        String line = systemLine(client.name + " joined the chat");
        System.out.println(line);   // ✅ log join event on server
        broadcast(line);
    }

    private void onClientLeft(ClientHandler client) {
        clients.remove(client);
        if (client.name != null && !client.name.isBlank()) {
            String line = systemLine(client.name + " left the chat");
            System.out.println(line);  // ✅ log leave event on server
            broadcast(line);
        }
    }

    private void onClientMessage(String sender, String message) {
        Instant now = Instant.now();
        String formatted = chatLine(now, sender, message);
        System.out.println(formatted);
        broadcast(formatted);
        dbLogger.logAsync(sender, message, now);
    }

    private static String systemLine(String text) {
        String ts = LocalDateTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"));
        return "[" + ts + "] Server: " + text;
    }

    private static String chatLine(Instant timestamp, String sender, String message) {
        LocalDateTime dt = LocalDateTime.ofInstant(timestamp, ZoneId.systemDefault());
        String ts = dt.format(DateTimeFormatter.ofPattern("HH:mm:ss"));
        return "[" + ts + "] " + sender + ": " + message;
    }

    private static final class ClientHandler implements Runnable {
        private final Server server;
        private final Socket socket;
        private BufferedReader in;
        private PrintWriter out;
        private volatile boolean closed = false;
        private String name;

        private ClientHandler(Server server, Socket socket) {
            this.server = Objects.requireNonNull(server, "server");
            this.socket = Objects.requireNonNull(socket, "socket");
        }

        @Override
        public void run() {
            try {
                in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
                out = new PrintWriter(socket.getOutputStream(), true);

                out.println(systemLine("Welcome! Type /quit to leave."));
                out.println(systemLine("Enter your username (first line you send):"));

                name = in.readLine();
                if (name == null) return;
                name = name.trim();
                if (name.isBlank()) name = "Anonymous";

                out.println(systemLine("Hi " + name + "! You can now chat."));
                server.onClientJoined(this);

                String line;
                while ((line = in.readLine()) != null) {
                    line = line.trim();
                    if (line.isEmpty()) continue;

                    if (line.equalsIgnoreCase("/quit") || line.equalsIgnoreCase("exit")) {
                        out.println(systemLine("Goodbye!"));
                        break;
                    }
                    if (line.equalsIgnoreCase("/help")) {
                        out.println(systemLine("Commands: /help, /quit"));
                        continue;
                    }

                    server.onClientMessage(name, line);
                }
            } catch (SocketException e) {
            } catch (IOException e) {
                System.err.println("Client handler error: " + e.getMessage());
            } finally {
                closeQuietly();
                server.onClientLeft(this);
            }
        }

        private boolean sendLine(String line) {
            if (closed || out == null) return false;
            synchronized (this) {
                try {
                    out.println(line);
                    return !out.checkError();
                } catch (Exception e) {
                    return false;
                }
            }
        }

        private void closeQuietly() {
            closed = true;
            try { if (socket != null) socket.close(); } catch (IOException ignored) {}
            try { if (in != null) in.close(); } catch (IOException ignored) {}
            if (out != null) out.close();
        }
    }

    private static final class DatabaseLogger implements Runnable, Closeable {

        private record ChatRecord(String sender, String message, Instant timestamp) {}

        private final boolean enabled;
        private final String url;
        private final String user;
        private final String pass;
        private final BlockingQueue<ChatRecord> queue;
        private volatile boolean running = true;
        private final Thread worker;

        private Connection conn;
        private PreparedStatement insertStmt;

        private static DatabaseLogger fromSystemProperties() {
            boolean enabled = Boolean.parseBoolean(System.getProperty("db.enabled", "false"));
            String url = System.getProperty("db.url", "jdbc:mysql://localhost:3306/chatapp?useSSL=false&serverTimezone=UTC");
            String user = System.getProperty("db.user", "root");
            String pass = System.getProperty("db.pass", "");
            return new DatabaseLogger(enabled, url, user, pass);
        }

        private DatabaseLogger(boolean enabled, String url, String user, String pass) {
            this.enabled = enabled;
            this.url = url;
            this.user = user;
            this.pass = pass;
            this.queue = new LinkedBlockingQueue<>(10_000);

            this.worker = new Thread(this);
            this.worker.setName("db-logger");
            this.worker.setDaemon(true);
            this.worker.start();
        }

        private boolean isEnabled() { return enabled; }

        private void logAsync(String sender, String message, Instant timestamp) {
            if (!enabled) return;
            boolean offered = queue.offer(new ChatRecord(sender, message, timestamp));
            if (!offered) System.err.println("DB logger queue full; dropping message");
        }

        @Override
        public void run() {
            try { Class.forName("com.mysql.cj.jdbc.Driver"); } catch (Throwable ignored) {}
            while (running) {
                try {
                    ChatRecord record = queue.poll(500, TimeUnit.MILLISECONDS);
                    if (record == null) continue;

                    if (!ensureConnected()) continue;

                    insertStmt.setString(1, record.sender());
                    insertStmt.setString(2, record.message());
                    insertStmt.setTimestamp(3, Timestamp.from(record.timestamp()));
                    insertStmt.executeUpdate();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (SQLException e) {
                    closeDbQuietly();
                    System.err.println("DB write failed (chat continues): " + e.getMessage());
                    sleepQuietly(2000);
                } catch (Throwable t) {
                    System.err.println("Unexpected DB logger error (chat continues): " + t.getMessage());
                    sleepQuietly(2000);
                }
            }
            closeDbQuietly();
        }

        private boolean ensureConnected() {
            if (!enabled) return false;
            try {
                if (conn != null && !conn.isClosed()) return true;
                conn = DriverManager.getConnection(url, user, pass);
                insertStmt = conn.prepareStatement(
                        "INSERT INTO messages (sender, message, timestamp) VALUES (?, ?, ?)"
                );
                System.out.println("DB logger connected.");
                return true;
            } catch (SQLException e) {
                System.err.println("DB unavailable (chat continues): " + e.getMessage());
                closeDbQuietly();
                sleepQuietly(2000);
                return false;
            }
        }

        private void closeDbQuietly() {
            try { if (insertStmt != null) insertStmt.close(); } catch (SQLException ignored) {}
            insertStmt = null;
            try { if (conn != null) conn.close(); } catch (SQLException ignored) {}
            conn = null;
        }

        private static void sleepQuietly(long millis) {
            try { Thread.sleep(millis); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }

        @Override
        public void close() throws IOException { running = false; }
    }
}
