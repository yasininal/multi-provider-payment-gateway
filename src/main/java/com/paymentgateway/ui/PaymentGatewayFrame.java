package com.paymentgateway.ui;

import com.paymentgateway.core.PaymentProcessor;
import com.paymentgateway.model.Currency;
import com.paymentgateway.model.PaymentRequest;
import com.paymentgateway.model.PaymentResult;
import com.paymentgateway.model.PaymentStatus;
import com.paymentgateway.model.PipelineStep;
import com.paymentgateway.model.RefundRequest;
import com.paymentgateway.proxy.AccessControlPolicy;
import com.paymentgateway.strategy.CurrencyBasedStrategy;
import com.paymentgateway.strategy.LowestFeeStrategy;
import com.paymentgateway.strategy.ManualSelectionStrategy;
import com.paymentgateway.strategy.ProviderSelectionStrategy;
import com.paymentgateway.strategy.ReliabilityPriorityStrategy;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JTextPane;
import javax.swing.ListSelectionModel;
import javax.swing.SpinnerNumberModel;
import javax.swing.WindowConstants;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.text.BadLocationException;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Main Swing window of the simulated payment gateway.
 *
 * Left: request form and live controls for every pattern (Proxy API key, Strategy, Decorator
 * toggles, Adapter outage switches). Right: live pipeline trace, transaction history and the
 * masked audit log written by LoggingDecorator.
 */
public class PaymentGatewayFrame extends JFrame {

    private static final Color PASS_COLOR = new Color(0, 128, 0);
    private static final Color FAIL_COLOR = new Color(200, 0, 0);
    private static final Color HEADER_COLOR = new Color(25, 60, 140);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final String[] PROVIDER_NAMES = {"Stripe", "PayPal", "Iyzico"};

    private final GatewayService gateway;

    // Request form
    private final JTextField amountField = new JTextField("100.00");
    private final JComboBox<Currency> currencyBox = new JComboBox<>(Currency.values());
    private final JTextField cardField = new JTextField("4111-1111-1111-4242");
    private final JTextField emailField = new JTextField("buyer@example.com");
    private final JSpinner installmentSpinner = new JSpinner(new SpinnerNumberModel(1, 1, 12, 1));

    // Proxy
    private final Map<String, String> apiKeys = new LinkedHashMap<>();
    private final JComboBox<String> apiKeyBox;

    // Strategy
    private final Map<String, ProviderSelectionStrategy> strategies = new LinkedHashMap<>();
    private final JComboBox<String> strategyBox;
    private final JComboBox<String> manualProviderBox = new JComboBox<>(PROVIDER_NAMES);

    // Decorators
    private final JCheckBox loggingCheck = new JCheckBox("Logging", true);
    private final JCheckBox fraudCheck = new JCheckBox("Fraud Check", true);
    private final JCheckBox retryCheck = new JCheckBox("Auto-Retry (max 3)", true);

    // Adapter simulation
    private final Map<String, JCheckBox> outageChecks = new LinkedHashMap<>();
    private final JComboBox<String> transientProviderBox = new JComboBox<>(PROVIDER_NAMES);
    private final JSpinner transientSpinner = new JSpinner(new SpinnerNumberModel(2, 1, 10, 1));

    // Output
    private final JTextPane tracePane = new JTextPane();
    private final TransactionTableModel tableModel = new TransactionTableModel();
    private final java.util.Set<String> refundedTransactionIds = new java.util.HashSet<>();
    private final JTable historyTable = new JTable(tableModel);
    private final JTextArea auditArea = new JTextArea();
    private final JLabel statusLabel = new JLabel(" ");

