package org.file.transfer.network.webrtc;

public interface SignalingService {
    void start();

    void stop();

    void sendSignal(String targetIp, String type, String payload);

    void setOnSignalReceived(SignalListener listener);

    interface SignalListener {
        void onSignalReceived(String fromIp, String type, String payload);
    }
}
