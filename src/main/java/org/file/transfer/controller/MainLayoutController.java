package org.file.transfer.controller;

import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.VBox;
import java.io.IOException;

public class MainLayoutController {

    @FXML
    private BorderPane mainLayout;
    @FXML
    private BorderPane contentArea;
    @FXML
    private VBox sidebar;

    private Button activeButton;

    @FXML
    public void initialize() {
        showHome();
    }

    @FXML
    private void showHome() {
        loadView("Home.fxml");
        updateActiveButton(0);
    }

    @FXML
    private void showSend() {
        loadView("SendFiles.fxml");
        updateActiveButton(1);
    }

    @FXML
    private void showReceive() {
        loadView("ReceiverFiles.fxml");
        updateActiveButton(2);
    }

    @FXML
    private void showSettings() {
        loadView("Settings.fxml");
        updateActiveButton(3);
    }

    private void updateActiveButton(int index) {
        // Remove active class from all nav buttons
        if (sidebar != null) {
            sidebar.getChildren().stream()
                    .filter(node -> node instanceof Button)
                    .map(node -> (Button) node)
                    .forEach(btn -> btn.getStyleClass().remove("active"));

            // Add active class to clicked button
            sidebar.getChildren().stream()
                    .filter(node -> node instanceof Button)
                    .skip(index)
                    .findFirst()
                    .ifPresent(node -> {
                        Button btn = (Button) node;
                        if (!btn.getStyleClass().contains("active")) {
                            btn.getStyleClass().add("active");
                        }
                    });
        }
    }

    private void loadView(String fxml) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/org/file/transfer/view/" + fxml));
            Parent view = loader.load();
            contentArea.setCenter(view);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}
