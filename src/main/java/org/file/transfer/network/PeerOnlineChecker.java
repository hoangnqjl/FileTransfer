package org.file.transfer.network;

import org.file.transfer.model.PeerInfo;
import org.file.transfer.utils.Logger;

import java.io.IOException;
import java.net.*;

/**
 * Utility class to check if a peer is online before attempting file transfer.
 * 
 * This performs a two-step verification:
 * 1. Lookup peer in rendezvous server (checks if registered)
 * 2. Send UDP ping to verify actual reachability through NAT
 */
public class PeerOnlineChecker {

    private static final int PING_TIMEOUT_MS = 2000; // 2 seconds
    private static final int MAX_PING_ATTEMPTS = 2;
    private static final String PING_MESSAGE = "PING_FROM_P2P_APP";
    private static final String PONG_EXPECTED = "PONG_FROM_P2P_APP_OK";

    private final UDPRendezvousClient rendezvousClient;
    private final DatagramSocket socket;

    /**
     * Constructor
     * 
     * @param rendezvousClient Client for peer lookup
     * @param socket           UDP socket to send ping from (should be the main
     *                         receiver socket)
     */
    public PeerOnlineChecker(UDPRendezvousClient rendezvousClient, DatagramSocket socket) {
        this.rendezvousClient = rendezvousClient;
        this.socket = socket;
    }

    /**
     * Check if a peer is online and reachable.
     * 
     * Process:
     * 1. Query rendezvous server for peer information
     * 2. If found, ping both public and local addresses
     * 3. Return true if we get a pong response from either address
     * 
     * @param passkey The peer's passkey
     * @return true if peer is online and reachable, false otherwise
     */
    public boolean isPeerOnline(String passkey) {
        Logger.log("═══════════════════════════════════════════════");
        Logger.log("[PEER CHECK] Checking if peer is online");
        Logger.log("[PEER CHECK] Target Passkey: " + passkey);
        Logger.log("═══════════════════════════════════════════════");

        // Step 1: Lookup peer in rendezvous server
        Logger.log("[PEER CHECK] Step 1: Querying rendezvous server...");
        PeerInfo peerInfo = rendezvousClient.lookupPeer(passkey);

        if (peerInfo == null) {
            Logger.log("[PEER CHECK] ✗ Peer NOT found in rendezvous server");
            Logger.log("[PEER CHECK] Peer is OFFLINE or not registered");
            Logger.log("═══════════════════════════════════════════════");
            return false;
        }

        Logger.log("[PEER CHECK] ✓ Peer found in rendezvous server");
        Logger.log("[PEER CHECK]   Local Address:  " + peerInfo.getLocalIP() + ":" + peerInfo.getLocalPort());
        Logger.log("[PEER CHECK]   Public Address: " + peerInfo.getPublicIP() + ":" + peerInfo.getPublicPort());
        Logger.log("[PEER CHECK]   NAT Type: " + peerInfo.getNatType());

        // Step 2: Ping peer to verify reachability
        Logger.log("[PEER CHECK] Step 2: Pinging peer to verify reachability...");

        boolean reachable = pingPeer(peerInfo);

        if (reachable) {
            Logger.log("[PEER CHECK] ═══════════════════════════════════════════════");
            Logger.log("[PEER CHECK] ✓✓✓ PEER IS ONLINE AND REACHABLE ✓✓✓");
            Logger.log("[PEER CHECK] ═══════════════════════════════════════════════");
        } else {
            Logger.log("[PEER CHECK] ═══════════════════════════════════════════════");
            Logger.log("[PEER CHECK] ✗✗✗ PEER IS REGISTERED BUT NOT REACHABLE ✗✗✗");
            Logger.log("[PEER CHECK] Possible reasons:");
            Logger.log("[PEER CHECK]   - Peer's firewall is blocking UDP");
            Logger.log("[PEER CHECK]   - NAT traversal failed");
            Logger.log("[PEER CHECK]   - Peer application is not running");
            Logger.log("[PEER CHECK] ═══════════════════════════════════════════════");
        }

        return reachable;
    }

