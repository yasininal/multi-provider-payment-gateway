package com.paymentgateway.ui;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;

/**
 * Entry point of the Swing demo application.
 */
public final class Main {

    private Main() {
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception ignored) {
                // fall back to the default cross-platform look and feel
            }
            new PaymentGatewayFrame(new GatewayService()).setVisible(true);
        });
    }
}
