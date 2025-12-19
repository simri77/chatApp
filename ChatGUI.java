import javax.swing.*;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.Socket;

/**
 * A GUI chat client for the TCP chat server.
 *
 * Features:
 * - Connects to the Server using a Socket.
 * - GUI for entering username, displaying chat, and sending messages.
 * - Receives broadcasts from the server concurrently.
 */
public class ChatGUI extends JFrame {

    private static final String DEFAULT_HOST = "localhost";
    private static final int DEFAULT_PORT = 12345;

    private JTextField hostField;
    private JTextField portField;
    private JTextField usernameField;
    private JButton connectButton;
    private JPanel chatPanel;
    private JScrollPane scrollPane;
    private JTextField messageField;
    private JButton sendButton;

    private Socket socket;
    private BufferedReader in;
    private PrintWriter out;
    private Thread readerThread;
    private String myUsername;

    public ChatGUI() {
        setTitle("Chat Client");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(450, 650); // Tall and narrow like a mobile app
        setLayout(new BorderLayout());

        // Connection panel
        JPanel connectionPanel = new JPanel(new GridLayout(2, 4));
        connectionPanel.add(new JLabel("Host:"));
        hostField = new JTextField(DEFAULT_HOST);
        connectionPanel.add(hostField);
        connectionPanel.add(new JLabel("Port:"));
        portField = new JTextField(String.valueOf(DEFAULT_PORT));
        connectionPanel.add(portField);
        connectionPanel.add(new JLabel("Username:"));
        usernameField = new JTextField();
        connectionPanel.add(usernameField);
        connectButton = new JButton("Connect");
        connectionPanel.add(connectButton);

        add(connectionPanel, BorderLayout.NORTH);

        // Chat area
        chatPanel = new JPanel();
        chatPanel.setLayout(new BoxLayout(chatPanel, BoxLayout.Y_AXIS));
        chatPanel.setBackground(new Color(230, 235, 240)); // Telegram light blue background
        scrollPane = new JScrollPane(chatPanel);
        scrollPane.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_ALWAYS);
        add(scrollPane, BorderLayout.CENTER);

        // Message panel
        JPanel messagePanel = new JPanel(new BorderLayout(10, 10));
        messagePanel.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        messagePanel.setBackground(Color.WHITE);

