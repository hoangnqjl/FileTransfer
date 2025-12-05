package org.file.transfer.network;

import org.file.transfer.controller.SendFilesController;
import org.file.transfer.model.PeerInfo;
import org.file.transfer.service.TransferService;
import org.file.transfer.utils.Logger;

import java.io.File;
import java.net.SocketException;
import java.util.Random;

public class TransferManager {
    // Fixed port for P2P communication
    public static final int FIXED_PORT = 15115;

    // Rendezvous server configuration (change this to your server address)
    private static final String RENDEZVOUS_SERVER = "localhost"; // For testing, use public IP for production

    private FileSender fileSender;
    private FileReceiver fileReceiver;
    private String myPasskey;

    // New components for Internet P2P
    private STUNClient stunClient;
    private UDPRendezvousClient rendezvousClient;
    private HolePunchingManager holePunchingManager;

    // STUN discovered addresses
    private boolean stunDiscoveryComplete = false;

    public TransferManager() {
        // Generate a random 6-digit passkey
        this.myPasskey = String.format("%06d", new Random().nextInt(1000000));

        Logger.log("═══════════════════════════════════════════════════");
        Logger.log("  FileTransfer P2P - UDP Hole Punching Enabled");
        Logger.log("═══════════════════════════════════════════════════");
        Logger.log("[INIT] My Passkey: " + myPasskey);
        Logger.log("[INIT] Fixed UDP Port: " + FIXED_PORT);

        try {
            // Initialize STUN client
            this.stunClient = new STUNClient(FIXED_PORT);

            // Initialize rendezvous client
            this.rendezvousClient = new UDPRendezvousClient(RENDEZVOUS_SERVER, FIXED_PORT);

            // Initialize file sender (will be bound to fixed port in startListening)
            this.fileSender = new FileSender(this);

        } catch (SocketException e) {
            Logger.log("[INIT] ✗ Error initializing TransferManager: " + e.getMessage());
            e.printStackTrace();
        }
    }

    /**
     * Start listening for incoming files and perform STUN discovery
     */
    public int startListening() {
        try {
            Logger.log("[INIT] Starting receiver on port " + FIXED_PORT + "...");

            // Create file receiver on fixed port
            this.fileReceiver = new FileReceiver(this, FIXED_PORT, myPasskey);

            // Share receiver's socket with STUN client to avoid port conflict
            this.stunClient.setSharedSocket(fileReceiver.getSocket());

            // Get socket from receiver and create hole punching manager
            this.holePunchingManager = new HolePunchingManager(fileReceiver.getSocket());

            Logger.log("[INIT] ✓ Receiver started successfully on port " + fileReceiver.getPort());

            // Perform STUN discovery in background
            new Thread(() -> {
                Logger.log("[INIT] Starting STUN discovery...");
                stunDiscoveryComplete = stunClient.discoverPublicAddress();

                if (stunDiscoveryComplete) {
                    // Register with rendezvous server
                    registerWithRendezvous();
                }
            }).start();

            return fileReceiver.getPort();

        } catch (Exception e) {
            Logger.log("[INIT] ✗ Failed to start listening: " + e.getMessage());
            e.printStackTrace();
            return -1;
        }
    }

    /**
     * Register with rendezvous server
     */
    private void registerWithRendezvous() {
        Logger.log("[INIT] Registering with rendezvous server...");

        PeerInfo myInfo = new PeerInfo(
                myPasskey,
                stunClient.getLocalIP(),
                stunClient.getLocalPort(),
                stunClient.getPublicIP(),
                stunClient.getPublicPort(),
                stunClient.getNATTypeString());

        boolean registered = rendezvousClient.registerPeer(myInfo);
        if (registered) {
            Logger.log("[INIT] ✓ Successfully registered with rendezvous server");
        } else {
            Logger.log("[INIT] ✗ Failed to register with rendezvous server");
            Logger.log("[INIT]   You can still use direct IP connection");
        }
    }

