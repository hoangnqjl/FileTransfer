package org.file.transfer.controller;

import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.ToggleGroup;
import javafx.stage.DirectoryChooser;
import org.file.transfer.utils.SettingsManager;

import java.io.File;

public class SettingsController {

    @FXML
    private Label lblSavePath;
    @FXML
    private ToggleGroup tgMode;
    @FXML
    private RadioButton rbLocal;
    @FXML
    private RadioButton rbPublic;
    @FXML
    private RadioButton rbHybrid;

    @FXML
    public void initialize() {
        lblSavePath.setText(SettingsManager.getInstance().getDownloadDirectory());

        // Load saved mode (mock logic for now)
        // In real app, check SettingsManager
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
        System.out.println("Testing network...");
    }
}
