package org.file.transfer.controller;

import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.input.Dragboard;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import org.file.transfer.service.TransferService;

import java.io.File;
import java.util.concurrent.CompletableFuture;

public class SendFilesController {

    @FXML
    private VBox dropZone;
    @FXML
    private Label lblSelectedFile;
    @FXML
    private TextField tfIp;
    @FXML
    private PasswordField tfPasskey;
    @FXML
    private Label lblStatus;
    @FXML
    private ProgressBar progressBar;
    @FXML
    private Label lblSpeed;
    @FXML
    private Label lblTime;

    private File selectedFile;
    private String currentStatus = "pending";

    @FXML
    public void initialize() {
        setupDragAndDrop();
        updateStatusStyle();
    }

    private void setupDragAndDrop() {
        dropZone.setOnDragOver(event -> {
            if (event.getGestureSource() != dropZone && event.getDragboard().hasFiles()) {
                event.acceptTransferModes(TransferMode.COPY);
            }
            event.consume();
        });

        dropZone.setOnDragDropped(event -> {
            Dragboard db = event.getDragboard();
            boolean success = false;
            if (db.hasFiles() && !db.getFiles().isEmpty()) {
                selectedFile = db.getFiles().get(0);
                updateFileSelection();
                success = true;
            }
            event.setDropCompleted(success);
            event.consume();
        });
    }

    @FXML
    private void chooseFile() {
        FileChooser fileChooser = new FileChooser();
        selectedFile = fileChooser.showOpenDialog(null);
        if (selectedFile != null) {
            updateFileSelection();
        }
    }

    private void updateFileSelection() {
        lblSelectedFile.setText(selectedFile.getName());
        setStatus("pending", "Ready to send");
        progressBar.setProgress(0);
        lblSpeed.setText("0 KB/s");
        lblTime.setText("--:--");
    }

    @FXML
    private void testConnection() {
        String ip = tfIp.getText();
        if (ip.isEmpty()) {
            showNotification("Error", "Please enter IP address", "error");
            return;
        }

        setStatus("pending", "Testing connection...");

        CompletableFuture<Boolean> checkFuture = TransferService.getInstance()
                .getWebRTCManager()
                .checkOnline(ip, 3);

        checkFuture.thenAccept(isOnline -> {
            Platform.runLater(() -> {
                if (isOnline) {
                    showNotification("Success", "Peer is online at " + ip, "success");
                    setStatus("success", "Connection successful");
                } else {
                    showNotification("Error", "Cannot reach peer at " + ip, "error");
                    setStatus("error", "Connection failed");
                }
            });
        });
    }

    @FXML
    private void sendFile() {
        if (selectedFile == null) {
            showNotification("Error", "Please select a file", "error");
            return;
        }

        String ip = tfIp.getText();
        String passkey = tfPasskey.getText();

        if (ip.isEmpty() || passkey.isEmpty()) {
            showNotification("Error", "Please enter IP and passkey", "error");
            return;
        }

        // Step 1: Check if peer is online
        setStatus("pending", "Checking peer status...");

        CompletableFuture<Boolean> checkFuture = TransferService.getInstance()
                .getWebRTCManager()
                .checkOnline(ip, 3);

        checkFuture.thenAccept(isOnline -> {
            Platform.runLater(() -> {
                if (!isOnline) {
                    showNotification("Warning", "Peer is offline. Cannot send file.", "warning");
                    setStatus("error", "Peer offline");
                    return;
                }

                // Peer is online, proceed with transfer
                startFileTransfer(ip, passkey);
            });
        });
    }

    private void startFileTransfer(String ip, String passkey) {
        setStatus("sending", "Sending file...");

        new Thread(() -> {
            try {
                TransferService.getInstance().getWebRTCManager().connectTo(ip);

                // Simulate transfer
                long fileSize = selectedFile.length();
                long sent = 0;
                long startTime = System.currentTimeMillis();

                while (sent < fileSize) {
                    Thread.sleep(100);
                    sent += 1024 * 1024; // 1MB chunks
                    if (sent > fileSize)
                        sent = fileSize;

                    long currentSent = sent;
                    long now = System.currentTimeMillis();
                    double percent = (double) currentSent / fileSize;
                    double speedKB = currentSent / ((now - startTime) / 1000.0) / 1024.0;
                    long remainingSeconds = speedKB > 0 ? (long) ((fileSize - currentSent) / 1024.0 / speedKB) : 0;

                    Platform.runLater(() -> {
                        progressBar.setProgress(percent);
                        lblSpeed.setText(String.format("%.2f KB/s", speedKB));
                        lblTime.setText(formatTime(remainingSeconds));
                    });
                }

                Platform.runLater(() -> {
                    setStatus("sent", "Transfer complete");
                    showNotification("Success", "File sent successfully", "success");
                });

            } catch (InterruptedException e) {
                Platform.runLater(() -> {
                    setStatus("error", "Transfer failed");
                    showNotification("Error", "Transfer interrupted", "error");
                });
            }
        }).start();
    }

    private void setStatus(String status, String message) {
        currentStatus = status;
        lblStatus.setText(message);
        updateStatusStyle();
    }

    private void updateStatusStyle() {
        lblStatus.getStyleClass().removeAll("status-pending", "status-sending", "status-sent", "status-success",
                "status-error", "status-warning");
        lblStatus.getStyleClass().add("status-" + currentStatus);
    }

    private void showNotification(String title, String message, String type) {
        // This will be enhanced with proper toast notification UI
        Alert alert = new Alert(
                type.equals("error") ? Alert.AlertType.ERROR
                        : type.equals("warning") ? Alert.AlertType.WARNING : Alert.AlertType.INFORMATION);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.show();
    }

    private String formatTime(long seconds) {
        long m = seconds / 60;
        long s = seconds % 60;
        return String.format("%02d:%02d", m, s);
    }
}
