package org.file.transfer.controller;

import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import org.file.transfer.service.TransferService;

/**
 * Home Controller to display connection information including STUN-discovered
 * addresses
 */
public class HomeController {

    @FXML
    private Label lblPasskey;
    @FXML
    private Label lblLocalAddress;
    @FXML
    private Label lblPublicAddress;
    @FXML
    private Label lblNATType;

    @FXML
    public void initialize() {
        refreshInfo();

        // Refresh info periodically to update STUN discovery status
        new Thread(() -> {
            try {
                Thread.sleep(2000); // Wait for STUN discovery
                Platform.runLater(this::refreshInfo);
            } catch (InterruptedException e) {
                // Ignore
            }
        }).start();
    }

    @FXML
    private void refreshInfo() {
        // Update passkey
        lblPasskey.setText(TransferService.getInstance().getMyPasskey());

        // Update local address
        String localIP = TransferService.getInstance().getTransferManager().getLocalIP();
        int localPort = TransferService.getInstance().getTransferManager().getLocalPort();
        lblLocalAddress.setText(localIP + ":" + localPort);

        // Update public address
        String publicIP = TransferService.getInstance().getTransferManager().getPublicIP();
        int publicPort = TransferService.getInstance().getTransferManager().getPublicPort();
        if (publicPort > 0) {
            lblPublicAddress.setText(publicIP + ":" + publicPort);
        } else {
            lblPublicAddress.setText("Discovering...");
        }

        // Update NAT type
        String natType = TransferService.getInstance().getTransferManager().getNATType();
        lblNATType.setText(natType);
    }

    @FXML
    private void generateNewPasskey() {
        TransferService.getInstance().regeneratePasskey();
        lblPasskey.setText(TransferService.getInstance().getMyPasskey());
    }
}
