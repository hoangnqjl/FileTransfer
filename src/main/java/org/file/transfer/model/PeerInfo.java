package org.file.transfer.model;

import java.io.Serializable;

/**
 * Peer connection information for P2P hole punching
 */
public class PeerInfo implements Serializable {
    private String passkey;
    private String localIP;
    private int localPort;
    private String publicIP;
    private int publicPort;
    private String natType;
    private long timestamp;

    public PeerInfo() {
        this.timestamp = System.currentTimeMillis();
    }

    public PeerInfo(String passkey, String localIP, int localPort, String publicIP, int publicPort, String natType) {
        this.passkey = passkey;
        this.localIP = localIP;
        this.localPort = localPort;
        this.publicIP = publicIP;
        this.publicPort = publicPort;
        this.natType = natType;
        this.timestamp = System.currentTimeMillis();
    }

    // Getters and setters
    public String getPasskey() {
        return passkey;
    }

    public void setPasskey(String passkey) {
        this.passkey = passkey;
    }

    public String getLocalIP() {
        return localIP;
    }

    public void setLocalIP(String localIP) {
        this.localIP = localIP;
    }

    public int getLocalPort() {
        return localPort;
    }

    public void setLocalPort(int localPort) {
        this.localPort = localPort;
    }

    public String getPublicIP() {
        return publicIP;
    }

    public void setPublicIP(String publicIP) {
        this.publicIP = publicIP;
    }

    public int getPublicPort() {
        return publicPort;
    }

    public void setPublicPort(int publicPort) {
        this.publicPort = publicPort;
    }

    public String getNatType() {
        return natType;
    }

    public void setNatType(String natType) {
        this.natType = natType;
    }

    public long getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(long timestamp) {
        this.timestamp = timestamp;
    }

    @Override
    public String toString() {
        return "PeerInfo{" +
                "passkey='" + passkey + '\'' +
                ", localIP='" + localIP + '\'' +
                ", localPort=" + localPort +
                ", publicIP='" + publicIP + '\'' +
                ", publicPort=" + publicPort +
                ", natType='" + natType + '\'' +
                '}';
    }
}