    public PaymentGatewayFrame(GatewayService gateway) {
        super("Multi-Provider Payment Gateway (Simulated)");
        this.gateway = gateway;

        apiKeys.put("ADMIN-KEY-001 (ADMIN)", AccessControlPolicy.DEFAULT_ADMIN_KEY);
        apiKeys.put("MERCHANT-KEY-001 (MERCHANT)", AccessControlPolicy.DEFAULT_MERCHANT_KEY);
        apiKeys.put("GUEST-KEY-001 (GUEST)", AccessControlPolicy.DEFAULT_GUEST_KEY);
        apiKeys.put("INVALID-KEY (Unauthorized)", "INVALID-KEY");
        apiKeyBox = new JComboBox<>(apiKeys.keySet().toArray(new String[0]));

        strategies.put("Currency-Based", new CurrencyBasedStrategy());
        strategies.put("Lowest Fee", new LowestFeeStrategy());
        strategies.put("Highest Reliability", new ReliabilityPriorityStrategy());
        strategies.put("Manual Selection", new ManualSelectionStrategy());
        strategyBox = new JComboBox<>(strategies.keySet().toArray(new String[0]));

        setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
        setLayout(new BorderLayout(8, 8));

        JScrollPane left = new JScrollPane(buildControlPanel());
        left.setBorder(null);
        left.setPreferredSize(new Dimension(380, 700));
        add(left, BorderLayout.WEST);
        add(buildOutputPanel(), BorderLayout.CENTER);

        statusLabel.setBorder(BorderFactory.createEmptyBorder(2, 8, 4, 8));
        add(statusLabel, BorderLayout.SOUTH);

        currencyBox.setSelectedItem(Currency.USD);
        updateManualBoxState();
        updateStatus("Ready. Pipeline: " + currentPipelineDescription());

        setSize(1280, 780);
        setMinimumSize(new Dimension(1000, 650));
        setLocationRelativeTo(null);
    }

    // ------------------------------------------------------------------ layout

    private JComponent buildControlPanel() {
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        panel.add(section("Payment Request", form(
                "Amount", amountField,
                "Currency", currencyBox,
                "Card No", cardField,
                "E-mail", emailField,
                "Installments", installmentSpinner)));

        JComboBox<String> presetBox = new JComboBox<>(new String[]{
                "Load demo preset...",
                "Normal payment (100 USD)",
                "Turkish Lira payment (TRY, 3 installments)",
                "Fraud: amount over limit (15000)",
                "Fraud: blacklisted card (6666...)",
                "Fraud: blacklisted e-mail",
                "Declined card (ends with 0002)"});
        presetBox.addActionListener(e -> {
            applyPreset(presetBox.getSelectedIndex());
            presetBox.setSelectedIndex(0);
        });
        panel.add(section("Demo Presets", presetBox));

        panel.add(section("Proxy: API Key / Role", apiKeyBox));

        strategyBox.addActionListener(e -> {
            gateway.setStrategy(strategies.get((String) strategyBox.getSelectedItem()));
            updateManualBoxState();
            updateStatus("Strategy switched to " + strategyBox.getSelectedItem());
        });
        panel.add(section("Strategy: Provider Selection", form(
                "Strategy", strategyBox,
                "Manual provider", manualProviderBox)));

        JPanel decorators = new JPanel(new GridLayout(0, 1));
        for (JCheckBox box : List.of(loggingCheck, fraudCheck, retryCheck)) {
            box.addActionListener(e -> updateStatus("Pipeline: " + currentPipelineDescription()));
            decorators.add(box);
        }
        panel.add(section("Decorators (wrapped per request)", decorators));

        JPanel outages = new JPanel(new GridLayout(0, 1));
        for (String name : PROVIDER_NAMES) {
            JCheckBox box = new JCheckBox(name + " Outage");
            box.addActionListener(e -> {
                gateway.setOutage(name, box.isSelected());
                updateStatus(name + (box.isSelected() ? " is now OFFLINE" : " is back ONLINE"));
            });
            outageChecks.put(name, box);
            outages.add(box);
        }
        JPanel transientRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        JButton injectButton = new JButton("Fail next");
        injectButton.addActionListener(e -> {
            String provider = (String) transientProviderBox.getSelectedItem();
            int n = (Integer) transientSpinner.getValue();
            gateway.injectTransientFailures(provider, n);
            updateStatus("Next " + n + " " + provider + " call(s) will fail transiently (try with Auto-Retry on/off)");
        });
        transientRow.add(injectButton);
        transientRow.add(transientSpinner);
        transientRow.add(new JLabel("call(s) of"));
        transientRow.add(transientProviderBox);
        outages.add(transientRow);
        panel.add(section("Adapter: Provider Simulation", outages));

        JButton payButton = new JButton("Process Payment");
        payButton.setFont(payButton.getFont().deriveFont(Font.BOLD));
        payButton.addActionListener(e -> processPayment());
        JButton refundButton = new JButton("Refund Selected");
        refundButton.addActionListener(e -> refundSelected());
        JButton resetButton = new JButton("Reset Rate Limit");
        resetButton.addActionListener(e -> {
            gateway.resetRateLimit();
            updateStatus("Rate limiter quotas reset");
        });
        JButton clearButton = new JButton("Clear Logs");
        clearButton.addActionListener(e -> {
            gateway.clearAuditLog();
            tracePane.setText("");
            refreshAuditLog();
        });

        JPanel buttons = new JPanel(new GridLayout(0, 2, 6, 6));
        buttons.add(payButton);
        buttons.add(refundButton);
        buttons.add(resetButton);
        buttons.add(clearButton);
        panel.add(section("Actions", buttons));

        panel.add(Box.createVerticalGlue());
        return panel;
    }

