package org.file.transfer.network;

import org.file.transfer.model.PeerInfo;
import org.file.transfer.utils.Logger;

import java.net.*;
import java.nio.charset.StandardCharsets;

/**
 * UDP Hole Punching Manager for NAT traversal
 * Sends punch packets to both public and local addresses to establish P2P
 * connection
 */
public class HolePunchingManager {
    private static final int MAX_PUNCH_ATTEMPTS = 10;
    private static final int PUNCH_INTERVAL_MS = 500;
    private static final int PUNCH_TIMEOUT_MS = 100;
    private static final String PUNCH_MESSAGE = "UDP_PUNCH";
    private static final String PUNCH_ACK = "PUNCH_ACK";

    private final DatagramSocket socket;

    public HolePunchingManager(DatagramSocket socket) {
        this.socket = socket;
    }

    /**
     * Perform UDP hole punching to establish connection with peer
     * Tries both public and local addresses
     */
    public boolean performHolePunching(PeerInfo peerInfo, String myPasskey) {
        Logger.log("[HOLE PUNCH] ═══════════════════════════════════");
        Logger.log("[HOLE PUNCH] Starting hole punching to peer: " + peerInfo.getPasskey());
        Logger.log("[HOLE PUNCH] Peer Local:  " + peerInfo.getLocalIP() + ":" + peerInfo.getLocalPort());
        Logger.log("[HOLE PUNCH] Peer Public: " + peerInfo.getPublicIP() + ":" + peerInfo.getPublicPort());
        Logger.log("[HOLE PUNCH] My Passkey: " + myPasskey);
        Logger.log("[HOLE PUNCH] ═══════════════════════════════════");

        try {
            InetAddress publicAddress = InetAddress.getByName(peerInfo.getPublicIP());
            InetAddress localAddress = InetAddress.getByName(peerInfo.getLocalIP());

            int publicPort = peerInfo.getPublicPort();
            int localPort = peerInfo.getLocalPort();

            // Start listener thread for punch responses
            PunchResponseListener listener = new PunchResponseListener();
            Thread listenerThread = new Thread(listener);
            listenerThread.start();

            // Send punch packets
            for (int attempt = 1; attempt <= MAX_PUNCH_ATTEMPTS; attempt++) {
                Logger.log("[HOLE PUNCH] ──────────────────────────────────");
                Logger.log("[HOLE PUNCH] Attempt " + attempt + "/" + MAX_PUNCH_ATTEMPTS);

                // Send to public address
                boolean publicSent = sendPunchPacket(publicAddress, publicPort, myPasskey);
                if (publicSent) {
                    Logger.log("[HOLE PUNCH] ✓ Punch sent to PUBLIC: " + peerInfo.getPublicIP() + ":" + publicPort);
                } else {
                    Logger.log("[HOLE PUNCH] ✗ Failed to send to public address");
                }

                // Send to local address (for same LAN scenario)
                if (!peerInfo.getLocalIP().equals(peerInfo.getPublicIP())) {
                    boolean localSent = sendPunchPacket(localAddress, localPort, myPasskey);
                    if (localSent) {
                        Logger.log("[HOLE PUNCH] ✓ Punch sent to LOCAL:  " + peerInfo.getLocalIP() + ":" + localPort);
                    } else {
                        Logger.log("[HOLE PUNCH] ✗ Failed to send to local address");
                    }
                }

                // Check if we received a response
                if (listener.receivedResponse) {
                    Logger.log("[HOLE PUNCH] ═══════════════════════════════════");
                    Logger.log("[HOLE PUNCH] ✓✓✓ HOLE PUNCHING SUCCESSFUL! ✓✓✓");
                    Logger.log("[HOLE PUNCH] Connection established with peer");
                    Logger.log("[HOLE PUNCH] Response from: " + listener.responseAddress);
                    Logger.log("[HOLE PUNCH] ═══════════════════════════════════");
                    listener.stop();
                    return true;
                }

                // Wait before next attempt
                Thread.sleep(PUNCH_INTERVAL_MS);
            }

            listener.stop();
            Logger.log("[HOLE PUNCH] ═══════════════════════════════════");
            Logger.log("[HOLE PUNCH] ✗✗✗ HOLE PUNCHING FAILED ✗✗✗");
            Logger.log("[HOLE PUNCH] No response after " + MAX_PUNCH_ATTEMPTS + " attempts");
            Logger.log("[HOLE PUNCH] Possible causes:");
            Logger.log("[HOLE PUNCH]   - Symmetric NAT (incompatible NAT type)");
            Logger.log("[HOLE PUNCH]   - Firewall blocking UDP");
            Logger.log("[HOLE PUNCH]   - Peer is offline");
            Logger.log("[HOLE PUNCH]   - Network connectivity issues");
            Logger.log("[HOLE PUNCH] ═══════════════════════════════════");
            return false;

        } catch (Exception e) {
            Logger.log("[HOLE PUNCH] ✗ Exception during hole punching: " + e.getMessage());
            e.printStackTrace();
            return false;
        }
    }