    /**
     * Ping peer at both public and local addresses.
     * Tries multiple attempts with timeout.
     * 
     * @param peerInfo Peer connection information
     * @return true if peer responds to ping, false otherwise
     */
    private boolean pingPeer(PeerInfo peerInfo) {
        // Try pinging both addresses (public first, then local for same-LAN scenarios)
        InetAddress publicAddress;
        InetAddress localAddress;

        try {
            publicAddress = InetAddress.getByName(peerInfo.getPublicIP());
            localAddress = InetAddress.getByName(peerInfo.getLocalIP());
        } catch (UnknownHostException e) {
            Logger.log("[PEER CHECK] ✗ Invalid peer addresses: " + e.getMessage());
            return false;
        }

        int publicPort = peerInfo.getPublicPort();
        int localPort = peerInfo.getLocalPort();

        // Try public address first (for Internet connections)
        Logger.log("[PEER CHECK] Attempting ping to PUBLIC address: " + peerInfo.getPublicIP() + ":" + publicPort);
        if (sendPingAndWaitForPong(publicAddress, publicPort)) {
            Logger.log("[PEER CHECK] ✓ Peer responded from PUBLIC address");
            return true;
        }

        // Try local address (for same-LAN scenarios)
        Logger.log("[PEER CHECK] Attempting ping to LOCAL address: " + peerInfo.getLocalIP() + ":" + localPort);
        if (sendPingAndWaitForPong(localAddress, localPort)) {
            Logger.log("[PEER CHECK] ✓ Peer responded from LOCAL address");
            return true;
        }

        Logger.log("[PEER CHECK] ✗ No response from either address");
        return false;
    }

    /**
     * Send UDP ping packet and wait for pong response.
     * 
     * @param address Target IP address
     * @param port    Target UDP port
     * @return true if pong received, false otherwise
     */
    private boolean sendPingAndWaitForPong(InetAddress address, int port) {
        for (int attempt = 1; attempt <= MAX_PING_ATTEMPTS; attempt++) {
            try {
                Logger.log("[PEER CHECK]   Ping attempt " + attempt + "/" + MAX_PING_ATTEMPTS);

                // Send PING
                byte[] pingData = PING_MESSAGE.getBytes();
                DatagramPacket pingPacket = new DatagramPacket(
                        pingData,
                        pingData.length,
                        address,
                        port);

                socket.send(pingPacket);
                Logger.log("[PEER CHECK]   → Sent PING to " + address.getHostAddress() + ":" + port);

                // Wait for PONG with timeout
                socket.setSoTimeout(PING_TIMEOUT_MS);
                byte[] buffer = new byte[256];
                DatagramPacket receivePacket = new DatagramPacket(buffer, buffer.length);

                long startTime = System.currentTimeMillis();
                socket.receive(receivePacket);
                long responseTime = System.currentTimeMillis() - startTime;

                String response = new String(receivePacket.getData(), 0, receivePacket.getLength());

                if (response.equals(PONG_EXPECTED)) {
                    Logger.log("[PEER CHECK]   ← Received PONG (" + responseTime + "ms)");
                    Logger.log("[PEER CHECK]   ✓ Peer is reachable!");
                    return true;
                } else {
                    Logger.log("[PEER CHECK]   ← Received unexpected response: " + response);
                }

            } catch (SocketTimeoutException e) {
                Logger.log("[PEER CHECK]   ✗ Timeout waiting for PONG (" + PING_TIMEOUT_MS + "ms)");
            } catch (IOException e) {
                Logger.log("[PEER CHECK]   ✗ Ping failed: " + e.getMessage());
            }
        }

        return false;
    }

    /**
     * Quick check - only verifies if peer is registered in rendezvous server.
     * Does NOT ping the peer.
     * Use this for faster checks when you don't need to verify actual reachability.
     * 
     * @param passkey The peer's passkey
     * @return true if peer is registered, false otherwise
     */
    public boolean isPeerRegistered(String passkey) {
        Logger.log("[PEER CHECK] Quick check: Is peer registered?");
        PeerInfo peerInfo = rendezvousClient.lookupPeer(passkey);

        if (peerInfo != null) {
            Logger.log("[PEER CHECK] ✓ Peer is registered in rendezvous server");
            return true;
        } else {
            Logger.log("[PEER CHECK] ✗ Peer NOT registered");
            return false;
        }
    }
}
