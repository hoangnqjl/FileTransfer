package org.file.transfer.controller;

import javafx.animation.FadeTransition;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import org.file.transfer.network.webrtc.WebRTCManager;
import org.file.transfer.service.TransferService;
import static org.file.transfer.network.IP_Port_Managment.getBestLocalIp;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.URI;

public class HomeController implements WebRTCManager.ConnectionListener {

    @FXML
    private Label lblPasskey;
    @FXML
    private Label lblIp;
    @FXML
    private Label lblHostname;
    @FXML
    private Label lblPublicIp;
    @FXML
    private VBox notificationArea;
    @FXML
    private StackPane rootPane;

    @FXML
    public void initialize() {
        refreshIp();
        lblPasskey.setText(TransferService.getInstance().getMyPasskey());

        // Register as connection listener
        TransferService.getInstance().getWebRTCManager().setConnectionListener(this);

        // Initialize notification area if not in FXML
        if (notificationArea == null && rootPane != null) {
            notificationArea = new VBox(10);
            notificationArea.setAlignment(Pos.TOP_RIGHT);
            notificationArea.setStyle("-fx-padding: 20;");
            notificationArea.setMouseTransparent(true);
            StackPane.setAlignment(notificationArea, Pos.TOP_RIGHT);
            rootPane.getChildren().add(notificationArea);
        }
    }

    @FXML
    private void refreshIp() {
        lblIp.setText("Detecting...");
        if (lblPublicIp != null)
            lblPublicIp.setText("Detecting...");

        new Thread(() -> {
            String ip = getBestLocalIp();
            String hostname = "Unknown";
            try {
                hostname = InetAddress.getLocalHost().getHostName();
            } catch (Exception e) {
            }

            String finalHostname = hostname;
            Platform.runLater(() -> {
                lblIp.setText(ip);
                lblHostname.setText(finalHostname);
            });

            // Fetch Public IP
            String publicIp = getPublicIp();
            Platform.runLater(() -> {
                if (lblPublicIp != null)
                    lblPublicIp.setText(publicIp);
            });
        }).start();
    }

    private String getPublicIp() {
        try {
            URI uri = new URI("https://api.ipify.org");
            BufferedReader reader = new BufferedReader(new InputStreamReader(uri.toURL().openStream()));
            return reader.readLine();
        } catch (Exception e) {
            return "Unavailable";
        }
    }

    @FXML
    private void generateNewPasskey() {
        TransferService.getInstance().regeneratePasskey();
        lblPasskey.setText(TransferService.getInstance().getMyPasskey());
        showToast("Success", "New passkey generated", "success");
    }

    // ConnectionListener implementation
    @Override
    public void onPingReceived(String fromIp) {
        showToast("Connection Test", "Ping received from " + fromIp, "info");
    }

    @Override
    public void onPongReceived(String fromIp) {
        // Handled in SendFilesController
    }

    @Override
    public void onFileReceived(String fromIp, String filename) {
        showToast("File Received", "File '" + filename + "' received from " + fromIp, "success");
    }

    private void showToast(String title, String message, String type) {
        if (notificationArea == null)
            return;

        Platform.runLater(() -> {
            HBox toast = createToast(title, message, type);
            notificationArea.getChildren().add(0, toast);

            // Fade in
            FadeTransition fadeIn = new FadeTransition(Duration.millis(300), toast);
            fadeIn.setFromValue(0);
            fadeIn.setToValue(1);
            fadeIn.play();

            // Auto remove after 4 seconds
            new Thread(() -> {
                try {
                    Thread.sleep(4000);
                    Platform.runLater(() -> {
                        FadeTransition fadeOut = new FadeTransition(Duration.millis(300), toast);
                        fadeOut.setFromValue(1);
                        fadeOut.setToValue(0);
                        fadeOut.setOnFinished(e -> notificationArea.getChildren().remove(toast));
                        fadeOut.play();
                    });
                } catch (InterruptedException e) {
                    e.printStackTrace();
                }
            }).start();
        });
    }

    private HBox createToast(String title, String message, String type) {
        HBox toast = new HBox(12);
        toast.setAlignment(Pos.CENTER_LEFT);
        toast.getStyleClass().add("notification-toast");
        toast.getStyleClass().add("notification-" + type);
        toast.setMaxWidth(350);
        toast.setPrefHeight(80);

        // Icon
        String icon = type.equals("success") ? "✅" : type.equals("error") ? "❌" : type.equals("warning") ? "⚠️" : "ℹ️";
        Label iconLabel = new Label(icon);
        iconLabel.setStyle("-fx-font-size: 24px;");

        // Content
        VBox content = new VBox(4);
        Label titleLabel = new Label(title);
        titleLabel.setStyle("-fx-font-weight: 600; -fx-font-size: 14px; -fx-text-fill: #2B3674;");
        Label messageLabel = new Label(message);
        messageLabel.setStyle("-fx-font-size: 12px; -fx-text-fill: #A3AED0;");
        messageLabel.setWrapText(true);
        content.getChildren().addAll(titleLabel, messageLabel);

        toast.getChildren().addAll(iconLabel, content);
        return toast;
    }
}
