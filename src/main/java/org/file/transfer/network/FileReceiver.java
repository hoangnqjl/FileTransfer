package org.file.transfer.network;

<<<<<<< HEAD
=======
import org.file.transfer.controller.MainController;
>>>>>>> parent of 6cc026f (update new)
import org.file.transfer.model.FilePacket;
import org.file.transfer.utils.Logger;

import java.io.*;
import java.net.*;
<<<<<<< HEAD
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
=======
import java.nio.file.*;
>>>>>>> parent of 6cc026f (update new)

public class FileReceiver {
    private final DatagramSocket socket;
    private final FileSender fileSender;

<<<<<<< HEAD
    public FileReceiver(TransferManager manager, int requestedPort, String passkey) throws SocketException {
        this.myPasskey = passkey;

        // Bind socket to fixed port
        this.socket = new DatagramSocket(requestedPort);

        int actualPort = socket.getLocalPort();

        // Get local IP
        String localIp;
        try {
            localIp = InetAddress.getLocalHost().getHostAddress();
        } catch (Exception e) {
            localIp = "Unknown";
        }

        Logger.log("[RECEIVER] ═══════════════════════════════════");
        Logger.log("[RECEIVER] Bound to: " + localIp + ":" + actualPort);
        Logger.log("[RECEIVER] Passkey: " + myPasskey);
        Logger.log("[RECEIVER] ═══════════════════════════════════");
=======
    public FileReceiver(TransferManager manager, int requestedPort) throws SocketException {
        this.manager = manager;
        this.controller = manager.getController();

        // Tạo socket với port random hoặc cố định
        this.socket = requestedPort == 0
                ? new DatagramSocket(0)
                : new DatagramSocket(requestedPort);

        int actualPort = socket.getLocalPort();   // ← LẤY CỔNG THẬT Ở ĐÂY

        System.out.println("[DEBUG] FileReceiver: Đã bind vào cổng " + actualPort);

        // GỌI NGAY ĐỂ HIỂN THỊ LÊN GIAO DIỆN
        controller.setListeningPort(actualPort);
        controller.updateStatus("Đang lắng nghe trên cổng " + actualPort + "...");
>>>>>>> parent of 6cc026f (update new)

        this.fileSender = new FileSender(manager);
        startReceivingLoop();
    }

    public int getPort() {
        return socket.getLocalPort();
    }

    public DatagramSocket getSocket() {
        return socket;
    }

    public void close() {
        if (socket != null && !socket.isClosed()) {
            socket.close();
            Logger.log("[RECEIVER] Socket closed on port " + getPort());
        }
    }

    private void startReceivingLoop() {
        new Thread(() -> {
            byte[] buffer = new byte[70000];
            while (!socket.isClosed()) {
                try {
                    DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                    socket.receive(packet);

<<<<<<< HEAD
                    // Handle small packets (PING, AUTH, or PUNCH)
=======
                    // Xử lý PING
>>>>>>> parent of 6cc026f (update new)
                    if (packet.getLength() < 200) {
                        String msg = new String(packet.getData(), 0, packet.getLength());
                        if (msg.startsWith("PING_FROM_P2P_APP")) {
                            String pong = "PONG_FROM_P2P_APP_OK";
                            DatagramPacket reply = new DatagramPacket(
                                    pong.getBytes(), pong.length(),
                                    packet.getAddress(), packet.getPort()
                            );
                            socket.send(reply);
                            Logger.log("[RECEIVER] ← PING from " + senderIp + ":" + packet.getPort());
                            Logger.log("[RECEIVER] → PONG");
                            continue;
                        }
<<<<<<< HEAD

                        // 2. HOLE PUNCH packets
                        if (HolePunchingManager.isPunchPacket(msg)) {
                            HolePunchingManager.handleIncomingPunch(socket, packet, msg);
                            continue;
                        }

                        // 3. AUTH REQUEST: "AUTH_REQUEST:<PASSKEY>"
                        if (msg.startsWith("AUTH_REQUEST:")) {
                            String receivedPasskey = msg.split(":")[1];
                            String responseMsg;
                            if (this.myPasskey.equals(receivedPasskey)) {
                                authenticatedIps.add(senderIp);
                                responseMsg = "AUTH_RESPONSE:OK";
                                Logger.log("[RECEIVER] ✓ AUTH SUCCESS from " + senderIp + ":" + packet.getPort());
                            } else {
                                responseMsg = "AUTH_RESPONSE:FAIL";
                                Logger.log("[RECEIVER] ✗ AUTH FAILED from " + senderIp + " (Wrong Passkey: "
                                        + receivedPasskey + ")");
                            }
                            DatagramPacket reply = new DatagramPacket(
                                    responseMsg.getBytes(), responseMsg.length(),
                                    packet.getAddress(), packet.getPort());
                            socket.send(reply);
                            continue;
                        }
                    }

                    // 4. FILE PACKET (Only if authenticated)
                    if (!authenticatedIps.contains(senderIp)) {
                        Logger.log("[RECEIVER] ✗ Rejected unauthenticated packet from: " + senderIp);
                        continue;
=======
>>>>>>> parent of 6cc026f (update new)
                    }

                    // Check Network Mode
                    if (!org.file.transfer.utils.SettingsManager.getInstance().isAllowExternal()) {
                        InetAddress senderAddr = packet.getAddress();
                        if (!senderAddr.isSiteLocalAddress() && !senderAddr.isLoopbackAddress()) {
                            Logger.log("[RECEIVER] ✗ Blocked external connection from: " + senderIp);
                            continue;
                        }
                    }

                    // Parse and handle file packet
                    ObjectInputStream ois = new ObjectInputStream(
                            new ByteArrayInputStream(packet.getData(), 0, packet.getLength())
                    );
                    FilePacket fp = (FilePacket) ois.readObject();

                    fileSender.sendAck(fp.packetId(), packet.getAddress(), packet.getPort());
                    handleFilePacket(fp, packet.getAddress());

                } catch (SocketException e) {
                    if (socket.isClosed()) break;
                } catch (Exception e) {
                    // Don't log every error, as punch packets may cause ClassNotFoundException
                    // Only log if it's not a common error
                    if (!e.getMessage().contains("local class incompatible")) {
                        Logger.log("[RECEIVER] Packet handling error: " + e.getMessage());
                    }
                }
            }
        }).start();
    }

    private void handleFilePacket(FilePacket fp, InetAddress fromIp) {
        try {
            String downloadDir = org.file.transfer.utils.SettingsManager.getInstance().getDownloadDirectory();
            File outputFile = new File(downloadDir, fp.fileName());

            // Create file if first packet
            if (fp.packetId() == 0) {
                outputFile.createNewFile();
                Logger.log("[RECEIVER] ═══════════════════════════════════");
                Logger.log("[RECEIVER] New file transfer started");
                Logger.log("[RECEIVER] File: " + fp.fileName());
                Logger.log("[RECEIVER] Size: " + fp.fileSize() + " bytes");
                Logger.log("[RECEIVER] Packets: " + fp.totalPackets());
                Logger.log("[RECEIVER] From: " + fromIp.getHostAddress());
                Logger.log("[RECEIVER] ═══════════════════════════════════");
            }

            // Write data to file
            try (RandomAccessFile raf = new RandomAccessFile(outputFile, "rw")) {
                long offset = (long) fp.packetId() * 60000;
                raf.seek(offset);
                raf.write(fp.data());
            }

            // If last packet, notify completion
            if (fp.isLast()) {
                Logger.log("[RECEIVER] ═══════════════════════════════════");
                Logger.log("[RECEIVER] ✓✓✓ FILE RECEIVED! ✓✓✓");
                Logger.log("[RECEIVER] File: " + outputFile.getName());
                Logger.log("[RECEIVER] Path: " + outputFile.getAbsolutePath());
                Logger.log("[RECEIVER] ═══════════════════════════════════");
            } else {
                // Log progress every 100 packets
                if (fp.packetId() % 100 == 0) {
                    double progress = (double) fp.packetId() / fp.totalPackets() * 100;
                    Logger.log("[RECEIVER] Progress: " + String.format("%.1f%%", progress) +
                            " (" + fp.packetId() + "/" + fp.totalPackets() + ")");
                }
            }

        } catch (IOException e) {
            Logger.log("[RECEIVER] ✗ Failed to save file: " + e.getMessage());
        }
    }
}