    /**
     * Authenticate and send file with hole punching support
     */
    public void authenticateAndSend(File file, String targetPasskey, SendFilesController callback) {
        new Thread(() -> {
            try {
                Logger.log("═══════════════════════════════════════════════════");
                Logger.log("  Starting File Transfer");
                Logger.log("═══════════════════════════════════════════════════");
                Logger.log("[SEND] File: " + file.getName());
                Logger.log("[SEND] Size: " + file.length() + " bytes");
                Logger.log("[SEND] Target Passkey: " + targetPasskey);

                // Step 1: Lookup peer via rendezvous server
                Logger.log("[SEND] Step 1: Looking up peer via rendezvous server...");
                PeerInfo peerInfo = rendezvousClient.lookupPeer(targetPasskey);

                if (peerInfo == null) {
                    Logger.log("[SEND] ✗ Peer not found in rendezvous server");
                    Logger.log("[SEND] Please ensure the peer is online and registered");
                    if (callback != null)
                        callback.onTransferFailed("Peer not found");
                    return;
                }

                Logger.log("[SEND] ✓ Peer found!");
                Logger.log("[SEND]   Peer Local:  " + peerInfo.getLocalIP() + ":" + peerInfo.getLocalPort());
                Logger.log("[SEND]   Peer Public: " + peerInfo.getPublicIP() + ":" + peerInfo.getPublicPort());
                Logger.log("[SEND]   Peer NAT:    " + peerInfo.getNatType());

                // Step 2: Perform hole punching
                Logger.log("[SEND] Step 2: Performing UDP hole punching...");
                boolean punchSuccess = holePunchingManager.performHolePunching(peerInfo, myPasskey);

                if (!punchSuccess) {
                    Logger.log("[SEND] ✗ Hole punching failed");
                    if (callback != null)
                        callback.onTransferFailed("Hole punching failed");
                    return;
                }

                // Step 3: Authenticate
                Logger.log("[SEND] Step 3: Authenticating...");
                boolean authenticated = fileSender.performHandshake(
                        peerInfo.getPublicIP(), peerInfo.getPublicPort(), targetPasskey);

                if (!authenticated) {
                    Logger.log("[SEND] ✗ Authentication failed");
                    if (callback != null)
                        callback.onTransferFailed("Authentication failed");
                    return;
                }

                Logger.log("[SEND] ✓ Authentication successful!");

                // Step 4: Send file
                Logger.log("[SEND] Step 4: Sending file...");
                fileSender.sendFile(file, peerInfo.getPublicIP(), peerInfo.getPublicPort(), callback);

            } catch (Exception e) {
                Logger.log("[SEND] ✗ Error during file transfer: " + e.getMessage());
                e.printStackTrace();
                if (callback != null)
                    callback.onTransferFailed(e.getMessage());
            }
        }).start();
    }

    public boolean testPeerConnection(String passkey) {
        PeerOnlineChecker checker = new PeerOnlineChecker(rendezvousClient, fileReceiver.getSocket());
        return checker.isPeerOnline(passkey);
    }

    // Getters for STUN information
    public String getMyPasskey() {
        return myPasskey;
    }

    public void regeneratePasskey() {
        this.myPasskey = String.format("%06d", new Random().nextInt(1000000));
        Logger.log("[PASSKEY] New passkey generated: " + myPasskey);
        // Re-register with new passkey
        if (stunDiscoveryComplete) {
            registerWithRendezvous();
        }
    }

    public String getLocalIP() {
        return stunClient != null ? stunClient.getLocalIP() : "Unknown";
    }

    public int getLocalPort() {
        return FIXED_PORT;
    }

    public String getPublicIP() {
        if (stunClient != null && stunDiscoveryComplete) {
            return stunClient.getPublicIP();
        }
        return "Discovering...";
    }

    public int getPublicPort() {
        if (stunClient != null && stunDiscoveryComplete) {
            return stunClient.getPublicPort();
        }
        return 0;
    }

    public String getNATType() {
        if (stunClient != null && stunDiscoveryComplete) {
            return stunClient.getNATTypeString();
        }
        return "Unknown";
    }

    public boolean isSTUNDiscoveryComplete() {
        return stunDiscoveryComplete;
    }

    public TransferService getService() {
        return TransferService.getInstance();
    }

    public HolePunchingManager getHolePunchingManager() {
        return holePunchingManager;
    }
}