package org.file.transfer.network;

import org.file.transfer.utils.Logger;

import java.io.IOException;
import java.net.*;
import java.nio.ByteBuffer;
import java.security.SecureRandom;
import java.util.Arrays;

/**
 * STUN Client implementation (RFC 5389) for NAT traversal
 * Discovers public IP address and port mapping through STUN servers
 */
public class STUNClient {
    private static final int STUN_PORT = 19320;
    private static final String[] STUN_SERVERS = {
            "stun.l.google.com",
            "stun1.l.google.com",
            "stun2.l.google.com",
            "stun.cloudflare.com"
    };

    // STUN Message Types
    private static final int BINDING_REQUEST = 0x0001;
    private static final int BINDING_RESPONSE = 0x0101;

    // STUN Attributes
    private static final int XOR_MAPPED_ADDRESS = 0x0020;
    private static final int MAPPED_ADDRESS = 0x0001;

    // STUN Magic Cookie
    private static final int MAGIC_COOKIE = 0x2112A442;

    private final int localPort;
    private String publicIP;
    private int publicPort;
    private String localIP;
    private NATType natType;
    private DatagramSocket sharedSocket; // Socket shared from FileReceiver

    public enum NATType {
        PORT_PRESERVING,
        PORT_REMAPPING,
        UNKNOWN
    }

    public STUNClient(int localPort) {
        this.localPort = localPort;
        this.localIP = getBestLocalIP();
    }

    /**
     * Set the socket to use for STUN queries (shared from FileReceiver)
     */
    public void setSharedSocket(DatagramSocket socket) {
        this.sharedSocket = socket;
    }

    /**
     * Discover public IP and port using STUN
     * NOTE: Uses a separate temporary socket, so discovered port will NOT be for
     * port 15115.
     * This discovers PUBLIC IP accurately, but public port will be for the
     * temporary socket.
     * For accurate port 15115 mapping, STUN would need to send from port 15115.
     */
    public boolean discoverPublicAddress() {
        Logger.log("[STUN] ═══════════════════════════════════════");
        Logger.log("[STUN] Starting STUN Discovery");
        Logger.log("[STUN] ═══════════════════════════════════════");
        Logger.log("[STUN] Local address: " + localIP + ":" + localPort);
        Logger.log("[STUN] NOTE: Using separate temporary socket for STUN");
        Logger.log("[STUN] WARNING: Discovered public port will NOT be for port " + localPort);
        Logger.log("[STUN] Only public IP will be accurate");
        Logger.log("[STUN] ═══════════════════════════════════════");

        for (String stunServer : STUN_SERVERS) {
            try {
                Logger.log("[STUN] Attempting STUN server: " + stunServer + ":19302");
                if (performSTUNBinding(stunServer)) {
                    detectNATBehavior();
                    Logger.log("[STUN] ═══════════════════════════════════════");
                    Logger.log("[STUN] ✓✓✓ STUN Discovery Successful!");
                    Logger.log("[STUN] ═══════════════════════════════════════");
                    Logger.log("[STUN] Public IP: " + publicIP);
                    Logger.log("[STUN] Public Port (temp socket): " + publicPort);
                    Logger.log("[STUN] NAT Behavior: " + natType);
                    Logger.log("[STUN] ═══════════════════════════════════════");
                    Logger.log("[STUN] IMPORTANT: Actual public port for " + localPort + " may differ");
                    Logger.log("[STUN] For hole punching, will try: " + publicIP + ":" + localPort);
                    Logger.log("[STUN] ═══════════════════════════════════════");
                    return true;
                }
            } catch (Exception e) {
                Logger.log("[STUN] ✗ Failed with " + stunServer + ": " + e.getMessage());
                e.printStackTrace();
            }
        }

        Logger.log("[STUN] ═══════════════════════════════════════");
        Logger.log("[STUN] ✗✗✗ All STUN servers failed");
        Logger.log("[STUN] Falling back to local address");
        Logger.log("[STUN] ═══════════════════════════════════════");
        this.publicIP = localIP;
        this.publicPort = localPort;
        this.natType = NATType.UNKNOWN;
        return false;
    }

