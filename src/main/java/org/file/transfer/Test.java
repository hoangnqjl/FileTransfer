package org.file.transfer;// StunClient.java
// Pure Java STUN Binding Request -> prints public IP and port (XOR-MAPPED-ADDRESS or MAPPED-ADDRESS)
import java.net.*;
import java.security.SecureRandom;
import java.util.Arrays;

public class Test {

    // STUN message types & attributes
    private static final int BINDING_REQUEST = 0x0001;
    private static final int MAPPED_ADDRESS = 0x0001;
    private static final int XOR_MAPPED_ADDRESS = 0x0020;
    private static final int MAGIC_COOKIE = 0x2112A442; // RFC5389

    public static void main(String[] args) throws Exception {
        String stunHost = "stun.l.google.com";
        int stunPort = 19302;
        int localPort = 15115; // default local port to bind. You can change or use 0 for ephemeral.

        if (args.length >= 1) stunHost = args[0];
        if (args.length >= 2) stunPort = Integer.parseInt(args[1]);
        if (args.length >= 3) localPort = Integer.parseInt(args[2]);

        InetAddress stunAddr = InetAddress.getByName(stunHost);

        // Create socket bound to localPort
        DatagramSocket socket = new DatagramSocket(localPort);
        socket.setSoTimeout(3000); // 3s timeout

        InetAddress localAddr = InetAddress.getLocalHost();
        System.out.println("Local address: " + localAddr.getHostAddress() + ":" + socket.getLocalPort());
        System.out.println("Using STUN server: " + stunHost + ":" + stunPort);

        byte[] txId = new byte[12];
        new SecureRandom().nextBytes(txId);

        byte[] request = buildBindingRequest(txId);

        DatagramPacket p = new DatagramPacket(request, request.length, stunAddr, stunPort);
        socket.send(p);

        // wait for response
        byte[] buf = new byte[576];
        DatagramPacket resp = new DatagramPacket(buf, buf.length);
        try {
            socket.receive(resp);
        } catch (SocketTimeoutException e) {
            System.err.println("No response from STUN server (timeout). Try another STUN server or check network.");
            socket.close();
            return;
        }

        byte[] respBytes = Arrays.copyOfRange(resp.getData(), 0, resp.getLength());

        StunResult result = parseStunResponse(respBytes, txId);
        if (result == null) {
            System.err.println("No MAPPED-ADDRESS or XOR-MAPPED-ADDRESS found in STUN response.");
        } else {
            System.out.println("Public (mapped) address: " + result.address + ":" + result.port);
            System.out.println("Detected transport family: " + result.family);
            // crude check: compare local port vs mapped port
            if (result.port == socket.getLocalPort()) {
                System.out.println("Note: external port equals local port — NAT likely preserving port (or no NAT).");
            } else {
                System.out.println("Note: external port differs from local port — NAT is remapping your port.");
            }
        }

        socket.close();
    }

    private static byte[] buildBindingRequest(byte[] txId) throws Exception {
        // STUN header: Type (2) + Length (2) + MagicCookie (4) + TransactionID (12) = 20 bytes
        byte[] buf = new byte[20];
        // type
        buf[0] = (byte) ((BINDING_REQUEST >> 8) & 0xFF);
        buf[1] = (byte) (BINDING_REQUEST & 0xFF);
        // length = 0 (no attributes)
        buf[2] = 0;
        buf[3] = 0;
        // magic cookie
        buf[4] = (byte) ((MAGIC_COOKIE >> 24) & 0xFF);
        buf[5] = (byte) ((MAGIC_COOKIE >> 16) & 0xFF);
        buf[6] = (byte) ((MAGIC_COOKIE >> 8) & 0xFF);
        buf[7] = (byte) (MAGIC_COOKIE & 0xFF);
        // transaction id (12 bytes)
        System.arraycopy(txId, 0, buf, 8, 12);
        return buf;
    }

    private static StunResult parseStunResponse(byte[] data, byte[] txId) {
        if (data.length < 20) return null;

        int msgType = ((data[0] & 0xFF) << 8) | (data[1] & 0xFF);
        int msgLen = ((data[2] & 0xFF) << 8) | (data[3] & 0xFF);

        int cookie = ((data[4] & 0xFF) << 24) | ((data[5] & 0xFF) << 16) | ((data[6] & 0xFF) << 8) | (data[7] & 0xFF);
        byte[] respTx = new byte[12];
        System.arraycopy(data, 8, respTx, 0, 12);

        // validate transaction id (best-effort)
        if (!Arrays.equals(txId, respTx)) {
            // not necessarily fatal; server might respond with different transaction id for some servers, but usually equals.
            // we'll continue parsing nonetheless.
        }

        int offset = 20;
        int end = 20 + msgLen;
        if (end > data.length) end = data.length;

        StunResult result = null;

        while (offset + 4 <= end) {
            int attrType = ((data[offset] & 0xFF) << 8) | (data[offset + 1] & 0xFF);
            int attrLen = ((data[offset + 2] & 0xFF) << 8) | (data[offset + 3] & 0xFF);
            int attrValueStart = offset + 4;
            if (attrValueStart + attrLen > data.length) break;

            if (attrType == XOR_MAPPED_ADDRESS) {
                result = parseXorMappedAddress(data, attrValueStart, attrLen, cookie, respTx);
                break;
            } else if (attrType == MAPPED_ADDRESS) {
                result = parseMappedAddress(data, attrValueStart, attrLen);
                break;
            }

            // attributes are padded to 4 bytes boundary
            int padded = (attrLen + 3) & ~3;
            offset = attrValueStart + padded;
        }

        return result;
    }

