import org.file.transfer.model.PeerInfo;

import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pure UDP-based Rendezvous Server for P2P peer discovery
 * No HTTP - only UDP packets
 * 
 * Usage: java UDPRendezvousServer [port]
 * Default port: 5000
 */
public class UDPRendezvousServer {
    private static final int DEFAULT_PORT = 5000;
    private static final int TTL_MS = 300000; // 5 minutes

    // Packet types
    private static final byte TYPE_REGISTER = 0x01;
    private static final byte TYPE_LOOKUP = 0x02;
    private static final byte TYPE_RESPONSE = 0x03;
    private static final byte TYPE_ACK = 0x04;

    private final Map<String, PeerRegistration> peerRegistry = new ConcurrentHashMap<>();
    private final int port;
    private DatagramSocket socket;
    private volatile boolean running = true;

    public UDPRendezvousServer(int port) {
        this.port = port;
    }

    public void start() throws SocketException {
        socket = new DatagramSocket(port);
        log("═══════════════════════════════════════════════");
        log("  UDP Rendezvous Server Started");
        log("═══════════════════════════════════════════════");
        log("Listening on UDP port: " + port);
        log("Press Ctrl+C to stop");
        log("═══════════════════════════════════════════════");

        // Start cleanup thread
        startCleanupThread();

        // Start packet receiving loop
        receiveLoop();
    }

    private void receiveLoop() {
        byte[] buffer = new byte[1024];

        while (running) {
            try {
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                socket.receive(packet);

                String senderIP = packet.getAddress().getHostAddress();
                int senderPort = packet.getPort();

                log("──────────────────────────────────────────────");
                log("← Packet from: " + senderIP + ":" + senderPort);

                // Parse packet type
                byte type = buffer[0];

                switch (type) {
                    case TYPE_REGISTER:
                        handleRegister(buffer, packet.getLength(), packet.getAddress(), senderPort);
                        break;
                    case TYPE_LOOKUP:
                        handleLookup(buffer, packet.getLength(), packet.getAddress(), senderPort);
                        break;
                    default:
                        log("✗ Unknown packet type: " + type);
                }

            } catch (IOException e) {
                if (running) {
                    log("✗ Error receiving packet: " + e.getMessage());
                }
            }
        }
    }

    private void handleRegister(byte[] data, int length, InetAddress clientAddress, int clientPort) {
        try {
            ByteBuffer buffer = ByteBuffer.wrap(data, 0, length);
            buffer.get(); // Skip type

            // Parse passkey
            int passkeyLen = buffer.get() & 0xFF;
            byte[] passkeyBytes = new byte[passkeyLen];
            buffer.get(passkeyBytes);
            String passkey = new String(passkeyBytes, StandardCharsets.UTF_8);

            // Parse local IP
            int localIPLen = buffer.get() & 0xFF;
            byte[] localIPBytes = new byte[localIPLen];
            buffer.get(localIPBytes);
            String localIP = new String(localIPBytes, StandardCharsets.UTF_8);

            // Parse local port
            int localPort = buffer.getShort() & 0xFFFF;

            // Parse public IP
            int publicIPLen = buffer.get() & 0xFF;
            byte[] publicIPBytes = new byte[publicIPLen];
            buffer.get(publicIPBytes);
            String publicIP = new String(publicIPBytes, StandardCharsets.UTF_8);

            // Parse public port
            int publicPort = buffer.getShort() & 0xFFFF;

            // Parse NAT type
            int natTypeLen = buffer.get() & 0xFF;
            byte[] natTypeBytes = new byte[natTypeLen];
            buffer.get(natTypeBytes);
            String natType = new String(natTypeBytes, StandardCharsets.UTF_8);

            // Store registration
            PeerInfo peerInfo = new PeerInfo(passkey, localIP, localPort, publicIP, publicPort, natType);
            peerRegistry.put(passkey, new PeerRegistration(peerInfo, System.currentTimeMillis()));

            log("✓ REGISTER:");
            log("  Passkey:     " + passkey);
            log("  Local:       " + localIP + ":" + localPort);
            log("  Public:      " + publicIP + ":" + publicPort);
            log("  NAT Type:    " + natType);
            log("  Total peers: " + peerRegistry.size());

            // Send ACK
            byte[] ack = new byte[] { TYPE_ACK };
            DatagramPacket ackPacket = new DatagramPacket(ack, ack.length, clientAddress, clientPort);
            socket.send(ackPacket);
            log("→ Sent ACK");

        } catch (Exception e) {
            log("✗ Error handling REGISTER: " + e.getMessage());
            e.printStackTrace();
        }
    }