    /**
     * Perform STUN binding request using SEPARATE temporary socket
     * This discovers public IP accurately but public port will be for the temporary
     * socket, not port 15115
     */
    private boolean performSTUNBinding(String stunServer) throws IOException {
        DatagramSocket socket = null;
        try {
            // ALWAYS use separate temporary socket (user requirement)
            socket = new DatagramSocket(); // Random port
            int tempPort = socket.getLocalPort();

            Logger.log("[STUN] ──────────────────────────────────────");
            Logger.log("[STUN] Created temporary socket on port: " + tempPort);
            Logger.log("[STUN] This port is NOT " + localPort + " (receiver port)");
            Logger.log("[STUN] ──────────────────────────────────────");

            socket.setSoTimeout(3000); // 3 second timeout

            InetAddress stunAddress = InetAddress.getByName(stunServer);

            // Generate random transaction ID (96 bits = 12 bytes)
            byte[] transactionId = new byte[12];
            new SecureRandom().nextBytes(transactionId);

            Logger.log("[STUN] Transaction ID: " + bytesToHex(transactionId));

            // Build STUN Binding Request
            byte[] request = buildSTUNRequest(transactionId);
            Logger.log("[STUN] Sending Binding Request (" + request.length + " bytes)");
            Logger.log("[STUN] From: 0.0.0.0:" + tempPort);
            Logger.log("[STUN] To: " + stunServer + ":19302");

            DatagramPacket sendPacket = new DatagramPacket(
                    request, request.length, stunAddress, 19302); // Always use 19302
            socket.send(sendPacket);
            Logger.log("[STUN] ✓ Request sent");

            // Receive response
            Logger.log("[STUN] Waiting for response (timeout: 3s)...");
            byte[] buffer = new byte[1024];
            DatagramPacket receivePacket = new DatagramPacket(buffer, buffer.length);
            socket.receive(receivePacket);

            Logger.log("[STUN] ✓ Received response (" + receivePacket.getLength() + " bytes)");
            Logger.log("[STUN] From: " + receivePacket.getAddress() + ":" + receivePacket.getPort());

            // Parse response
            return parseSTUNResponse(Arrays.copyOf(buffer, receivePacket.getLength()), transactionId);

        } finally {
            if (socket != null && !socket.isClosed()) {
                Logger.log("[STUN] Closing temporary STUN socket");
                socket.close();
            }
        }
    }

    /**
     * Build STUN Binding Request packet
     */
    private byte[] buildSTUNRequest(byte[] transactionId) {
        ByteBuffer buffer = ByteBuffer.allocate(20);

        // STUN Header
        buffer.putShort((short) BINDING_REQUEST); // Message Type
        buffer.putShort((short) 0); // Message Length (no attributes)
        buffer.putInt(MAGIC_COOKIE); // Magic Cookie
        buffer.put(transactionId); // Transaction ID (12 bytes)

        return buffer.array();
    }

    /**
     * Parse STUN Binding Response
     */
    private boolean parseSTUNResponse(byte[] response, byte[] expectedTransactionId) {
        Logger.log("[STUN] ──────────────────────────────────────");
        Logger.log("[STUN] Parsing STUN Response");

        if (response.length < 20) {
            Logger.log("[STUN] ✗ Response too short: " + response.length + " bytes (need at least 20)");
            return false;
        }

        ByteBuffer buffer = ByteBuffer.wrap(response);

        // Verify header
        int messageType = buffer.getShort() & 0xFFFF;
        int messageLength = buffer.getShort() & 0xFFFF;
        int magicCookie = buffer.getInt();
        byte[] transactionId = new byte[12];
        buffer.get(transactionId);

        Logger.log("[STUN] Message Type: 0x" + Integer.toHexString(messageType));
        Logger.log("[STUN] Message Length: " + messageLength + " bytes");
        Logger.log("[STUN] Magic Cookie: 0x" + Integer.toHexString(magicCookie));
        Logger.log("[STUN] Transaction ID: " + bytesToHex(transactionId));

        // Verify response
        if (messageType != BINDING_RESPONSE) {
            Logger.log("[STUN] ✗ Invalid message type (expected 0x0101)");
            return false;
        }

        if (magicCookie != MAGIC_COOKIE) {
            Logger.log("[STUN] ✗ Invalid magic cookie (expected 0x2112A442)");
            return false;
        }

        if (!Arrays.equals(transactionId, expectedTransactionId)) {
            Logger.log("[STUN] ✗ Transaction ID mismatch!");
            Logger.log("[STUN]   Expected: " + bytesToHex(expectedTransactionId));
            Logger.log("[STUN]   Received: " + bytesToHex(transactionId));
            return false;
        }

        Logger.log("[STUN] ✓ Header validation passed");

        // Parse attributes
        return parseAttributes(buffer, transactionId);
    }

