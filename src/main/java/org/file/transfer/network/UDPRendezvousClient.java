package org.file.transfer.network;

import org.file.transfer.model.PeerInfo;
import org.file.transfer.utils.Logger;

import java.io.IOException;
import java.net.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

/**
 * Pure UDP-based rendezvous client for peer discovery
 * No HTTP - only UDP packets for peer registration and lookup
 */
public class UDPRendezvousClient {
    private static final int RENDEZVOUS_PORT = 5000;
    private static final int TIMEOUT_MS = 3000;

    // Packet types
    private static final byte TYPE_REGISTER = 0x01;
    private static final byte TYPE_LOOKUP = 0x02;
    private static final byte TYPE_RESPONSE = 0x03;
    private static final byte TYPE_ACK = 0x04;

    private final String rendezvousServerHost;
    private final int localPort;

    public UDPRendezvousClient(String rendezvousServerHost, int localPort) {
        this.rendezvousServerHost = rendezvousServerHost;
        this.localPort = localPort;
    }

    /**
     * Register peer with rendezvous server
     */
    public boolean registerPeer(PeerInfo peerInfo) {
        Logger.log("[RENDEZVOUS] Registering peer with passkey: " + peerInfo.getPasskey());
        Logger.log("[RENDEZVOUS] Local: " + peerInfo.getLocalIP() + ":" + peerInfo.getLocalPort());
        Logger.log("[RENDEZVOUS] Public: " + peerInfo.getPublicIP() + ":" + peerInfo.getPublicPort());

        DatagramSocket socket = null;
        try {
            // Use temporary socket (random port) to avoid "Address already in use"
            // The receiver already has port 15115 bound
            socket = new DatagramSocket();
            socket.setSoTimeout(TIMEOUT_MS);

            InetAddress serverAddress = InetAddress.getByName(rendezvousServerHost);

            // Build REGISTER packet
            byte[] packet = buildRegisterPacket(peerInfo);
            Logger.log("[RENDEZVOUS] Sending REGISTER packet (" + packet.length + " bytes)...");

            DatagramPacket sendPacket = new DatagramPacket(
                    packet, packet.length, serverAddress, RENDEZVOUS_PORT);
            socket.send(sendPacket);

            // Wait for ACK
            byte[] buffer = new byte[256];
            DatagramPacket receivePacket = new DatagramPacket(buffer, buffer.length);
            socket.receive(receivePacket);

            byte responseType = buffer[0];
            if (responseType == TYPE_ACK) {
                Logger.log("[RENDEZVOUS] ✓ Registration successful!");
                return true;
            } else {
                Logger.log("[RENDEZVOUS] ✗ Unexpected response type: " + responseType);
                return false;
            }

        } catch (SocketTimeoutException e) {
            Logger.log("[RENDEZVOUS] ✗ Timeout waiting for ACK from server");
            return false;
        } catch (IOException e) {
            Logger.log("[RENDEZVOUS] ✗ Registration failed: " + e.getMessage());
            return false;
        } finally {
            if (socket != null && !socket.isClosed()) {
                socket.close();
            }
        }
    }

    /**
     * Lookup peer by passkey
     */
    public PeerInfo lookupPeer(String passkey) {
        Logger.log("[RENDEZVOUS] Looking up peer with passkey: " + passkey);

        DatagramSocket socket = null;
        try {
            // Use temporary socket (random port) to avoid "Address already in use"
            socket = new DatagramSocket();
            socket.setSoTimeout(TIMEOUT_MS);

            InetAddress serverAddress = InetAddress.getByName(rendezvousServerHost);

            // Build LOOKUP packet
            byte[] packet = buildLookupPacket(passkey);
            Logger.log("[RENDEZVOUS] Sending LOOKUP packet (" + packet.length + " bytes)...");

            DatagramPacket sendPacket = new DatagramPacket(
                    packet, packet.length, serverAddress, RENDEZVOUS_PORT);
            socket.send(sendPacket);

            // Wait for RESPONSE
            byte[] buffer = new byte[512];
            DatagramPacket receivePacket = new DatagramPacket(buffer, buffer.length);
            socket.receive(receivePacket);

            Logger.log("[RENDEZVOUS] Received response (" + receivePacket.getLength() + " bytes)");

            PeerInfo peerInfo = parseResponse(buffer, receivePacket.getLength());
            if (peerInfo != null) {
                Logger.log("[RENDEZVOUS] ✓ Peer found: " + peerInfo);
            } else {
                Logger.log("[RENDEZVOUS] ✗ Peer not found");
            }
            return peerInfo;

        } catch (SocketTimeoutException e) {
            Logger.log("[RENDEZVOUS] ✗ Timeout waiting for response from server");
            return null;
        } catch (IOException e) {
            Logger.log("[RENDEZVOUS] ✗ Lookup failed: " + e.getMessage());
            return null;
        } finally {
            if (socket != null && !socket.isClosed()) {
                socket.close();
            }
        }
    }