    private JComponent buildOutputPanel() {
        tracePane.setEditable(false);
        tracePane.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        JScrollPane traceScroll = new JScrollPane(tracePane);
        traceScroll.setBorder(BorderFactory.createTitledBorder("Live Pipeline Trace"));
        traceScroll.setPreferredSize(new Dimension(800, 330));

        historyTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        historyTable.setFillsViewportHeight(true);
        historyTable.setDefaultRenderer(Object.class, new StatusAwareRenderer());
        JScrollPane tableScroll = new JScrollPane(historyTable);
        tableScroll.setBorder(BorderFactory.createTitledBorder("Transaction History (select a SUCCESS row to refund)"));
        tableScroll.setPreferredSize(new Dimension(800, 220));

        auditArea.setEditable(false);
        auditArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        JScrollPane auditScroll = new JScrollPane(auditArea);
        auditScroll.setBorder(BorderFactory.createTitledBorder("Audit Log (LoggingDecorator, masked card numbers)"));
        auditScroll.setPreferredSize(new Dimension(800, 150));

        JSplitPane bottom = new JSplitPane(JSplitPane.VERTICAL_SPLIT, tableScroll, auditScroll);
        bottom.setResizeWeight(0.55);
        JSplitPane main = new JSplitPane(JSplitPane.VERTICAL_SPLIT, traceScroll, bottom);
        main.setResizeWeight(0.5);
        main.setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 8));
        return main;
    }

    private static JComponent section(String title, JComponent content) {
        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createTitledBorder(title),
                BorderFactory.createEmptyBorder(2, 4, 4, 4)));
        wrapper.add(content, BorderLayout.CENTER);
        wrapper.setAlignmentX(Component.LEFT_ALIGNMENT);
        wrapper.setMaximumSize(new Dimension(Integer.MAX_VALUE, wrapper.getPreferredSize().height));
        return wrapper;
    }

    private static JComponent form(Object... labelsAndFields) {
        JPanel panel = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(2, 2, 2, 2);
        c.fill = GridBagConstraints.HORIZONTAL;
        for (int i = 0; i < labelsAndFields.length; i += 2) {
            c.gridy = i / 2;
            c.gridx = 0;
            c.weightx = 0;
            panel.add(new JLabel((String) labelsAndFields[i]), c);
            c.gridx = 1;
            c.weightx = 1;
            panel.add((Component) labelsAndFields[i + 1], c);
        }
        return panel;
    }

    // ------------------------------------------------------------------ actions

    private void processPayment() {
        PaymentRequest request;
        try {
            BigDecimal amount = new BigDecimal(amountField.getText().trim().replace(',', '.'));
            if (amount.stripTrailingZeros().scale() > 2) {
                throw new IllegalArgumentException("amount can have at most 2 decimal places");
            }
            String cardDigits = cardField.getText().replaceAll("[\\s-]", "");
            if (!cardDigits.matches("\\d{12,19}")) {
                throw new IllegalArgumentException("card number must contain 12-19 digits");
            }
            request = PaymentRequest.builder()
                    .apiKey(selectedApiKey())
                    .amount(amount)
                    .currency((Currency) currencyBox.getSelectedItem())
                    .cardNumber(cardField.getText())
                    .customerEmail(emailField.getText())
                    .installmentCount((Integer) installmentSpinner.getValue())
                    .preferredProvider(isManualStrategy() ? (String) manualProviderBox.getSelectedItem() : null)
                    .description("GUI demo payment")
                    .build();
        } catch (IllegalArgumentException ex) {
            JOptionPane.showMessageDialog(this, "Invalid input: " + ex.getMessage(),
                    "Validation error", JOptionPane.WARNING_MESSAGE);
            return;
        }

        PaymentResult result;
        try {
            result = buildPipeline().processPayment(request);
        } catch (RuntimeException ex) {
            showUnexpectedError("Payment", ex);
            return;
        }

        tableModel.add(new TransactionRecord("PAYMENT", result));
        renderTrace("PAYMENT " + request.getRequestId() + "  " + request.getAmount() + " " + request.getCurrency()
                + "  card " + request.getMaskedCardNumber(), result);
        refreshAuditLog();
        updateStatus("Payment " + result.getStatus() + ": " + result.getMessage());
    }

    private void refundSelected() {
        int viewRow = historyTable.getSelectedRow();
        if (viewRow < 0) {
            JOptionPane.showMessageDialog(this, "Select a successful payment in the history table first.",
                    "No selection", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        TransactionRecord record = tableModel.get(historyTable.convertRowIndexToModel(viewRow));
        PaymentResult original = record.result();
        if (!"PAYMENT".equals(record.type()) || original.getStatus() != PaymentStatus.SUCCESS) {
            JOptionPane.showMessageDialog(this, "Only SUCCESS payments can be refunded.",
                    "Not refundable", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        if (refundedTransactionIds.contains(original.getTransactionId())) {
            JOptionPane.showMessageDialog(this, "Payment " + original.getTransactionId() + " has already been refunded.",
                    "Already refunded", JOptionPane.INFORMATION_MESSAGE);
            return;
        }

        RefundRequest refund = new RefundRequest(selectedApiKey(), original.getTransactionId(),
                original.getProviderName(), original.getAmount(), original.getCurrency(), "Customer request (GUI)");

        PaymentResult result;
        try {
            result = buildPipeline().processRefund(refund);
        } catch (RuntimeException ex) {
            showUnexpectedError("Refund", ex);
            return;
        }
        if (result.getStatus() == PaymentStatus.REFUNDED) {
            refundedTransactionIds.add(original.getTransactionId());
        }
        tableModel.add(new TransactionRecord("REFUND", result));
        renderTrace("REFUND of " + original.getTransactionId() + " via " + original.getProviderName()
                + "  " + original.getAmount() + " " + original.getCurrency(), result);
        refreshAuditLog();
        updateStatus("Refund " + result.getStatus() + ": " + result.getMessage());
    }

    /** Keeps the GUI responsive and visible when a layer throws instead of returning a PaymentResult. */
    private void showUnexpectedError(String operation, RuntimeException ex) {
        refreshAuditLog();
        updateStatus(operation + " failed unexpectedly: " + ex.getMessage());
        JOptionPane.showMessageDialog(this, operation + " failed unexpectedly:\n"
                        + ex.getClass().getSimpleName() + ": " + ex.getMessage(),
                "Unexpected error", JOptionPane.ERROR_MESSAGE);
    }

    private PaymentProcessor buildPipeline() {
        return gateway.buildPipeline(loggingCheck.isSelected(), fraudCheck.isSelected(), retryCheck.isSelected());
    }

    private void applyPreset(int index) {
        switch (index) {
            case 1 -> fillForm("100.00", Currency.USD, "4111-1111-1111-4242", "buyer@example.com", 1);
            case 2 -> fillForm("2500.00", Currency.TRY, "5528-7900-0000-0008", "alici@example.com", 3);
            case 3 -> fillForm("15000.00", Currency.USD, "4111-1111-1111-4242", "buyer@example.com", 1);
            case 4 -> fillForm("100.00", Currency.USD, "6666-1111-2222-3333", "buyer@example.com", 1);
            case 5 -> fillForm("100.00", Currency.USD, "4111-1111-1111-4242", "fraud@bad.com", 1);
            case 6 -> fillForm("100.00", Currency.USD, "4000-0000-0000-0002", "buyer@example.com", 1);
            default -> { /* placeholder item */ }
        }
    }

    private void fillForm(String amount, Currency currency, String card, String email, int installments) {
        amountField.setText(amount);
        currencyBox.setSelectedItem(currency);
        cardField.setText(card);
        emailField.setText(email);
        installmentSpinner.setValue(installments);
    }

    // ------------------------------------------------------------------ rendering

    private void renderTrace(String header, PaymentResult result) {
        StyledDocument doc = tracePane.getStyledDocument();
        try {
            if (doc.getLength() > 0) {
                doc.insertString(doc.getLength(), "\n", null);
            }
            doc.insertString(doc.getLength(), "[" + LocalTime.now().format(TIME) + "] " + header + "\n",
                    style(HEADER_COLOR, true));
            doc.insertString(doc.getLength(), "  Chain: " + currentPipelineDescription() + "\n",
                    style(Color.DARK_GRAY, false));
            int i = 1;
            for (PipelineStep step : result.getTrace()) {
                String line = String.format("  %d. %s %-9s %-26s %s%n", i++,
                        step.passed() ? "[PASS]" : "[FAIL]", step.stage(), step.component(), step.details());
                doc.insertString(doc.getLength(), line, style(step.passed() ? PASS_COLOR : FAIL_COLOR, false));
            }
            String outcome = "  => " + result.getStatus() + " | provider " + result.getProviderName()
                    + " | tx " + result.getTransactionId() + " | fee " + result.getFee() + " | " + result.getMessage() + "\n";
            doc.insertString(doc.getLength(), outcome, style(result.isSuccess() ? PASS_COLOR : FAIL_COLOR, true));
        } catch (BadLocationException ignored) {
            // cannot happen: we always insert at the document end
        }
        tracePane.setCaretPosition(doc.getLength());
    }

    private static SimpleAttributeSet style(Color color, boolean bold) {
        SimpleAttributeSet attrs = new SimpleAttributeSet();
        StyleConstants.setForeground(attrs, color);
        StyleConstants.setBold(attrs, bold);
        return attrs;
    }

    private void refreshAuditLog() {
        auditArea.setText(String.join("\n", gateway.getAuditLog()));
        auditArea.setCaretPosition(auditArea.getDocument().getLength());
    }

    private void updateStatus(String text) {
        statusLabel.setText(text);
    }

    private void updateManualBoxState() {
        manualProviderBox.setEnabled(isManualStrategy());
    }

    private boolean isManualStrategy() {
        return "Manual Selection".equals(strategyBox.getSelectedItem());
    }

    private String selectedApiKey() {
        return apiKeys.get((String) apiKeyBox.getSelectedItem());
    }

    private String currentPipelineDescription() {
        return GatewayService.describePipeline(loggingCheck.isSelected(), fraudCheck.isSelected(), retryCheck.isSelected());
    }

    // ------------------------------------------------------------------ table

    private record TransactionRecord(String type, PaymentResult result) {
    }

    private static final class TransactionTableModel extends AbstractTableModel {
        private static final String[] COLUMNS = {"Time", "Type", "Tx ID", "Provider", "Status", "Amount", "Fee", "Currency", "Message"};
        private final List<TransactionRecord> rows = new ArrayList<>();

        void add(TransactionRecord record) {
            rows.add(record);
            fireTableRowsInserted(rows.size() - 1, rows.size() - 1);
        }

        TransactionRecord get(int row) {
            return rows.get(row);
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return COLUMNS.length;
        }

        @Override
        public String getColumnName(int column) {
            return COLUMNS[column];
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            TransactionRecord r = rows.get(rowIndex);
            PaymentResult p = r.result();
            return switch (columnIndex) {
                case 0 -> LocalTime.ofInstant(p.getTimestamp(), java.time.ZoneId.systemDefault()).format(TIME);
                case 1 -> r.type();
                case 2 -> p.getTransactionId();
                case 3 -> p.getProviderName();
                case 4 -> p.getStatus();
                case 5 -> p.getAmount();
                case 6 -> p.getFee();
                case 7 -> p.getCurrency();
                case 8 -> p.getMessage();
                default -> "";
            };
        }
    }

    /** Colors the Status column green for success/refund and red for any failure. */
    private static final class StatusAwareRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                       boolean hasFocus, int row, int column) {
            Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            if (!isSelected) {
                c.setForeground(Color.BLACK);
                if (value instanceof PaymentStatus status) {
                    boolean ok = status == PaymentStatus.SUCCESS || status == PaymentStatus.REFUNDED;
                    c.setForeground(ok ? PASS_COLOR : FAIL_COLOR);
                }
            }
            return c;
        }
    }
}