    /**
     * Parse STUN attributes
     */
    private boolean parseAttributes(ByteBuffer buffer, byte[] transactionId) {
        Logger.log("[STUN] ──────────────────────────────────────");
        Logger.log("[STUN] Parsing STUN Attributes");

        int attributeCount = 0;
        while (buffer.remaining() >= 4) {
            int attrType = buffer.getShort() & 0xFFFF;
            int attrLength = buffer.getShort() & 0xFFFF;

            attributeCount++;
            Logger.log("[STUN] Attribute #" + attributeCount + ":");
            Logger.log("[STUN]   Type: 0x" + Integer.toHexString(attrType) + " (" + getAttributeName(attrType) + ")");
            Logger.log("[STUN]   Length: " + attrLength + " bytes");

            if (buffer.remaining() < attrLength) {
                Logger.log("[STUN] ✗ Incomplete attribute data");
                break;
            }

            byte[] attrValue = new byte[attrLength];
            buffer.get(attrValue);

            // Parse XOR-MAPPED-ADDRESS or MAPPED-ADDRESS
            if (attrType == XOR_MAPPED_ADDRESS) {
                Logger.log("[STUN] ✓ Found XOR-MAPPED-ADDRESS attribute!");
                parseXorMappedAddress(attrValue, transactionId);
                return true;
            } else if (attrType == MAPPED_ADDRESS) {
                Logger.log("[STUN] ✓ Found MAPPED-ADDRESS attribute!");
                parseMappedAddress(attrValue);
                return true;
            }

            // Padding (attributes must be 4-byte aligned)
            int padding = (4 - (attrLength % 4)) % 4;
            if (padding > 0 && buffer.remaining() >= padding) {
                buffer.position(buffer.position() + padding);
                Logger.log("[STUN]   Padding: " + padding + " bytes");
            }
        }

        Logger.log("[STUN] ✗ No address attribute found in " + attributeCount + " attributes");
        return false;
    }

    /**
     * Get attribute name for logging
     */
    private String getAttributeName(int attrType) {
        return switch (attrType) {
            case 0x0001 -> "MAPPED-ADDRESS";
            case 0x0020 -> "XOR-MAPPED-ADDRESS";
            case 0x0006 -> "USERNAME";
            case 0x0008 -> "MESSAGE-INTEGRITY";
            case 0x0009 -> "ERROR-CODE";
            case 0x000A -> "UNKNOWN-ATTRIBUTES";
            case 0x8020 -> "XOR-RELAYED-ADDRESS";
            case 0x8022 -> "SOFTWARE";
            case 0x8028 -> "FINGERPRINT";
            default -> "UNKNOWN";
        };
    }

    /**
     * Parse XOR-MAPPED-ADDRESS attribute (RFC 5389)
     */
    private void parseXorMappedAddress(byte[] attrValue, byte[] transactionId) {
        Logger.log("[STUN] ──────────────────────────────────────");
        Logger.log("[STUN] Decoding XOR-MAPPED-ADDRESS");

        ByteBuffer buffer = ByteBuffer.wrap(attrValue);

        buffer.get(); // Skip reserved byte
        int family = buffer.get() & 0xFF;

        Logger.log("[STUN] Address Family: " + family + " (0x01 = IPv4)");

        if (family != 0x01) { // IPv4
            Logger.log("[STUN] ✗ Only IPv4 supported (got family: " + family + ")");
            return;
        }

        int xPort = buffer.getShort() & 0xFFFF;
        byte[] xAddress = new byte[4];
        buffer.get(xAddress);

        Logger.log("[STUN] XOR-ed Port: " + xPort);
        Logger.log("[STUN] XOR-ed Address bytes: " + bytesToHex(xAddress));

        // XOR with magic cookie for port
        this.publicPort = xPort ^ (MAGIC_COOKIE >> 16);
        Logger.log("[STUN] Decoded Port: " + publicPort + " (XORed with " + (MAGIC_COOKIE >> 16) + ")");

        // XOR with magic cookie for IP
        byte[] magicBytes = ByteBuffer.allocate(4).putInt(MAGIC_COOKIE).array();
        byte[] ipBytes = new byte[4];
        for (int i = 0; i < 4; i++) {
            ipBytes[i] = (byte) (xAddress[i] ^ magicBytes[i]);
        }

        try {
            this.publicIP = InetAddress.getByAddress(ipBytes).getHostAddress();
            Logger.log("[STUN] Decoded IP: " + publicIP);
            Logger.log("[STUN] ──────────────────────────────────────");
            Logger.log("[STUN] ✓✓✓ Successfully decoded public address!");
            Logger.log("[STUN] Public IP:PORT = " + publicIP + ":" + publicPort);
            Logger.log("[STUN] ──────────────────────────────────────");
        } catch (UnknownHostException e) {
            Logger.log("[STUN] ✗ Failed to decode IP address: " + e.getMessage());
        }
    }

