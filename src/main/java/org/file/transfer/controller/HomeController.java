package org.file.transfer.controller;

import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import org.file.transfer.service.TransferService;
import static org.file.transfer.network.IP_Port_Managment.getBestLocalIp;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.URL;

public class HomeController {

    @FXML
    private Label lblPasskey;
    @FXML
    private Label lblIp;
    @FXML
    private Label lblHostname;
    @FXML
    private Label lblPublicIp; // New Label for Public IP

    @FXML
    public void initialize() {
        refreshIp();
        lblPasskey.setText(TransferService.getInstance().getMyPasskey());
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
            URL url = new URL("https://api.ipify.org");
            BufferedReader reader = new BufferedReader(new InputStreamReader(url.openStream()));
            return reader.readLine();
        } catch (Exception e) {
            return "Unavailable";
        }
    }

    @FXML
    private void generateNewPasskey() {
        TransferService.getInstance().regeneratePasskey();
        lblPasskey.setText(TransferService.getInstance().getMyPasskey());
    }
}
