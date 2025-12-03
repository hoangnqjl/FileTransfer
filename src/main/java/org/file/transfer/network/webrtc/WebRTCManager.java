package org.file.transfer.network.webrtc;

import dev.onvoid.webrtc.*;
import javafx.application.Platform;

import java.io.*;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

public class WebRTCManager {
    private SignalingService signalingService;
    private PeerConnectionFactory factory;
    private Map<String, PeerConnectionWrapper> peers = new HashMap<>();
    private Map<String, CompletableFuture<Boolean>> pendingPings = new HashMap<>();
    private ConnectionListener connectionListener;

    public interface ConnectionListener {
        void onPingReceived(String fromIp);

        void onPongReceived(String fromIp);

        void onFileReceived(String fromIp, String filename);
    }

    public interface FileTransferCallback {
        void onProgress(double percent, double speedKB, long remainingSeconds);

        void onComplete();

        void onError(String message);
    }

    public WebRTCManager() {
        this.signalingService = new UDPSignalingService();
    }

    public void start() {
        signalingService.setOnSignalReceived(this::handleSignal);
        signalingService.start();
        initializeWebRTC();
    }

    public void stop() {
        signalingService.stop();
        peers.values().forEach(PeerConnectionWrapper::close);
        peers.clear();
        if (factory != null) {
            factory.dispose();
        }
    }

    private void initializeWebRTC() {
        try {
            // Create factory directly - no explicit initialize needed for data channels
            factory = new PeerConnectionFactory();
            System.out.println("[WebRTC] Factory Initialized - Data Channel mode");
        } catch (Exception e) {
            System.err.println("[WebRTC] Failed to initialize: " + e.getMessage());
            e.printStackTrace();
        }
    }

    public void setConnectionListener(ConnectionListener listener) {
        this.connectionListener = listener;
    }

    public CompletableFuture<Boolean> checkOnline(String targetIp, int timeoutSeconds) {
        CompletableFuture<Boolean> future = new CompletableFuture<>();
        pendingPings.put(targetIp, future);

        signalingService.sendSignal(targetIp, "PING", "test");

        CompletableFuture.delayedExecutor(timeoutSeconds, TimeUnit.SECONDS).execute(() -> {
            if (!future.isDone()) {
                future.complete(false);
                pendingPings.remove(targetIp);
            }
        });

        return future;
    }

    public void sendFile(File file, String targetIp, FileTransferCallback callback) {
        PeerConnectionWrapper peer = getPeerOrCreate(targetIp);
        peer.sendFile(file, callback);
    }

    private PeerConnectionWrapper getPeerOrCreate(String targetIp) {
        return peers.computeIfAbsent(targetIp, ip -> new PeerConnectionWrapper(ip, signalingService, factory, this));
    }

    private void handleSignal(String fromIp, String type, String payload) {
        System.out.println("[WebRTC] Signal from " + fromIp + ": " + type);

        switch (type) {
            case "PING":
                signalingService.sendSignal(fromIp, "PONG", "alive");
                if (connectionListener != null) {
                    Platform.runLater(() -> connectionListener.onPingReceived(fromIp));
                }
                break;

            case "PONG":
                CompletableFuture<Boolean> future = pendingPings.remove(fromIp);
                if (future != null) {
                    future.complete(true);
                }
                if (connectionListener != null) {
                    Platform.runLater(() -> connectionListener.onPongReceived(fromIp));
                }
                break;

            case "OFFER":
            case "ANSWER":
            case "ICE":
                PeerConnectionWrapper peer = getPeerOrCreate(fromIp);
                if (type.equals("OFFER")) {
                    peer.handleOffer(payload);
                } else if (type.equals("ANSWER")) {
                    peer.handleAnswer(payload);
                } else {
                    peer.handleIceCandidate(payload);
                }
                break;

            case "FILE_RECEIVED":
                if (connectionListener != null) {
                    Platform.runLater(() -> connectionListener.onFileReceived(fromIp, payload));
                }
                break;
        }
    }

    public void sendFileReceivedAck(String targetIp, String filename) {
        signalingService.sendSignal(targetIp, "FILE_RECEIVED", filename);
    }

    public static class PeerConnectionWrapper {
        private String targetIp;
        private SignalingService signaling;
        private RTCPeerConnection peerConnection;
        private RTCDataChannel dataChannel;
        private WebRTCManager manager;

        // File transfer state
        private FileTransferCallback currentCallback;
        private File currentFile;
        private long totalSize;
        private long sentBytes;
        private long startTime;

        // File receive state
        private ByteArrayOutputStream receiveBuffer;
        private String receivingFilename;
        private long expectedSize;

        private static final int CHUNK_SIZE = 16384; // 16KB chunks