    private static StunResult parseMappedAddress(byte[] data, int off, int len) {
        // MAPPED-ADDRESS attribute format (RFC 3489):
        // 0: ignore (0)
        // 1: family (0x01 IPv4, 0x02 IPv6)
        // 2-3: port
        // 4-7: IPv4 address
        if (len < 4) return null;
        int family = data[off + 1] & 0xFF;
        int port = ((data[off + 2] & 0xFF) << 8) | (data[off + 3] & 0xFF);
        if (family == 0x01 && len >= 8) {
            byte[] addr = new byte[4];
            System.arraycopy(data, off + 4, addr, 0, 4);
            try {
                InetAddress a = InetAddress.getByAddress(addr);
                return new StunResult(a.getHostAddress(), port, "IPv4 (MAPPED-ADDRESS)");
            } catch (UnknownHostException e) {
                return null;
            }
        } else if (family == 0x02 && len >= 20) {
            byte[] addr = new byte[16];
            System.arraycopy(data, off + 4, addr, 0, 16);
            try {
                InetAddress a = InetAddress.getByAddress(addr);
                return new StunResult(a.getHostAddress(), port, "IPv6 (MAPPED-ADDRESS)");
            } catch (UnknownHostException e) {
                return null;
            }
        }
        return null;
    }

    private static StunResult parseXorMappedAddress(byte[] data, int off, int len, int cookie, byte[] txId) {
        // XOR-MAPPED-ADDRESS:
        // 0: ignore
        // 1: family
        // 2-3: xored port (port ^ (magic cookie >> 16))
        // 4-7: xored IPv4 address (addr ^ magic cookie) OR IPv6 with cookie ^ txid.
        if (len < 4) return null;
        int family = data[off + 1] & 0xFF;
        int xport = ((data[off + 2] & 0xFF) << 8) | (data[off + 3] & 0xFF);
        int port = xport ^ ((cookie >> 16) & 0xFFFF);

        try {
            if (family == 0x01 && len >= 8) { // IPv4
                byte[] xaddr = new byte[4];
                System.arraycopy(data, off + 4, xaddr, 0, 4);
                byte[] addr = new byte[4];
                addr[0] = (byte) (xaddr[0] ^ ((cookie >> 24) & 0xFF));
                addr[1] = (byte) (xaddr[1] ^ ((cookie >> 16) & 0xFF));
                addr[2] = (byte) (xaddr[2] ^ ((cookie >> 8) & 0xFF));
                addr[3] = (byte) (xaddr[3] ^ (cookie & 0xFF));
                InetAddress a = InetAddress.getByAddress(addr);
                return new StunResult(a.getHostAddress(), port, "IPv4 (XOR-MAPPED-ADDRESS)");
            } else if (family == 0x02 && len >= 20) { // IPv6
                byte[] xaddr = new byte[16];
                System.arraycopy(data, off + 4, xaddr, 0, 16);
                byte[] addr = new byte[16];
                // XOR with (magic cookie || transaction id)
                byte[] key = new byte[16];
                key[0] = (byte) ((cookie >> 24) & 0xFF);
                key[1] = (byte) ((cookie >> 16) & 0xFF);
                key[2] = (byte) ((cookie >> 8) & 0xFF);
                key[3] = (byte) (cookie & 0xFF);
                System.arraycopy(txId, 0, key, 4, 12);
                for (int i = 0; i < 16; i++) {
                    addr[i] = (byte) (xaddr[i] ^ key[i]);
                }
                InetAddress a = InetAddress.getByAddress(addr);
                return new StunResult(a.getHostAddress(), port, "IPv6 (XOR-MAPPED-ADDRESS)");
            }
        } catch (UnknownHostException e) {
            return null;
        }
        return null;
    }

    private static class StunResult {
        String address;
        int port;
        String family;
        StunResult(String a, int p, String fam) { address = a; port = p; family = fam; }
    }
}
