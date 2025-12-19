import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.Socket;
import java.util.Scanner;

/**
 * A simple TCP chat client.
 *
 * Features:
 * - Connects to the Server using a Socket.
 * - Sends messages typed in the console to the server.
 * - Receives broadcasts from the server concurrently (separate read thread).
 */
public class Client {

    /** Default host if none is provided. */
    private static final String DEFAULT_HOST = "localhost";

    /** Default port if none is provided. */
    private static final int DEFAULT_PORT = 12345;

    /**
     * Program entry point.
     *
     * Usage:
     * - java Client
     * - java Client localhost 12345
     */
    public static void main(String[] args) {
        String host = DEFAULT_HOST;
        int port = DEFAULT_PORT;

        if (args.length >= 1) host = args[0];
        if (args.length >= 2) {
            try {
                port = Integer.parseInt(args[1]);
            } catch (NumberFormatException ignored) {
                System.out.println("Invalid port provided, using default: " + DEFAULT_PORT);
            }
        }

        new Client().start(host, port);
    }

    /**
     * Connects to the server and starts console I/O loops.
     */
    private void start(String host, int port) {
        try (Socket socket = new Socket(host, port);
             BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
             PrintWriter out = new PrintWriter(socket.getOutputStream(), true);
             Scanner scanner = new Scanner(System.in)) {

            System.out.println("Connected to " + host + ":" + port);

            // Ask for username and send it as the first line (server expects this).
            System.out.print("Enter your username: ");
            String username = scanner.nextLine().trim();
            if (username.isEmpty()) username = "Anonymous";
            out.println(username);

            // Thread that continuously reads messages from the server (broadcasts).
            Thread readerThread = new Thread(() -> {
                try {
                    String line;
                    while ((line = in.readLine()) != null) {
                        System.out.println(line);
                    }
                } catch (IOException e) {
                    System.out.println("Disconnected from server.");
                }
            });
            readerThread.setName("server-listener");
            readerThread.setDaemon(true);
            readerThread.start();

            System.out.println("Type messages and press Enter. Use /quit (or exit) to leave.");
            while (true) {
                String msg = scanner.nextLine();
                out.println(msg);
                if (msg.equalsIgnoreCase("/quit") || msg.equalsIgnoreCase("exit")) {
                    break;
                }
            }

        } catch (IOException e) {
            System.err.println("Client error: " + e.getMessage());
        }
    }
}


