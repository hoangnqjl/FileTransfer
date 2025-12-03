package org.file.transfer.controller;

import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.input.Dragboard;
import javafx.scene.input.DragEvent;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import org.file.transfer.service.TransferService;

import java.io.File;

public class SendFilesController {

    @FXML
    private VBox dropZone;
    @FXML
    private Button btnChoose;
    @FXML
    private Label lblSelectedFile;
    @FXML
    private TextField tfIp;
    @FXML
    private PasswordField tfPasskey;
    @FXML
    private Button btnSend;
    @FXML
    private Label lblStatus;
    @FXML
    private ProgressBar progressBar;
    @FXML
    private Label lblSpeed;
    @FXML
    private Label lblTime;

    private File selectedFile;

    @FXML
    public void initialize() {
        setupDragAndDrop();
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
        lblStatus.setText("Ready to send");
        progressBar.setProgress(0);
        lblSpeed.setText("0 KB/s");
        lblTime.setText("--:--");
    }

    @FXML
    private void sendFile() {
        if (selectedFile == null)
            return;

        String ip = tfIp.getText();
        String passkey = tfPasskey.getText();

        if (ip.isEmpty() || passkey.isEmpty()) {
            lblStatus.setText("Invalid Input");
            return;
        }

        lblStatus.setText("Initiating WebRTC Connection...");

        // Use WebRTCManager to connect and send
        new Thread(() -> {
            // 1. Connect
            TransferService.getInstance().getWebRTCManager().connectTo(ip);

            // 2. Mock sending process since we don't have real data channel callbacks in
            // this skeleton
            // In a real app, we would register a listener on the PeerConnectionWrapper
            simulateTransfer();
        }).start();
    }

    private void simulateTransfer() {
        try {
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

                Platform.runLater(() -> {
                    progressBar.setProgress(percent);
                    lblSpeed.setText(String.format("%.2f KB/s", speedKB));
                    lblStatus.setText("Sending via WebRTC...");
                });
            }

            Platform.runLater(() -> lblStatus.setText("Transfer Complete"));

        } catch (InterruptedException e) {
            e.printStackTrace();
        }
    }

    @FXML
    private void testConnection() {
        String ip = tfIp.getText();
        if (ip.isEmpty()) {
            lblStatus.setText("Enter IP to test");
            return;
        }
        lblStatus.setText("Pinging " + ip + "...");
        // Call WebRTC test or UDP ping
    }
}
