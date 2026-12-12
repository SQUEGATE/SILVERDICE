package com.poolapp.ui;

import com.poolapp.db.DatabaseManager;
import com.poolapp.model.Customer;
import com.poolapp.model.HolidayLetterDraft;
import com.poolapp.service.HolidayLetterService;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

public final class HolidayLetterPanel extends JPanel {
    private static final String SETTING_KEY = "holidayLetterDraft";

    private final DatabaseManager dbManager;
    private final String accountCompanyName;
    private final JTextField titleField = new JTextField(48);
    private final JTextField holidayField = new JTextField(30);
    private final JTextField closedFromField = new JTextField(30);
    private final JTextField resumeDateField = new JTextField(30);
    private final JTextField companyNameField = new JTextField(36);
    private final JTextArea bodyArea = new JTextArea(18, 60);
    private final JButton saveButton = new JButton("Save draft");
    private final JButton previewButton = new JButton("Preview");
    private final JButton folderButton = new JButton("Choose Folder");
    private final JButton generateButton = new JButton("Generate");
    private final JLabel folderLabel = new JLabel("No output folder selected");
    private final JLabel statusLabel = new JLabel("Loading holiday letter draft...");
    private Path outputParent;
    private boolean busy = true;

    public HolidayLetterPanel(DatabaseManager dbManager, String accountCompanyName) {
        super(new BorderLayout(10, 10));
        this.dbManager = dbManager;
        this.accountCompanyName = accountCompanyName == null ? "" : accountCompanyName.trim();
        setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        add(createEditor(), BorderLayout.CENTER);
        add(createActions(), BorderLayout.SOUTH);
        beginLoad();
    }

    private JPanel createEditor() {
        JPanel editor = new JPanel(new GridBagLayout());
        editor.setBorder(BorderFactory.createTitledBorder("Holiday Letter Draft"));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(5, 6, 5, 6);
        c.anchor = GridBagConstraints.WEST;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 0;
        addField(editor, c, 0, "Title", titleField, "Up to 200 characters");
        addField(editor, c, 1, "Holiday", holidayField, "Up to 100 characters");
        addField(editor, c, 2, "Closed from", closedFromField, "Up to 100 characters; required only when {closed_from} is used");
        addField(editor, c, 3, "Resume date", resumeDateField, "Up to 100 characters; required only when {resume_date} is used");
        addField(editor, c, 4, "Company name", companyNameField, "Up to 200 characters");

        c.gridx = 0;
        c.gridy = 5;
        c.gridwidth = 2;
        c.weightx = 1;
        c.weighty = 0;
        editor.add(new JLabel("Letter body (up to 16,000 characters)"), c);
        c.gridy = 6;
        c.weighty = 1;
        c.fill = GridBagConstraints.BOTH;
        bodyArea.setLineWrap(true);
        bodyArea.setWrapStyleWord(true);
        bodyArea.setToolTipText("Supported tokens: {holiday}, {closed_from}, {resume_date}, {company_name}, {customer_name}");
        JScrollPane bodyScroll = new JScrollPane(bodyArea);
        bodyScroll.setPreferredSize(new Dimension(620, 340));
        editor.add(bodyScroll, c);
        c.gridy = 7;
        c.weighty = 0;
        c.fill = GridBagConstraints.HORIZONTAL;
        editor.add(new JLabel("Supported tokens: {holiday}, {closed_from}, {resume_date}, {company_name}, {customer_name}"), c);
        return editor;
    }

    private void addField(JPanel editor, GridBagConstraints c, int row, String label, JTextField field, String help) {
        c.gridy = row;
        c.gridx = 0;
        c.gridwidth = 1;
        c.weightx = 0;
        c.fill = GridBagConstraints.NONE;
        editor.add(new JLabel(label), c);
        JPanel fieldAndHelp = new JPanel(new BorderLayout(8, 0));
        fieldAndHelp.add(field, BorderLayout.CENTER);
        JLabel hint = new JLabel(help);
        hint.setForeground(new java.awt.Color(105, 105, 105));
        fieldAndHelp.add(hint, BorderLayout.SOUTH);
        c.gridx = 1;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        editor.add(fieldAndHelp, c);
    }

