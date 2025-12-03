package org.file.transfer.network.webrtc;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class UDPSignalingService implements SignalingService {
    private static final int SIGNALING_PORT = 6970; // Separate port for signaling
    private DatagramSocket socket;
    private SignalListener listener;
    private boolean running = false;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    @Override
    public void start() {
        if (running)
            return;
        running = true;
        try {
            socket = new DatagramSocket(SIGNALING_PORT);
            new Thread(this::listenLoop).start();
            System.out.println("[Signaling] UDP Signaling started on port " + SIGNALING_PORT);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    @Override
    public void stop() {
        running = false;
        if (socket != null && !socket.isClosed()) {
            socket.close();
        }
        executor.shutdownNow();
    }

    @Override
    public void sendSignal(String targetIp, String type, String payload) {
        executor.submit(() -> {
            try {
                // Format: TYPE|PAYLOAD
                String message = type + "|" + payload;
                byte[] data = message.getBytes(StandardCharsets.UTF_8);
                InetAddress address = InetAddress.getByName(targetIp);
                DatagramPacket packet = new DatagramPacket(data, data.length, address, SIGNALING_PORT);
                socket.send(packet);
                System.out.println("[Signaling] Sent " + type + " to " + targetIp);
            } catch (IOException e) {
                e.printStackTrace();
            }
        });
    }

    @Override
    public void setOnSignalReceived(SignalListener listener) {
        this.listener = listener;
    }

    private void listenLoop() {
        byte[] buffer = new byte[65535]; // Max UDP size
        while (running && !socket.isClosed()) {
            try {
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                socket.receive(packet);

                String content = new String(packet.getData(), 0, packet.getLength(), StandardCharsets.UTF_8);
                String fromIp = packet.getAddress().getHostAddress();

                // Parse TYPE|PAYLOAD
                int splitIndex = content.indexOf('|');
                if (splitIndex > 0) {
                    String type = content.substring(0, splitIndex);
                    String payload = content.substring(splitIndex + 1);

                    if (listener != null) {
                        listener.onSignalReceived(fromIp, type, payload);
                    }
                }
            } catch (IOException e) {
                if (running)
                    e.printStackTrace();
            }
        }
    }
}