        public PeerConnectionWrapper(String targetIp, SignalingService signaling, PeerConnectionFactory factory,
                WebRTCManager manager) {
            this.targetIp = targetIp;
            this.signaling = signaling;
            this.manager = manager;

            try {
                RTCConfiguration config = new RTCConfiguration();
                peerConnection = factory.createPeerConnection(config, new PeerConnectionObserver() {
                    @Override
                    public void onIceCandidate(RTCIceCandidate candidate) {
                        signaling.sendSignal(targetIp, "ICE", candidate.sdp);
                    }

                    @Override
                    public void onDataChannel(RTCDataChannel dc) {
                        System.out.println("[WebRTC] Data channel received: " + dc.getLabel());
                        setupDataChannelForReceiving(dc);
                    }
                });

            } catch (Exception e) {
                System.err.println("[WebRTC] Failed to create peer connection: " + e.getMessage());
            }
        }

        public void sendFile(File file, FileTransferCallback callback) {
            this.currentFile = file;
            this.currentCallback = callback;
            this.totalSize = file.length();
            this.sentBytes = 0;
            this.startTime = System.currentTimeMillis();

            // Create data channel for sending
            RTCDataChannelInit init = new RTCDataChannelInit();
            init.ordered = true;
            dataChannel = peerConnection.createDataChannel("fileTransfer", init);

            dataChannel.registerObserver(new RTCDataChannelObserver() {
                @Override
                public void onBufferedAmountChange(long previousAmount) {
                    // Not used for sending
                }

                @Override
                public void onStateChange() {
                    RTCDataChannelState state = dataChannel.getState();
                    System.out.println("[DataChannel] State: " + state);

                    if (state == RTCDataChannelState.OPEN) {
                        new Thread(() -> transferFile()).start();
                    }
                }

                @Override
                public void onMessage(RTCDataChannelBuffer buffer) {
                    // Not used for sending
                }
            });

            // Create offer
            createOffer();
        }

        private void transferFile() {
            try {
                // Send metadata first
                String metadata = currentFile.getName() + "|" + totalSize;
                ByteBuffer metaBuffer = ByteBuffer.wrap(metadata.getBytes());
                RTCDataChannelBuffer dcBuffer = new RTCDataChannelBuffer(metaBuffer, false);
                dataChannel.send(dcBuffer);

                Thread.sleep(100); // Small delay after metadata

                // Send file data
                try (FileInputStream fis = new FileInputStream(currentFile)) {
                    byte[] buffer = new byte[CHUNK_SIZE];
                    int bytesRead;

                    while ((bytesRead = fis.read(buffer)) != -1) {
                        ByteBuffer dataBuffer = ByteBuffer.allocate(bytesRead);
                        dataBuffer.put(buffer, 0, bytesRead);
                        dataBuffer.flip();

                        RTCDataChannelBuffer dcDataBuffer = new RTCDataChannelBuffer(dataBuffer, true);
                        dataChannel.send(dcDataBuffer);

                        sentBytes += bytesRead;

                        // Update progress
                        if (currentCallback != null) {
                            long now = System.currentTimeMillis();
                            double percent = (double) sentBytes / totalSize;
                            double speedKB = sentBytes / ((now - startTime) / 1000.0) / 1024.0;
                            long remainingSeconds = speedKB > 0 ? (long) ((totalSize - sentBytes) / 1024.0 / speedKB)
                                    : 0;

                            Platform.runLater(() -> currentCallback.onProgress(percent, speedKB, remainingSeconds));
                        }

                        // Small delay to avoid overwhelming
                        Thread.sleep(10);
                    }
                }

                if (currentCallback != null) {
                    Platform.runLater(() -> currentCallback.onComplete());
                }

            } catch (Exception e) {
                if (currentCallback != null) {
                    Platform.runLater(() -> currentCallback.onError(e.getMessage()));
                }
                e.printStackTrace();
            }
        }

