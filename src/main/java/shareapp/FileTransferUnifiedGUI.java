package shareapp;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import javax.swing.*;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.atomic.AtomicBoolean;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.UnsupportedFlavorException;

public class FileTransferUnifiedGUI extends JFrame {
    // Server controls
    private final JTextField serverIpField;
    private final JTextField serverPortField;
    private final JButton startServerButton;
    private final JButton stopServerButton;
    private ServerThread serverThread;
    private final AtomicBoolean serverRunning = new AtomicBoolean(false);

    // Client controls
    private final JTextField clientHostField;
    private final JTextField clientPortField;
    private final JTextField clientFileField;
    private final JButton browseButton;
    private final JButton sendButton;
    private final JFileChooser fileChooser;

    // Shared log/metrics
    private final JTextArea logArea;
    private final JLabel metricsLabel;
    private final JButton testConnectionButton;

    // Save folder for received files
    private File saveFolder = new File(System.getProperty("user.home"));
    private final JButton chooseSaveFolderButton = new JButton("Choose Save Folder");
    private final JLabel saveFolderLabel = new JLabel("Save to: " + saveFolder.getAbsolutePath());

    public FileTransferUnifiedGUI() {
        setTitle("File Transfer - Unified Server & Client");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(900, 400);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());

        // Server panel
        JPanel serverPanel = new JPanel(new GridLayout(5, 1, 5, 5));
        serverIpField = new JTextField(getLocalIp());
        serverIpField.setEditable(false);
        serverPortField = new JTextField("5000");
        startServerButton = new JButton("Start Server");
        stopServerButton = new JButton("Stop Server");
        stopServerButton.setEnabled(false);
        serverPanel.setBorder(BorderFactory.createTitledBorder("Server"));
        serverPanel.add(new JLabel("Server IP:"));
        serverPanel.add(serverIpField);
        serverPanel.add(new JLabel("Port:"));
        serverPanel.add(serverPortField);
        JPanel serverBtnPanel = new JPanel();
        serverBtnPanel.add(startServerButton);
        serverBtnPanel.add(stopServerButton);
        serverPanel.add(serverBtnPanel);

        // Save folder controls
        JPanel saveFolderPanel = new JPanel(new BorderLayout());
        saveFolderPanel.add(chooseSaveFolderButton, BorderLayout.WEST);
        saveFolderPanel.add(saveFolderLabel, BorderLayout.CENTER);
        serverPanel.add(saveFolderPanel);

        // Initialize client controls before use
        clientHostField = new JTextField(getWindowsDefaultGateway());
        clientPortField = new JTextField("5000");
        clientFileField = new JTextField();
        clientFileField.setEditable(false);
        browseButton = new JButton("Browse");
        sendButton = new JButton("Send");
        fileChooser = new JFileChooser();

        JPanel clientPanel = new JPanel();
        clientPanel.setLayout(new BoxLayout(clientPanel, BoxLayout.Y_AXIS));
        clientPanel.setBorder(BorderFactory.createTitledBorder("Client"));
        clientPanel.add(new JLabel("Server Host:"));
        clientPanel.add(clientHostField);
        clientPanel.add(new JLabel("Server Port:"));
        clientPanel.add(clientPortField);

