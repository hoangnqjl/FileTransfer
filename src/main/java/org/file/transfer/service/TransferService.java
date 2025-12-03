package org.file.transfer.service;

import org.file.transfer.network.webrtc.WebRTCManager;

import java.util.Random;

public class TransferService {
    private static final TransferService INSTANCE = new TransferService();

    private WebRTCManager webRTCManager;
    private String myPasskey;

    private TransferService() {
        this.myPasskey = String.format("%06d", new Random().nextInt(1000000));
    }

    public static TransferService getInstance() {
        return INSTANCE;
    }

    public void initialize(WebRTCManager manager) {
        this.webRTCManager = manager;
        this.webRTCManager.start();
    }

    public WebRTCManager getWebRTCManager() {
        return webRTCManager;
    }

    public String getMyPasskey() {
        return myPasskey;
    }

    public void regeneratePasskey() {
        this.myPasskey = String.format("%06d", new Random().nextInt(1000000));
    }
}
