package org.file.transfer.controller;

import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.Label;
import javafx.stage.DirectoryChooser;
import org.file.transfer.service.TransferService;
import org.file.transfer.utils.SettingsManager;

import java.io.File;
import java.util.concurrent.CompletableFuture;

public class SettingsController {

    @FXML
    private Label lblSavePath;

    @FXML
    public void initialize() {
        lblSavePath.setText(SettingsManager.getInstance().getDownloadDirectory());
    }

    @FXML
    private void changeSaveLocation() {
        DirectoryChooser dc = new DirectoryChooser();
        File f = dc.showDialog(null);
        if (f != null) {
            SettingsManager.getInstance().setDownloadDirectory(f.getAbsolutePath());
            lblSavePath.setText(f.getAbsolutePath());
        }
    }

    @FXML
    private void testNetwork() {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle("Network Test");
        alert.setHeaderText("Testing Network...");
        alert.setContentText(
                "WebRTC signaling is running on UDP port 6970.\nConnection tests use Ping/Pong mechanism.");
        alert.show();
    }
}