    private JPanel createActions() {
        JPanel actions = new JPanel(new BorderLayout(8, 6));
        JPanel buttons = new JPanel();
        buttons.add(previewButton);
        buttons.add(saveButton);
        buttons.add(folderButton);
        buttons.add(generateButton);
        JPanel messages = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.anchor = GridBagConstraints.WEST;
        c.insets = new Insets(2, 4, 2, 10);
        messages.add(folderLabel, c);
        c.gridy = 1;
        messages.add(statusLabel, c);
        actions.add(messages, BorderLayout.CENTER);
        actions.add(buttons, BorderLayout.EAST);
        previewButton.addActionListener(event -> preview());
        saveButton.addActionListener(event -> saveDraft());
        folderButton.addActionListener(event -> chooseFolder());
        generateButton.addActionListener(event -> generate());
        setBusy(true);
        return actions;
    }

    private void beginLoad() {
        new SwingWorker<HolidayLetterDraft, Void>() {
            @Override
            protected HolidayLetterDraft doInBackground() {
                Map<String, String> settings = dbManager.getAllPdfSettings();
                String companyName = settings.getOrDefault("companyName", "").trim();
                if (companyName.isBlank()) companyName = accountCompanyName;
                return HolidayLetterDraft.fromJson(settings.get(SETTING_KEY), companyName.isBlank()
                        ? "Pool Service Company" : companyName);
            }

            @Override
            protected void done() {
                try {
                    applyDraft(get());
                    statusLabel.setText("Draft ready. Preview displays text for the first active customer.");
                } catch (Exception e) {
                    statusLabel.setText("Unable to load holiday letter draft.");
                    showError(rootCause(e));
                } finally {
                    setBusy(false);
                }
            }
        }.execute();
    }

    private HolidayLetterDraft currentDraft() {
        return new HolidayLetterDraft(titleField.getText(), holidayField.getText(), closedFromField.getText(),
                resumeDateField.getText(), companyNameField.getText(), bodyArea.getText());
    }

    private void applyDraft(HolidayLetterDraft draft) {
        titleField.setText(draft.getTitle());
        holidayField.setText(draft.getHoliday());
        closedFromField.setText(draft.getClosedFrom());
        resumeDateField.setText(draft.getResumeDate());
        companyNameField.setText(draft.getCompanyName());
        bodyArea.setText(draft.getBody());
        bodyArea.setCaretPosition(0);
    }