    private void handleLookup(byte[] data, int length, InetAddress clientAddress, int clientPort) {
        try {
            ByteBuffer buffer = ByteBuffer.wrap(data, 0, length);
            buffer.get(); // Skip type

            // Parse passkey
            int passkeyLen = buffer.get() & 0xFF;
            byte[] passkeyBytes = new byte[passkeyLen];
            buffer.get(passkeyBytes);
            String passkey = new String(passkeyBytes, StandardCharsets.UTF_8);

            log("✓ LOOKUP: " + passkey);

            // Find peer
            PeerRegistration registration = peerRegistry.get(passkey);

            if (registration != null) {
                PeerInfo peerInfo = registration.peerInfo;
                log("  Found peer: " + peerInfo.getLocalIP() + ":" + peerInfo.getLocalPort());

                // Build RESPONSE packet
                byte[] response = buildResponsePacket(peerInfo, true);
                DatagramPacket responsePacket = new DatagramPacket(
                        response, response.length, clientAddress, clientPort);
                socket.send(responsePacket);
                log("→ Sent peer info (" + response.length + " bytes)");

            } else {
                log("  Peer NOT found");

                // Send empty RESPONSE (found=0)
                byte[] response = new byte[] { TYPE_RESPONSE, 0 };
                DatagramPacket responsePacket = new DatagramPacket(
                        response, response.length, clientAddress, clientPort);
                socket.send(responsePacket);
                log("→ Sent NOT FOUND response");
            }

        } catch (Exception e) {
            log("✗ Error handling LOOKUP: " + e.getMessage());
            e.printStackTrace();
        }
    }

    private byte[] buildResponsePacket(PeerInfo peerInfo, boolean found) {
        ByteBuffer buffer = ByteBuffer.allocate(512);

        buffer.put(TYPE_RESPONSE);
        buffer.put((byte) (found ? 1 : 0));

        if (found) {
            // Passkey
            byte[] passkeyBytes = peerInfo.getPasskey().getBytes(StandardCharsets.UTF_8);
            buffer.put((byte) passkeyBytes.length);
            buffer.put(passkeyBytes);

            // Local IP
            byte[] localIPBytes = peerInfo.getLocalIP().getBytes(StandardCharsets.UTF_8);
            buffer.put((byte) localIPBytes.length);
            buffer.put(localIPBytes);

            // Local Port
            buffer.putShort((short) peerInfo.getLocalPort());

            // Public IP
            byte[] publicIPBytes = peerInfo.getPublicIP().getBytes(StandardCharsets.UTF_8);
            buffer.put((byte) publicIPBytes.length);
            buffer.put(publicIPBytes);

            // Public Port
            buffer.putShort((short) peerInfo.getPublicPort());

            // NAT Type
            byte[] natTypeBytes = peerInfo.getNatType().getBytes(StandardCharsets.UTF_8);
            buffer.put((byte) natTypeBytes.length);
            buffer.put(natTypeBytes);
        }

        byte[] result = new byte[buffer.position()];
        buffer.flip();
        buffer.get(result);
        return result;
    }

    private void startCleanupThread() {
        new Thread(() -> {
            while (running) {
                try {
                    Thread.sleep(60000); // Check every minute

                    long now = System.currentTimeMillis();
                    int removed = 0;

                    for (Map.Entry<String, PeerRegistration> entry : peerRegistry.entrySet()) {
                        if (now - entry.getValue().timestamp > TTL_MS) {
                            peerRegistry.remove(entry.getKey());
                            removed++;
                        }
                    }

                    if (removed > 0) {
                        log("Cleanup: Removed " + removed + " expired registrations");
                    }

                } catch (InterruptedException e) {
                    break;
                }
            }
        }).start();
    }

    public void stop() {
        running = false;
        if (socket != null && !socket.isClosed()) {
            socket.close();
        }
        log("Server stopped");
    }

    private void log(String message) {
        System.out.println("[SERVER] " + message);
    }

    // Helper class to store peer registration with timestamp
    private static class PeerRegistration {
        final PeerInfo peerInfo;
        final long timestamp;

        PeerRegistration(PeerInfo peerInfo, long timestamp) {
            this.peerInfo = peerInfo;
            this.timestamp = timestamp;
        }
    }

    public static void main(String[] args) {
        int port = DEFAULT_PORT;

        if (args.length > 0) {
            try {
                port = Integer.parseInt(args[0]);
            } catch (NumberFormatException e) {
                System.err.println("Invalid port number. Using default: " + DEFAULT_PORT);
            }
        }

        UDPRendezvousServer server = new UDPRendezvousServer(port);

        // Add shutdown hook
        Runtime.getRuntime().addShutdownHook(new Thread(server::stop));

        try {
            server.start();
        } catch (SocketException e) {
            System.err.println("Failed to start server: " + e.getMessage());
            System.exit(1);
        }
    }
}