        // Drag-and-drop area for file selection
        JPanel dropPanel = new JPanel();
        dropPanel.setPreferredSize(new Dimension(200, 60));
        dropPanel.setBorder(BorderFactory.createTitledBorder("Drop file here"));
        JLabel dropLabel = new JLabel("Drop file here", SwingConstants.CENTER);
        dropPanel.setLayout(new BorderLayout());
        dropPanel.add(dropLabel, BorderLayout.CENTER);
        dropPanel.setTransferHandler(new TransferHandler() {
            @Override
            public boolean canImport(TransferSupport support) {
                return support.isDataFlavorSupported(DataFlavor.javaFileListFlavor);
            }
            @Override
            public boolean importData(TransferSupport support) {
                if (!canImport(support)) return false;
                try {
                    java.util.List<File> droppedFiles = (java.util.List<File>) support.getTransferable().getTransferData(DataFlavor.javaFileListFlavor);
                    if (!droppedFiles.isEmpty()) {
                        File file = droppedFiles.get(0);
                        clientFileField.setText(file.getAbsolutePath());
                        dropLabel.setText("Selected: " + file.getName());
                        log("File selected by drag and drop: " + file.getAbsolutePath());
                        return true;
                    }
                } catch (UnsupportedFlavorException | IOException ex) {
                    log("Drag and drop error: " + ex.getMessage());
                }
                return false;
            }
        });
        clientPanel.add(dropPanel);
        clientPanel.add(clientFileField);
        clientPanel.add(browseButton);
        clientPanel.add(sendButton);

        // Side by side layout
        JPanel mainPanel = new JPanel(new GridLayout(1, 2, 10, 10));
        mainPanel.add(serverPanel);
        mainPanel.add(clientPanel);
        add(mainPanel, BorderLayout.NORTH);

        // Metrics and test connection panel
        JPanel metricsPanel = new JPanel(new BorderLayout());
        metricsLabel = new JLabel("Speed: 0 B/s | Progress: 0% | Bytes: 0/0");
        testConnectionButton = new JButton("Test Connection");
        metricsPanel.add(metricsLabel, BorderLayout.CENTER);
        metricsPanel.add(testConnectionButton, BorderLayout.EAST);
        add(metricsPanel, BorderLayout.SOUTH);

        // Log area
        logArea = new JTextArea();
        logArea.setEditable(false);
        JScrollPane scrollPane = new JScrollPane(logArea);
        add(scrollPane, BorderLayout.CENTER);

