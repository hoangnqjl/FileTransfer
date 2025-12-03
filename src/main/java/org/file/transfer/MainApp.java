package org.file.transfer;

import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;
import org.file.transfer.network.webrtc.WebRTCManager;
import org.file.transfer.service.TransferService;

public class MainApp extends Application {

    @Override
    public void start(Stage primaryStage) throws Exception {
        // Initialize Service with WebRTCManager
        TransferService.getInstance().initialize(new WebRTCManager());

        FXMLLoader loader = new FXMLLoader(getClass().getResource("/org/file/transfer/view/MainLayout.fxml"));
        Parent root = loader.load();

        primaryStage.setTitle("FileTransfer P2P (WebRTC)");
        primaryStage.setScene(new Scene(root));
        primaryStage.show();

        primaryStage.setOnCloseRequest(e -> {
            TransferService.getInstance().getWebRTCManager().stop();
            System.exit(0);
        });
    }

    public static void main(String[] args) {
        launch(args);
    }
}