    /**
     * Parse MAPPED-ADDRESS attribute (older STUN format)
     */
    private void parseMappedAddress(byte[] attrValue) {
        ByteBuffer buffer = ByteBuffer.wrap(attrValue);

        buffer.get(); // Skip reserved byte
        int family = buffer.get() & 0xFF;

        if (family != 0x01) { // IPv4
            Logger.log("[STUN] ✗ Only IPv4 supported");
            return;
        }

        this.publicPort = buffer.getShort() & 0xFFFF;
        byte[] ipBytes = new byte[4];
        buffer.get(ipBytes);

        try {
            this.publicIP = InetAddress.getByAddress(ipBytes).getHostAddress();
            Logger.log("[STUN] Decoded public IP: " + publicIP + ":" + publicPort);
        } catch (UnknownHostException e) {
            Logger.log("[STUN] ✗ Failed to decode IP address");
        }
    }

    /**
     * Detect NAT behavior
     * NOTE: Since STUN uses a separate temporary socket, this comparison is NOT for
     * port 15115
     */
    private void detectNATBehavior() {
        Logger.log("[STUN] ═══════════════════════════════════════");
        Logger.log("[STUN] NAT Behavior Detection");
        Logger.log("[STUN] ═══════════════════════════════════════");
        Logger.log("[STUN] Target local port: " + localPort + " (receiver port)");
        Logger.log("[STUN] Discovered public port: " + publicPort + " ( temp socket port)");
        Logger.log("[STUN] NOTE: This comparison is NOT for port " + localPort);
        Logger.log("[STUN] ═══════════════════════════════════════");

        // This detection is based on the temporary socket, not port 15115
        if (publicPort == localPort) {
            this.natType = NATType.PORT_PRESERVING;
            Logger.log("[STUN] Result: PORT-PRESERVING");
            Logger.log("[STUN] (But remember: STUN used temp socket, not " + localPort + ")");
        } else {
            this.natType = NATType.PORT_REMAPPING;
            Logger.log("[STUN] Result: PORT-REMAPPING");
        }
        Logger.log("[STUN] ═══════════════════════════════════════");
    }

    /**
     * Get best local IP address
     */
    private String getBestLocalIP() {
        try {
            var en = NetworkInterface.getNetworkInterfaces();
            while (en.hasMoreElements()) {
                var nif = en.nextElement();
                if (nif.isLoopback() || !nif.isUp())
                    continue;
                var addresses = nif.getInetAddresses();
                while (addresses.hasMoreElements()) {
                    var addr = addresses.nextElement();
                    if (addr instanceof Inet4Address && !addr.isLoopbackAddress()) {
                        return addr.getHostAddress();
                    }
                }
            }
        } catch (Exception ignored) {
        }

        try {
            return InetAddress.getLocalHost().getHostAddress();
        } catch (Exception e) {
            return "127.0.0.1";
        }
    }

    /**
     * Utility: Convert bytes to hex string
     */
    private String bytesToHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder();
        for (byte b : bytes) {
            sb.append(String.format("%02X", b));
        }
        return sb.toString();
    }

    // Getters
    public String getPublicIP() {
        return publicIP;
    }

    public int getPublicPort() {
        return publicPort;
    }

    public String getLocalIP() {
        return localIP;
    }

    public int getLocalPort() {
        return localPort;
    }

    public NATType getNATType() {
        return natType;
    }

    public String getNATTypeString() {
        return switch (natType) {
            case PORT_PRESERVING -> "Port-Preserving NAT";
            case PORT_REMAPPING -> "Port-Remapping NAT";
            case UNKNOWN -> "Unknown NAT Type";
        };
    }
}