        // Action listeners
        startServerButton.addActionListener(this::onStartServer);
        stopServerButton.addActionListener(this::onStopServer);
        browseButton.addActionListener(this::onBrowse);
        sendButton.addActionListener(this::onSend);
        testConnectionButton.addActionListener(this::onTestConnection);
        chooseSaveFolderButton.addActionListener(e -> {
            e.getActionCommand();
            onChooseSaveFolder();
        });
    }

    private String getLocalIp() {
        try {
            return InetAddress.getLocalHost().getHostAddress();
        } catch (UnknownHostException e) {
            return "127.0.0.1";
        }
    }

    // Server logic
    private void onStartServer(ActionEvent e) {
        e.getActionCommand();
        int port;
        try {
            port = Integer.parseInt(serverPortField.getText().trim());
        } catch (NumberFormatException ex) {
            log("Invalid server port number.");
            return;
        }
        serverRunning.set(true);
        serverThread = new ServerThread(port);
        serverThread.start();
        startServerButton.setEnabled(false);
        stopServerButton.setEnabled(true);
        log("Server started on IP: " + serverIpField.getText() + ", port: " + port);
    }

    private void onStopServer(ActionEvent e) {
        e.getActionCommand();
        serverRunning.set(false);
        if (serverThread != null) {
            serverThread.interrupt();
        }
        startServerButton.setEnabled(true);
        stopServerButton.setEnabled(false);
        log("Server stopped.");
    }

    // Client logic
    private void onBrowse(ActionEvent e) {
        e.getActionCommand();
        int result = fileChooser.showOpenDialog(this);
        if (result == JFileChooser.APPROVE_OPTION) {
            File file = fileChooser.getSelectedFile();
            clientFileField.setText(file.getAbsolutePath());
        }
    }

    private void onSend(ActionEvent e) {
        e.getActionCommand();
        String host = clientHostField.getText().trim();
        String portStr = clientPortField.getText().trim();
        String filePath = clientFileField.getText().trim();
        if (host.isEmpty() || portStr.isEmpty() || filePath.isEmpty()) {
            log("Please fill all client fields and select a file.");
            return;
        }
        int port;
        try {
            port = Integer.parseInt(portStr);
        } catch (NumberFormatException ex) {
            log("Invalid client port number.");
            return;
        }
        File file = new File(filePath);
        if (!file.exists()) {
            log("File does not exist: " + filePath);
            return;
        }
        new Thread(() -> sendFile(host, port, file)).start();
    }

    private void sendFile(String host, int port, File file) {
        long startTime = System.currentTimeMillis();
        try (Socket socket = new Socket(host, port);
             FileInputStream fis = new FileInputStream(file);
             java.io.OutputStream output = socket.getOutputStream()) {
            log("Connecting to server " + host + ":" + port);
            // Protocol: 4 bytes filename length, N bytes filename (UTF-8), 8 bytes file size, then file bytes
            byte[] nameBytes = file.getName().getBytes("UTF-8");
            int nameLen = nameBytes.length;
            output.write(new byte[] {
                (byte)(nameLen >> 24), (byte)(nameLen >> 16), (byte)(nameLen >> 8), (byte)(nameLen)
            });
            output.write(nameBytes);
            long fileSize = file.length();
            output.write(new byte[] {
                (byte)(fileSize >> 56), (byte)(fileSize >> 48), (byte)(fileSize >> 40), (byte)(fileSize >> 32),
                (byte)(fileSize >> 24), (byte)(fileSize >> 16), (byte)(fileSize >> 8), (byte)(fileSize)
            });
            byte[] buf = new byte[65536]; // 64KB buffer
            int read;
            long sent = 0;
            long lastUpdate = System.currentTimeMillis();
            long lastSent = 0;
            while ((read = fis.read(buf)) != -1) {
                output.write(buf, 0, read);
                sent += read;
                long now = System.currentTimeMillis();
                if (now - lastUpdate > 1000) {
                    long speed = ((sent - lastSent) * 1000) / (now - lastUpdate + 1);
                    updateMetrics(speed, sent, fileSize);
                    lastUpdate = now;
                    lastSent = sent;
                }
                // Only log every 1MB for performance
                if (sent - lastSent >= (1 << 20)) {
                    log("Sent " + sent + "/" + fileSize + " bytes");
                }
            }
            output.flush();
            long elapsed = System.currentTimeMillis() - startTime;
            updateMetrics(0, fileSize, fileSize);
            log("File sent successfully in " + elapsed + " ms");
        } catch (IOException ex) {
            log("Send error: " + ex.getMessage());
        }
    }

    private void updateMetrics(long speed, long done, long total) {
        SwingUtilities.invokeLater(() -> {
            int percent = (total > 0) ? (int) (done * 100 / total) : 0;
            String speedStr = (speed > 1024 * 1024) ? (speed / (1024 * 1024)) + " MB/s" : (speed > 1024 ? (speed / 1024) + " KB/s" : speed + " B/s");
            metricsLabel.setText("Speed: " + speedStr + " | Progress: " + percent + "% | Bytes: " + done + "/" + total);
        });
    }

    private void log(String message) {
        SwingUtilities.invokeLater(() -> {
            logArea.append(message + "\n");
            logArea.setCaretPosition(logArea.getDocument().getLength());
        });
    }

    // Test connection logic
    private void onTestConnection(ActionEvent e) {
        e.getActionCommand();
        String host = clientHostField.getText().trim();
        String portStr = clientPortField.getText().trim();
        if (host.isEmpty() || portStr.isEmpty()) {
            log("Please enter server host and port to test connection.");
            return;
        }
        int port;
        try {
            port = Integer.parseInt(portStr);
        } catch (NumberFormatException ex) {
            log("Invalid port number for test connection.");
            return;
        }
        new Thread(() -> {
            try (Socket socket = new Socket(host, port)) {
                socket.getRemoteSocketAddress();
                log("Test connection successful to " + host + ":" + port);
            } catch (IOException ex) {
                log("Test connection failed: " + ex.getMessage());
            }
        }).start();
    }

    // Server thread
    private class ServerThread extends Thread {
        private final int port;
        private ServerSocket serverSocket;
        public ServerThread(int port) {
            this.port = port;
        }
        @Override
        public void run() {
            try {
                serverSocket = new ServerSocket(port);
                while (serverRunning.get()) {
                    try {
                        Socket client = serverSocket.accept();
                        log("Client connected: " + client.getInetAddress());
                        new Thread(() -> handleClient(client)).start();
                    } catch (IOException ex) {
                        if (serverRunning.get()) log("Error: " + ex.getMessage());
                    }
                }
            } catch (IOException ex) {
                log("Server error: " + ex.getMessage());
            } finally {
                try { if (serverSocket != null) serverSocket.close(); } catch (IOException ignored) {}
            }
        }
        private void handleClient(Socket client) {
            long startTime = System.currentTimeMillis();
            try {
                java.io.InputStream input = client.getInputStream();
                // Protocol: 4 bytes filename length, N bytes filename (UTF-8), 8 bytes file size, then file bytes
                byte[] lenBytes = input.readNBytes(4);
                int nameLen = ((lenBytes[0] & 0xFF) << 24) | ((lenBytes[1] & 0xFF) << 16) | ((lenBytes[2] & 0xFF) << 8) | (lenBytes[3] & 0xFF);
                byte[] nameBytes = input.readNBytes(nameLen);
                String filename = new String(nameBytes, java.nio.charset.StandardCharsets.UTF_8);
                filename = filename.replaceAll("[^a-zA-Z0-9._-]", "_"); // sanitize filename
                byte[] sizeBytes = input.readNBytes(8);
                long fileSize = 0;
                for (int i = 0; i < 8; i++) fileSize = (fileSize << 8) | (sizeBytes[i] & 0xFF);
                File file = new File(saveFolder, "received_" + filename);
                try (FileOutputStream fos = new FileOutputStream(file)) {
                    byte[] buf = new byte[65536]; // 64KB buffer
                    int read;
                    long received = 0;
                    long lastUpdate = System.currentTimeMillis();
                    long lastReceived = 0;
                    while (received < fileSize && (read = input.read(buf, 0, (int)Math.min(buf.length, fileSize - received))) != -1) {
                        fos.write(buf, 0, read);
                        received += read;
                        long now = System.currentTimeMillis();
                        if (now - lastUpdate > 1000) {
                            long speed = ((received - lastReceived) * 1000) / (now - lastUpdate + 1);
                            updateMetrics(speed, received, fileSize);
                            lastUpdate = now;
                            lastReceived = received;
                        }
                        // Only log every 1MB for performance
                        if (received - lastReceived >= (1 << 20)) {
                            log("Received " + received + "/" + fileSize + " bytes");
                        }
                    }
                } catch (IOException ex) {
                    log("File save error: " + ex.getMessage());
                }
                long elapsed = System.currentTimeMillis() - startTime;
                updateMetrics(0, fileSize, fileSize);
                log("File received: " + filename + " (" + fileSize + " bytes) in " + elapsed + " ms");
            } catch (IOException ex) {
                log("Receive error: " + ex.getMessage());
            } finally {
                try { client.close(); } catch (IOException ignored) {}
            }
        }
    }

    // Handler for choosing save folder
    private void onChooseSaveFolder() {
        JFileChooser chooser = new JFileChooser();
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        chooser.setDialogTitle("Select folder to save received files");
        int result = chooser.showOpenDialog(this);
        if (result == JFileChooser.APPROVE_OPTION) {
            saveFolder = chooser.getSelectedFile();
            saveFolderLabel.setText("Save to: " + saveFolder.getAbsolutePath());
            log("Save folder set to: " + saveFolder.getAbsolutePath());
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new FileTransferUnifiedGUI().setVisible(true));
    }

    // Get the default gateway IP by running 'ipconfig' and parsing the output (Windows only)
    private String getWindowsDefaultGateway() {
        log("[DEBUG] Running ipconfig to try to find the default gateway for autofill...");
        java.util.List<String> gatewayCandidates = new java.util.ArrayList<>();
        java.util.List<String> allLines = new java.util.ArrayList<>();
        try {
            Process process = Runtime.getRuntime().exec("ipconfig");
            java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.InputStreamReader(process.getInputStream()));
            String line;
            boolean inActiveWifiSection = false;
            boolean expectGatewayNextLine = false;
            while ((line = reader.readLine()) != null) {
                log("[ipconfig] " + line);
                allLines.add(line);
                String trimmed = line.trim();
                
                // Detect adapter headers
                if (line.contains("adapter") && !line.startsWith(" ")) {
                    // Check if it's a WiFi adapter AND active (not disconnected)
                    if ((trimmed.toLowerCase().contains("wireless lan adapter wifi") || trimmed.toLowerCase().contains("wi-fi")) 
                        && !trimmed.toLowerCase().contains("local area connection*")) {
                        log("[DEBUG] Found WiFi adapter: " + trimmed);
                        inActiveWifiSection = true;
                    } else {
                        inActiveWifiSection = false;
                    }
                }
                
                // If we see "Media disconnected", mark section as inactive
                if (inActiveWifiSection && trimmed.toLowerCase().contains("media disconnected")) {
                    log("[DEBUG] WiFi adapter is disconnected, skipping");
                    inActiveWifiSection = false;
                }
                
                // Look for gateway lines in active WiFi section
                if (expectGatewayNextLine) {
                    log("[DEBUG] Checking continuation line for gateway: '" + trimmed + "'");
                    if (!trimmed.isEmpty() && isLikelyIPv4(trimmed)) {
                        log("[DEBUG] Found IPv4 gateway on continuation line: " + trimmed);
                        gatewayCandidates.add(trimmed);
                        return trimmed;
                    }
                    expectGatewayNextLine = false;
                }
                
                if (inActiveWifiSection && trimmed.toLowerCase().startsWith("default gateway")) {
                    log("[DEBUG] Found 'Default Gateway' line in active WiFi section: " + trimmed);
                    String[] parts = trimmed.split(":", 2);
                    if (parts.length > 1) {
                        String gw = parts[1].trim();
                        log("[DEBUG] Extracted gateway string: '" + gw + "'");
                        if (!gw.isEmpty()) {
                            gatewayCandidates.add(gw);
                            if (isLikelyIPv4(gw)) {
                                log("[DEBUG] Found IPv4 gateway: " + gw);
                                return gw;
                            } else {
                                log("[DEBUG] Gateway is IPv6 or empty, checking next line");
                                expectGatewayNextLine = true;
                            }
                        } else {
                            log("[DEBUG] Gateway field empty, checking next line");
                            expectGatewayNextLine = true;
                        }
                    }
                }
            }
            log("[DEBUG] No IPv4 default gateway found in ipconfig output.");
            if (!gatewayCandidates.isEmpty()) {
                log("[DEBUG] Gateway candidates found: " + gatewayCandidates);
            }
            log("[SUMMARY] ipconfig output lines read: " + allLines.size());
            log("[SUMMARY] Gateway candidates: " + gatewayCandidates);
            log("[SUMMARY] Autofill result: " + (gatewayCandidates.isEmpty() ? "<none>" : "checking candidates..."));
            // Fallback: use any IPv4 gateway found
            for (String candidate : gatewayCandidates) {
                if (isLikelyIPv4(candidate)) {
                    log("[SUMMARY] Using fallback IPv4 gateway: " + candidate);
                    return candidate;
                }
            }
        } catch (IOException e) {
            log("[DEBUG] Exception while running ipconfig: " + e.getMessage());
        }
        return "";
    }

    // Helper to check if a string is likely an IPv4 address
    private boolean isLikelyIPv4(String s) {
        return s.matches("\\d+\\.\\d+\\.\\d+\\.\\d+");
    }
}