    /**
     * Build REGISTER packet
     * Format:
     * [TYPE=1][PASSKEY_LEN][PASSKEY][LOCAL_IP_LEN][LOCAL_IP][LOCAL_PORT][PUBLIC_IP_LEN][PUBLIC_IP][PUBLIC_PORT][NAT_TYPE_LEN][NAT_TYPE]
     */
    private byte[] buildRegisterPacket(PeerInfo peerInfo) {
        ByteBuffer buffer = ByteBuffer.allocate(512);

        buffer.put(TYPE_REGISTER);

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

        byte[] result = new byte[buffer.position()];
        buffer.flip();
        buffer.get(result);
        return result;
    }

    /**
     * Build LOOKUP packet
     * Format: [TYPE=2][PASSKEY_LEN][PASSKEY]
     */
    private byte[] buildLookupPacket(String passkey) {
        ByteBuffer buffer = ByteBuffer.allocate(128);

        buffer.put(TYPE_LOOKUP);

        byte[] passkeyBytes = passkey.getBytes(StandardCharsets.UTF_8);
        buffer.put((byte) passkeyBytes.length);
        buffer.put(passkeyBytes);

        byte[] result = new byte[buffer.position()];
        buffer.flip();
        buffer.get(result);
        return result;
    }

    /**
     * Parse RESPONSE packet
     * Format:
     * [TYPE=3][FOUND=1/0][PASSKEY_LEN][PASSKEY][LOCAL_IP_LEN][LOCAL_IP][LOCAL_PORT][PUBLIC_IP_LEN][PUBLIC_IP][PUBLIC_PORT][NAT_TYPE_LEN][NAT_TYPE]
     */
    private PeerInfo parseResponse(byte[] data, int length) {
        try {
            ByteBuffer buffer = ByteBuffer.wrap(data, 0, length);

            byte type = buffer.get();
            if (type != TYPE_RESPONSE) {
                Logger.log("[RENDEZVOUS] ✗ Invalid response type: " + type);
                return null;
            }

            byte found = buffer.get();
            if (found == 0) {
                Logger.log("[RENDEZVOUS] Server reported: peer not found");
                return null;
            }

            PeerInfo peerInfo = new PeerInfo();

            // Passkey
            int passkeyLen = buffer.get() & 0xFF;
            byte[] passkeyBytes = new byte[passkeyLen];
            buffer.get(passkeyBytes);
            peerInfo.setPasskey(new String(passkeyBytes, StandardCharsets.UTF_8));

            // Local IP
            int localIPLen = buffer.get() & 0xFF;
            byte[] localIPBytes = new byte[localIPLen];
            buffer.get(localIPBytes);
            peerInfo.setLocalIP(new String(localIPBytes, StandardCharsets.UTF_8));

            // Local Port
            peerInfo.setLocalPort(buffer.getShort() & 0xFFFF);

            // Public IP
            int publicIPLen = buffer.get() & 0xFF;
            byte[] publicIPBytes = new byte[publicIPLen];
            buffer.get(publicIPBytes);
            peerInfo.setPublicIP(new String(publicIPBytes, StandardCharsets.UTF_8));

            // Public Port
            peerInfo.setPublicPort(buffer.getShort() & 0xFFFF);

            // NAT Type
            int natTypeLen = buffer.get() & 0xFF;
            byte[] natTypeBytes = new byte[natTypeLen];
            buffer.get(natTypeBytes);
            peerInfo.setNatType(new String(natTypeBytes, StandardCharsets.UTF_8));

            return peerInfo;

        } catch (Exception e) {
            Logger.log("[RENDEZVOUS] ✗ Failed to parse response: " + e.getMessage());
            return null;
        }
    }
}
