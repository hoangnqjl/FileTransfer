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
        // Reset UI state if needed
    }

    @FXML
    private void sendFile() {
        if (selectedFile == null) {
            lblStatus.setText("Please select a file first");
            return;
        }

        String passkey = tfPasskey.getText();

        // Basic validation
        if (passkey.isEmpty()) {
            lblStatus.setText("Please enter passkey");
            return;
        }

        lblStatus.setText("Checking if peer is online...");
        btnSend.setDisable(true);

        // The online check is now built into authenticateAndSend()
        // It will automatically check peer status before sending
        TransferService.getInstance().getTransferManager().authenticateAndSend(selectedFile, passkey, this);
    }

    /**
     * Test connection to peer without sending file
     */
    @FXML
    private void testConnection() {
        String passkey = tfPasskey.getText();

        if (passkey.isEmpty()) {
            lblStatus.setText("Please enter passkey");
            return;
        }

        lblStatus.setText("Testing peer connection...");
        btnSend.setDisable(true);

        new Thread(() -> {
            boolean online = TransferService.getInstance()
                    .getTransferManager()
                    .testPeerConnection(passkey);

            Platform.runLater(() -> {
                if (online) {
                    lblStatus.setText("✓ Peer is ONLINE and reachable!");
                } else {
                    lblStatus.setText("✗ Peer is OFFLINE or unreachable");
                }
                btnSend.setDisable(false);
            });
        }).start();
    }

    // Callbacks called by TransferManager/FileSender
    public void updateProgress(double percent, double speedKB, long remainingSeconds) {
        Platform.runLater(() -> {
            lblStatus.setText("Sending...");
            progressBar.setProgress(percent);
            lblSpeed.setText(String.format("%.2f KB/s", speedKB));
            lblTime.setText(formatTime(remainingSeconds));
        });
    }

    public void onTransferComplete() {
        Platform.runLater(() -> {
            lblStatus.setText("✓ Transfer Complete!");
            progressBar.setProgress(1.0);
            btnSend.setDisable(false);
        });
    }

    public void onTransferFrozen() {
        Platform.runLater(() -> {
            lblStatus.setText("Connection frozen...");
            btnSend.setDisable(false);
        });
    }

    public void onTransferFailed(String reason) {
        Platform.runLater(() -> {
            lblStatus.setText("✗ Failed: " + reason);
            progressBar.setProgress(0);
            btnSend.setDisable(false);
        });
    }

    private String formatTime(long seconds) {
        long m = seconds / 60;
        long s = seconds % 60;
        return String.format("%02d:%02d", m, s);
    }
}