    /**
     * Send a single punch packet
     */
    private boolean sendPunchPacket(InetAddress address, int port, String passkey) {
        try {
            // Packet format: "UDP_PUNCH:<passkey>"
            String message = PUNCH_MESSAGE + ":" + passkey;
            byte[] data = message.getBytes(StandardCharsets.UTF_8);

            DatagramPacket packet = new DatagramPacket(data, data.length, address, port);
            socket.send(packet);
            return true;
        } catch (Exception e) {
            Logger.log("[HOLE PUNCH] Send error: " + e.getMessage());
            return false;
        }
    }

    /**
     * Thread to listen for punch responses
     */
    private class PunchResponseListener implements Runnable {
        volatile boolean receivedResponse = false;
        volatile String responseAddress = "";
        volatile boolean running = true;

        @Override
        public void run() {
            byte[] buffer = new byte[256];
            try {
                socket.setSoTimeout(PUNCH_TIMEOUT_MS);

                while (running && !receivedResponse) {
                    try {
                        DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                        socket.receive(packet);

                        String message = new String(packet.getData(), 0, packet.getLength(), StandardCharsets.UTF_8);

                        // Check if it's a punch packet or punch ACK
                        if (message.startsWith(PUNCH_MESSAGE) || message.equals(PUNCH_ACK)) {
                            receivedResponse = true;
                            responseAddress = packet.getAddress().getHostAddress() + ":" + packet.getPort();
                            Logger.log("[HOLE PUNCH] ✓ Received response: " + message + " from " + responseAddress);

                            // Send ACK back
                            byte[] ack = PUNCH_ACK.getBytes(StandardCharsets.UTF_8);
                            DatagramPacket ackPacket = new DatagramPacket(
                                    ack, ack.length, packet.getAddress(), packet.getPort());
                            socket.send(ackPacket);
                        }
                    } catch (SocketTimeoutException e) {
                        // Timeout is expected, continue listening
                    }
                }
            } catch (Exception e) {
                if (running) {
                    Logger.log("[HOLE PUNCH] Listener error: " + e.getMessage());
                }
            }
        }

        void stop() {
            running = false;
        }
    }

    /**
     * Check if incoming packet is a punch packet
     * Should be called by FileReceiver to handle incoming punch packets
     */
    public static boolean isPunchPacket(String message) {
        return message != null && (message.startsWith(PUNCH_MESSAGE) || message.equals(PUNCH_ACK));
    }

    /**
     * Handle incoming punch packet (called by FileReceiver)
     */
    public static void handleIncomingPunch(DatagramSocket socket, DatagramPacket packet, String message) {
        try {
            Logger.log("[HOLE PUNCH] ← Received punch from: " +
                    packet.getAddress().getHostAddress() + ":" + packet.getPort());
            Logger.log("[HOLE PUNCH]   Message: " + message);

            // Send ACK back
            byte[] ack = PUNCH_ACK.getBytes(StandardCharsets.UTF_8);
            DatagramPacket ackPacket = new DatagramPacket(
                    ack, ack.length, packet.getAddress(), packet.getPort());
            socket.send(ackPacket);
            Logger.log("[HOLE PUNCH] → Sent PUNCH_ACK back");

        } catch (Exception e) {
            Logger.log("[HOLE PUNCH] Error handling punch: " + e.getMessage());
        }
    }
}