        private void setupDataChannelForReceiving(RTCDataChannel dc) {
            boolean[] metadataReceived = { false };
            receiveBuffer = new ByteArrayOutputStream();

            dc.registerObserver(new RTCDataChannelObserver() {
                @Override
                public void onBufferedAmountChange(long l) {

                }

                @Override
                public void onStateChange() {
                    System.out.println("[DataChannel-RX] State: " + dc.getState());
                }

                @Override
                public void onMessage(RTCDataChannelBuffer buffer) {
                    try {
                        ByteBuffer data = buffer.data;

                        if (!metadataReceived[0]) {
                            // First message is metadata
                            byte[] metaBytes = new byte[data.remaining()];
                            data.get(metaBytes);
                            String metadata = new String(metaBytes);
                            String[] parts = metadata.split("\\|");
                            receivingFilename = parts[0];
                            expectedSize = Long.parseLong(parts[1]);
                            metadataReceived[0] = true;
                            System.out.println(
                                    "[WebRTC] Receiving: " + receivingFilename + " (" + expectedSize + " bytes)");
                        } else {
                            // Data chunks
                            byte[] chunk = new byte[data.remaining()];
                            data.get(chunk);
                            receiveBuffer.write(chunk);

                            // Check if complete
                            if (receiveBuffer.size() >= expectedSize) {
                                finalizeReceive();
                            }
                        }
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                }
            });
        }

        private void finalizeReceive() {
            try {
                String saveDir = org.file.transfer.utils.SettingsManager.getInstance().getDownloadDirectory();
                File outputFile = new File(saveDir, receivingFilename);

                try (FileOutputStream fos = new FileOutputStream(outputFile)) {
                    receiveBuffer.writeTo(fos);
                }

                System.out.println("[WebRTC] File received: " + outputFile.getAbsolutePath());

                // Send ACK
                manager.sendFileReceivedAck(targetIp, receivingFilename);

                if (manager.connectionListener != null) {
                    Platform.runLater(() -> manager.connectionListener.onFileReceived(targetIp, receivingFilename));
                }

                // Reset
                receiveBuffer = null;
                receivingFilename = null;

            } catch (Exception e) {
                e.printStackTrace();
            }
        }

        private void createOffer() {
            try {
                peerConnection.createOffer(new RTCOfferOptions(), new CreateSessionDescriptionObserver() {
                    @Override
                    public void onSuccess(RTCSessionDescription sdp) {
                        peerConnection.setLocalDescription(sdp, new SetSessionDescriptionObserver() {
                            @Override
                            public void onSuccess() {
                                signaling.sendSignal(targetIp, "OFFER", sdp.sdp);
                            }

                            @Override
                            public void onFailure(String error) {
                                System.err.println("[WebRTC] Set local description failed: " + error);
                            }
                        });
                    }

                    @Override
                    public void onFailure(String error) {
                        System.err.println("[WebRTC] Create offer failed: " + error);
                    }
                });
            } catch (Exception e) {
                e.printStackTrace();
            }
        }

        public void handleOffer(String sdpString) {
            try {
                RTCSessionDescription remoteSdp = new RTCSessionDescription(RTCSdpType.OFFER, sdpString);
                peerConnection.setRemoteDescription(remoteSdp, new SetSessionDescriptionObserver() {
                    @Override
                    public void onSuccess() {
                        createAnswer();
                    }

                    @Override
                    public void onFailure(String error) {
                        System.err.println("[WebRTC] Set remote description failed: " + error);
                    }
                });
            } catch (Exception e) {
                e.printStackTrace();
            }
        }

        private void createAnswer() {
            try {
                peerConnection.createAnswer(new RTCAnswerOptions(), new CreateSessionDescriptionObserver() {
                    @Override
                    public void onSuccess(RTCSessionDescription sdp) {
                        peerConnection.setLocalDescription(sdp, new SetSessionDescriptionObserver() {
                            @Override
                            public void onSuccess() {
                                signaling.sendSignal(targetIp, "ANSWER", sdp.sdp);
                            }

                            @Override
                            public void onFailure(String error) {
                                System.err.println("[WebRTC] Set local description failed: " + error);
                            }
                        });
                    }

                    @Override
                    public void onFailure(String error) {
                        System.err.println("[WebRTC] Create answer failed: " + error);
                    }
                });
            } catch (Exception e) {
                e.printStackTrace();
            }
        }

        public void handleAnswer(String sdpString) {
            try {
                RTCSessionDescription remoteSdp = new RTCSessionDescription(RTCSdpType.ANSWER, sdpString);
                peerConnection.setRemoteDescription(remoteSdp, new SetSessionDescriptionObserver() {
                    @Override
                    public void onSuccess() {
                        System.out.println("[WebRTC] Connection established");
                    }

                    @Override
                    public void onFailure(String error) {
                        System.err.println("[WebRTC] Set remote description failed: " + error);
                    }
                });
            } catch (Exception e) {
                e.printStackTrace();
            }
        }

        public void handleIceCandidate(String candidateSdp) {
            try {
                RTCIceCandidate candidate = new RTCIceCandidate("", 0, candidateSdp);
                peerConnection.addIceCandidate(candidate);
            } catch (Exception e) {
                e.printStackTrace();
            }
        }

        public void close() {
            if (dataChannel != null) {
                dataChannel.close();
            }
            if (peerConnection != null) {
                peerConnection.close();
            }
        }
    }
}