    private void saveDraft() {
        HolidayLetterDraft draft = currentDraft();
        try {
            HolidayLetterService.validateForSave(draft);
        } catch (IllegalArgumentException e) {
            showValidationError(e);
            return;
        }
        setBusy(true);
        statusLabel.setText("Saving draft...");
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() {
                dbManager.savePdfSetting(SETTING_KEY, draft.toJson().toString());
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    statusLabel.setText("Draft saved.");
                } catch (Exception e) {
                    statusLabel.setText("Draft could not be saved.");
                    showError(rootCause(e));
                } finally {
                    setBusy(false);
                }
            }
        }.execute();
    }

    private void preview() {
        HolidayLetterDraft draft = currentDraft();
        try {
            HolidayLetterService.validateForOutput(draft);
        } catch (IllegalArgumentException e) {
            showValidationError(e);
            return;
        }
        setBusy(true);
        statusLabel.setText("Loading the first active customer for preview...");
        new SwingWorker<String, Void>() {
            @Override
            protected String doInBackground() {
                List<Customer> active = HolidayLetterService.activeCustomers(dbManager.getAllCustomers());
                Customer sample = active.isEmpty() ? null : active.get(0);
                return HolidayLetterService.renderPreview(draft, sample);
            }

            @Override
            protected void done() {
                try {
                    String text = get();
                    JTextArea preview = new JTextArea(text, 24, 66);
                    preview.setEditable(false);
                    preview.setLineWrap(true);
                    preview.setWrapStyleWord(true);
                    preview.setCaretPosition(0);
                    JOptionPane.showMessageDialog(HolidayLetterPanel.this, new JScrollPane(preview),
                            "Holiday Letter — text preview", JOptionPane.PLAIN_MESSAGE);
                    statusLabel.setText("Preview uses the first active customer; no files were generated.");
                } catch (Exception e) {
                    statusLabel.setText("Preview could not be created.");
                    showError(rootCause(e));
                } finally {
                    setBusy(false);
                }
            }
        }.execute();
    }

    private void chooseFolder() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Choose the parent folder for holiday letters");
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        chooser.setAcceptAllFileFilterUsed(false);
        if (outputParent != null) chooser.setCurrentDirectory(outputParent.toFile());
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            outputParent = chooser.getSelectedFile().toPath();
            folderLabel.setText("Output parent: " + outputParent);
        }
    }

    private void generate() {
        HolidayLetterDraft draft = currentDraft();
        try {
            HolidayLetterService.validateForOutput(draft);
        } catch (IllegalArgumentException e) {
            showValidationError(e);
            return;
        }
        if (outputParent == null) {
            JOptionPane.showMessageDialog(this, "Choose an output folder first.", "Output folder required",
                    JOptionPane.WARNING_MESSAGE);
            return;
        }

        Path parent = outputParent;
        setBusy(true);
        statusLabel.setText("Loading current active customers and generating letters...");
        new SwingWorker<HolidayLetterService.BatchResult, Void>() {
            @Override
            protected HolidayLetterService.BatchResult doInBackground() throws Exception {
                List<Customer> customers = dbManager.getAllCustomers();
                Map<String, String> settings = dbManager.getAllPdfSettings();
                return HolidayLetterService.generateBatch(parent, draft, customers, settings);
            }

            @Override
            protected void done() {
                try {
                    HolidayLetterService.BatchResult result = get();
                    statusLabel.setText("Saved " + result.getSaved() + " of " + result.getTotal()
                            + " active-customer letters.");
                    StringBuilder report = new StringBuilder("Saved ")
                            .append(result.getSaved()).append(" of ").append(result.getTotal())
                            .append(" active-customer letters.\n\nBatch folder:\n").append(result.getDirectory());
                    if (!result.getErrors().isEmpty()) {
                        report.append("\n\nSome letters could not be written (existing files were kept):");
                        for (String error : result.getErrors()) report.append("\n• ").append(error);
                    }
                    JTextArea details = new JTextArea(report.toString(), Math.min(20, 7 + result.getErrors().size()), 72);
                    details.setEditable(false);
                    details.setLineWrap(true);
                    details.setWrapStyleWord(true);
                    JOptionPane.showMessageDialog(HolidayLetterPanel.this, new JScrollPane(details),
                            result.getErrors().isEmpty() ? "Holiday letters generated" : "Holiday letters partially generated",
                            result.getErrors().isEmpty() ? JOptionPane.INFORMATION_MESSAGE : JOptionPane.WARNING_MESSAGE);
                } catch (Exception e) {
                    statusLabel.setText("Holiday letters could not be generated.");
                    showError(rootCause(e));
                } finally {
                    setBusy(false);
                }
            }
        }.execute();
    }

    private void setBusy(boolean value) {
        busy = value;
        saveButton.setEnabled(!value);
        previewButton.setEnabled(!value);
        folderButton.setEnabled(!value);
        generateButton.setEnabled(!value);
        titleField.setEnabled(!value);
        holidayField.setEnabled(!value);
        closedFromField.setEnabled(!value);
        resumeDateField.setEnabled(!value);
        companyNameField.setEnabled(!value);
        bodyArea.setEnabled(!value);
    }

    private void showValidationError(IllegalArgumentException error) {
        JOptionPane.showMessageDialog(this, error.getMessage(), "Check holiday letter", JOptionPane.WARNING_MESSAGE);
    }

    private void showError(Throwable error) {
        JOptionPane.showMessageDialog(this, error.getMessage() == null ? error.toString() : error.getMessage(),
                "Holiday letter operation failed", JOptionPane.ERROR_MESSAGE);
    }

    private static Throwable rootCause(Throwable error) {
        Throwable result = error;
        while (result.getCause() != null) result = result.getCause();
        return result;
    }
}
