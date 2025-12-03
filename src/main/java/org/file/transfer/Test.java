package org.file.transfer;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

import dev.onvoid.webrtc.PeerConnectionFactory;
import dev.onvoid.webrtc.RTCConfiguration;
import dev.onvoid.webrtc.RTCIceServer;
import dev.onvoid.webrtc.RTCPeerConnection;
import dev.onvoid.webrtc.PeerConnectionObserver;
import dev.onvoid.webrtc.RTCIceCandidate;
import dev.onvoid.webrtc.RTCIceGatheringState;
import dev.onvoid.webrtc.RTCSignalingState;
import dev.onvoid.webrtc.RTCIceConnectionState;
import dev.onvoid.webrtc.RTCRtpReceiver;
import dev.onvoid.webrtc.RTCRtpTransceiver;
import dev.onvoid.webrtc.RTCDataChannel;
import dev.onvoid.webrtc.RTCDataChannelInit;
import dev.onvoid.webrtc.CreateSessionDescriptionObserver;
import dev.onvoid.webrtc.SetSessionDescriptionObserver;
import dev.onvoid.webrtc.RTCSessionDescription;
import dev.onvoid.webrtc.media.MediaStream;
import dev.onvoid.webrtc.RTCOfferOptions;

public class Test {

    private static final Logger LOGGER = Logger.getLogger(Test.class.getName());

    public static void main(String[] args) {
        Logger.getLogger("dev.onvoid.webrtc").setLevel(Level.WARNING);
        System.out.println("Dang lay Public IP...");

        try {
            String ip = getPublicIpViaStun().join();
            System.out.println("---------------------------------");
            System.out.println("KET QUA IP: " + ip);
            System.out.println("---------------------------------");
        } catch (Exception e) {
            System.err.println("Loi: " + e.getMessage());
        }
    }

    public static CompletableFuture<String> getPublicIpViaStun() {
        CompletableFuture<String> future = new CompletableFuture<>();
        final PeerConnectionFactory factory;
        final RTCPeerConnection peerConnection;
        final RTCDataChannel dummyChannel;

        try {
            factory = new PeerConnectionFactory();

            RTCConfiguration config = new RTCConfiguration();
            RTCIceServer stunServer = new RTCIceServer();
            stunServer.urls.add("stun:stun.l.google.com:19302");
            config.iceServers.add(stunServer);

            peerConnection = factory.createPeerConnection(config, new PeerConnectionObserver() {
                @Override
                public void onIceCandidate(RTCIceCandidate candidate) {
                    String sdp = candidate.sdp;
                    if (sdp != null && sdp.contains("typ srflx")) {
                        String[] parts = sdp.split("\\s+");
                        for (int i = 0; i < parts.length; i++) {
                            // Logic lấy IP (chỉnh offset -3 cho đúng chuẩn)
                            if ("srflx".equals(parts[i]) && i >= 3) {
                                String ip = parts[i - 3];
                                if (ip.matches("\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}")) {
                                    if (!future.isDone()) future.complete(ip);
                                }
                            }
                        }
                    }
                }


                public void onIceGatheringStateChange(RTCIceGatheringState state) {
                    if (state == RTCIceGatheringState.COMPLETE && !future.isDone()) {
                        future.completeExceptionally(new RuntimeException("STUN failed (UDP blocked?)"));
                    }
                }

                // --- Implement tối thiểu các method bắt buộc (đã xóa method gây lỗi dòng 73) ---
                @Override public void onSignalingChange(RTCSignalingState state) {}
                @Override public void onIceConnectionChange(RTCIceConnectionState state) {}
                @Override public void onAddStream(MediaStream stream) {}
                @Override public void onRemoveStream(MediaStream stream) {}
                @Override public void onDataChannel(RTCDataChannel dataChannel) {}
                @Override public void onRenegotiationNeeded() {}
            });

            RTCDataChannelInit dcInit = new RTCDataChannelInit();
            dummyChannel = peerConnection.createDataChannel("dummy", dcInit);

            RTCOfferOptions offerOptions = new RTCOfferOptions();

            peerConnection.createOffer(offerOptions, new CreateSessionDescriptionObserver() {
                @Override
                public void onSuccess(RTCSessionDescription sdp) {
                    // === SỬA LỖI DÒNG 106 TẠI ĐÂY ===
                    // Đảo ngược vị trí: (sdp, observer) thay vì (observer, sdp)
                    peerConnection.setLocalDescription(sdp, new SetSessionDescriptionObserver() {
                        @Override public void onSuccess() {
                            // Local Description set OK, chờ ICE Candidate...
                        }
                        @Override public void onFailure(String error) {
                            future.completeExceptionally(new RuntimeException("SetLocalDesc Failed: " + error));
                        }
                    });
                }

                @Override
                public void onFailure(String error) {
                    future.completeExceptionally(new RuntimeException("CreateOffer Failed: " + error));
                }
            });

            future.orTimeout(10, TimeUnit.SECONDS).whenComplete((res, ex) -> {
                if (dummyChannel != null) dummyChannel.close();
                if (peerConnection != null) peerConnection.close();
                if (factory != null) factory.dispose();
            });

        } catch (Exception e) {
            future.completeExceptionally(e);
            throw new RuntimeException(e);
        }

        return future;
    }
}