        messageField = new JTextField();
        messageField.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(new Color(200, 200, 200), 1, true),
            BorderFactory.createEmptyBorder(8, 10, 8, 10)
        ));

        sendButton = new JButton("SEND");
        sendButton.setBackground(new Color(36, 139, 207)); // Telegram Blue
        sendButton.setForeground(Color.WHITE);
        sendButton.setFocusPainted(false);
        sendButton.setFont(new Font("Arial", Font.BOLD, 12));

        messagePanel.add(messageField, BorderLayout.CENTER);
        messagePanel.add(sendButton, BorderLayout.EAST);
        add(messagePanel, BorderLayout.SOUTH);

        // Initially disable message input
        messageField.setEnabled(false);
        sendButton.setEnabled(false);

        // Event listeners
        connectButton.addActionListener(new ConnectAction());
        sendButton.addActionListener(new SendAction());
        messageField.addActionListener(new SendAction()); // Enter key

        setVisible(true);
    }

    private class ConnectAction implements ActionListener {
        @Override
        public void actionPerformed(ActionEvent e) {
            String host = hostField.getText().trim();
            int port;
            try {
                port = Integer.parseInt(portField.getText().trim());
            } catch (NumberFormatException ex) {
                JOptionPane.showMessageDialog(ChatGUI.this, "Invalid port number.");
                return;
            }
            String username = usernameField.getText().trim();
            if (username.isEmpty()) {
                username = "Anonymous";
            }
            myUsername = username;

            try {
                socket = new Socket(host, port);
                in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
                out = new PrintWriter(socket.getOutputStream(), true);

                // Send username
                out.println(username);

                // Start reader thread
                readerThread = new Thread(new ServerReader());
                readerThread.setDaemon(true);
                readerThread.start();

                // Update UI
                connectButton.setEnabled(false);
                hostField.setEnabled(false);
                portField.setEnabled(false);
                usernameField.setEnabled(false);
                messageField.setEnabled(true);
                sendButton.setEnabled(true);
                messageField.requestFocus();

            } catch (IOException ex) {
                JOptionPane.showMessageDialog(ChatGUI.this, "Failed to connect: " + ex.getMessage());
            }
        }
    }

    private class SendAction implements ActionListener {
        @Override
        public void actionPerformed(ActionEvent e) {
            String message = messageField.getText().trim();
            if (!message.isEmpty()) {
                out.println(message);
                messageField.setText("");
                if (message.equalsIgnoreCase("/quit") || message.equalsIgnoreCase("exit")) {
                    disconnect();
                }
            }
        }
    }

    private class ServerReader implements Runnable {
        @Override
        public void run() {
            try {
                String line;
                while ((line = in.readLine()) != null) {
                    final String msg = line;
                    SwingUtilities.invokeLater(() -> addMessage(msg));
                }
            } catch (IOException e) {
                SwingUtilities.invokeLater(() -> {
                    addPlainMessage("Disconnected from server.");
                    disconnect();
                });
            }
        }
    }

    private void addMessage(String msg) {
        if (msg.startsWith("[") && msg.contains("] ")) {
            int endBracket = msg.indexOf("] ");
            if (endBracket > 0) {
                String timeAndSender = msg.substring(1, endBracket);
                String messageText = msg.substring(endBracket + 2);
                int spaceIndex = timeAndSender.lastIndexOf(" ");
                if (spaceIndex > 0) {
                    String time = timeAndSender.substring(0, spaceIndex);
                    String sender = timeAndSender.substring(spaceIndex + 1);
                    boolean isSystem = sender.equals("Server");
                    boolean isMine = sender.equals(myUsername);
                    MessageBubble bubble = new MessageBubble(sender, messageText, time, isMine, isSystem);
                    // Remove the last glue if it exists, add bubble, then add new glue
                    Component[] components = chatPanel.getComponents();
                    for (Component c : components) {
                        if (c instanceof Box.Filler) chatPanel.remove(c);
                    }
                    chatPanel.add(bubble);
                    chatPanel.add(Box.createVerticalGlue()); // Keeps bubbles at the top
                } else {
                    addPlainMessage(msg);
                }
            } else {
                addPlainMessage(msg);
            }
        } else {
            addPlainMessage(msg);
        }
        chatPanel.revalidate();
        chatPanel.repaint();
        
        // Auto-scroll to bottom
        SwingUtilities.invokeLater(() -> {
            JScrollBar vertical = scrollPane.getVerticalScrollBar();
            vertical.setValue(vertical.getMaximum());
        });
    }

    private void addPlainMessage(String msg) {
        MessageBubble bubble = new MessageBubble("", msg, "", false, true);
        chatPanel.add(bubble);
    }

    private void disconnect() {
        try {
            if (socket != null) socket.close();
        } catch (IOException ignored) {}
        connectButton.setEnabled(true);
        hostField.setEnabled(true);
        portField.setEnabled(true);
        usernameField.setEnabled(true);
        messageField.setEnabled(false);
        sendButton.setEnabled(false);
    }

    private class MessageBubble extends JPanel {
        public MessageBubble(String sender, String message, String time, boolean isMine, boolean isSystem) {
            if (isSystem) {
                setLayout(new FlowLayout(FlowLayout.CENTER));
                setOpaque(false);
                setBorder(BorderFactory.createEmptyBorder(5, 10, 5, 10));
                String html = "<html><div style='text-align: center; color: gray; font-size: 10px;'>" + message + " " + time + "</div></html>";
                JLabel label = new JLabel(html);
                add(label);
            } else {
                setLayout(new FlowLayout(isMine ? FlowLayout.RIGHT : FlowLayout.LEFT));
                setOpaque(false);
                setBorder(BorderFactory.createEmptyBorder(5, 10, 5, 10));

                // The actual bubble
                JPanel bubble = new JPanel() {
                    @Override
                    protected void paintComponent(Graphics g) {
                        Graphics2D g2 = (Graphics2D) g.create();
                        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        // Telegram Colors: Blue for "Mine", White for "Others"
                        g2.setColor(isMine ? new Color(0, 122, 255) : Color.WHITE);
                        g2.fillRoundRect(0, 0, getWidth(), getHeight(), 15, 15);
                        g2.dispose();
                    }
                };
                bubble.setLayout(new BorderLayout());
                bubble.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
                bubble.setOpaque(false);

                // Content
                String html = "<html><div style='width: 200px;'>" +
                        (isMine ? "" : "<b style='color: #248bcf;'>" + sender + "</b><br>") +
                        message.replace("\n", "<br>") +
                        "<br><div style='text-align: right; color: gray; font-size: 8px;'>" + time + "</div>" +
                        "</div></html>";
                
                JLabel textLabel = new JLabel(html);
                bubble.add(textLabel, BorderLayout.CENTER);

                add(bubble);
            }
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(ChatGUI::new);
    }
}