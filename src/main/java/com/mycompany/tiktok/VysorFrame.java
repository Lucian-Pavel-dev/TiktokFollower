package com.mycompany.tiktok;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;

public final class VysorFrame extends JFrame {
    private final JButton refresh = new JButton("Refresh");
    private final JButton scroll = new JButton("Scroll");
    private final JButton follow = new JButton("Click Follow");
    private List<VysorWindows.Window> windows = List.of();
    private final JLabel status = new JLabel();
    private final JButton start = new JButton("Start following");
    private final JLabel count = new JLabel("(0/0)");
    private final Path settingsFile = Path.of(System.getProperty("user.home"), ".tiktok.properties");
    private final Properties preferences = loadSettings();
    private final JSpinner interval = new JSpinner(new SpinnerNumberModel(
            readSetting("waitSeconds", 30, 0), 0, Integer.MAX_VALUE, 1));
    private final JSpinner limit = new JSpinner(new SpinnerNumberModel(
            readSetting("followLimit", 1000, 1), 1, Integer.MAX_VALUE, 1));
    private final JTable table = new JTable();
    private Following following;
    private final DefaultTableModel model = new DefaultTableModel(new String[]{"Use", "Window title", "Handle"}, 0) {
        @Override
        public Class<?> getColumnClass(int column) {
            return column == 0 ? Boolean.class : String.class;
        }

        @Override
        public boolean isCellEditable(int row, int column) {
            return column == 0 && windows.get(row).isDevice();
        }
    };

    private Properties loadSettings() {
        Properties settings = new Properties();
        if (Files.exists(settingsFile)) {
            try (var input = Files.newInputStream(settingsFile)) {
                settings.load(input);
            } catch (IOException | IllegalArgumentException ex) {
                status.setText("Could not read " + settingsFile);
            }
        }
        return settings;
    }

    private int readSetting(String key, int fallback, int minimum) {
        try {
            int value = Integer.parseInt(preferences.getProperty(key));
            return value >= minimum ? value : fallback;
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private void saveSettings() {
        preferences.setProperty("waitSeconds", interval.getValue().toString());
        preferences.setProperty("followLimit", limit.getValue().toString());
        try (var output = Files.newOutputStream(settingsFile)) {
            preferences.store(output, null);
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this, "Could not save " + settingsFile);
        }
    }

    public VysorFrame() {
        super("tiktok | Vysor windows");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        table.setModel(model);
        model.addTableModelListener(event -> updateCount());
        JCheckBox box = new JCheckBox();
        table.setDefaultRenderer(Boolean.class, (source, value, selected, focused, row, column) -> {
            box.setHorizontalAlignment(SwingConstants.CENTER);
            box.setSelected(Boolean.TRUE.equals(value));
            box.setVisible(value != null);
            box.setBackground(selected ? source.getSelectionBackground() : source.getBackground());
            return box;
        });
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        Runnable updateActions = () -> {
            boolean enabled = refresh.isEnabled() && table.getSelectedRow() >= 0;
            scroll.setEnabled(enabled);
            follow.setEnabled(enabled);
            start.setEnabled(refresh.isEnabled() || following != null);
        };
        updateActions.run();
        table.getSelectionModel().addListSelectionListener(event -> updateActions.run());
        follow.addActionListener(event -> {
            VysorWindows.Window selected = windows.get(table.getSelectedRow());
            refresh.setEnabled(false);
            updateActions.run();
            table.setEnabled(false);
            status.setText("Finding Follow...");
            new SwingWorker<String, Void>() {
                @Override
                protected String doInBackground() throws Exception {
                    return selected.clickFollow();
                }

                @Override
                protected void done() {
                    try {
                        status.setText(get());
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                        status.setText("Click interrupted");
                    } catch (ExecutionException ex) {
                        status.setText("Could not click Follow");
                    } finally {
                        table.setEnabled(true);
                        refresh.setEnabled(true);
                        updateActions.run();
                    }
                }
            }.execute();
        });
        scroll.addActionListener(event -> {
            int row = table.getSelectedRow();
            if (row >= 0) {
                status.setText(windows.get(row).scrollDown()
                        ? "Scroll sent" : "Could not scroll. Refresh the window list.");
            }
        });
        table.setRowHeight(26);
        table.getColumnModel().getColumn(0).setMaxWidth(48);
        table.getColumnModel().getColumn(2).setMaxWidth(145);
        table.setPreferredScrollableViewportSize(new Dimension(460, 280));
        add(new JScrollPane(table), BorderLayout.CENTER);
        JPanel settings = new JPanel(new GridLayout(3, 1, 0, 10));
        settings.setBorder(BorderFactory.createEmptyBorder(12, 12, 0, 12));
        JPanel wait = new JPanel(new FlowLayout(FlowLayout.LEFT));
        ((JSpinner.DefaultEditor) interval.getEditor()).getTextField().setColumns(6);
        ((JSpinner.DefaultEditor) limit.getEditor()).getTextField().setColumns(6);
        wait.add(new JLabel("Minimum wait per device"));
        wait.add(interval);
        wait.add(new JLabel("seconds"));
        JPanel total = new JPanel(new FlowLayout(FlowLayout.LEFT));
        total.add(new JLabel("Stop after"));
        total.add(limit);
        interval.addChangeListener(event -> {
            saveSettings();
            if (following != null) {
                following.setSeconds((int) interval.getValue());
            }
        });
        limit.addChangeListener(event -> {
            saveSettings();
            if (following != null) {
                following.setLimit((int) limit.getValue());
            }
        });
        total.add(new JLabel("total follows"));
        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEFT));
        controls.add(start);
        controls.add(count);
        settings.add(wait);
        settings.add(total);
        settings.add(controls);
        add(settings, BorderLayout.EAST);
        start.addActionListener(event -> {
            if (following != null) {
                start.setEnabled(false);
                status.setText("Stopping...");
                following.stop();
                return;
            }
            if (table.isEditing()) {
                table.getCellEditor().stopCellEditing();
            }
            List<VysorWindows.Window> devices = selectedDevices();
            if (devices.isEmpty()) {
                JOptionPane.showMessageDialog(this, "Please select at least one device.",
                        "Select devices", JOptionPane.INFORMATION_MESSAGE);
                return;
            }
            try {
                interval.commitEdit();
                limit.commitEdit();
            } catch (java.text.ParseException ex) {
                JOptionPane.showMessageDialog(this, "Enter a nonnegative wait and a positive total.");
                return;
            }
            following = new Following(devices, (int) interval.getValue(), (int) limit.getValue(),
                    message -> {
                        if (start.isEnabled()) {
                            status.setText(message);
                        }
                    });
            start.setText("Stop following");
            setRunning(true);
            status.setText("Starting...");
            following.start(message -> {
                following = null;
                start.setText("Start following");
                setRunning(false);
                status.setText(message);
            });
        });
        JPanel footer = new JPanel(new BorderLayout());
        footer.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        footer.add(status, BorderLayout.CENTER);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 5, 0));
        actions.add(follow);
        actions.add(scroll);
        actions.add(refresh);
        footer.add(actions, BorderLayout.EAST);
        add(footer, BorderLayout.SOUTH);
        refresh.addActionListener(event -> loadWindows());
        pack();
        setLocationRelativeTo(null);
        loadWindows();
    }

    private List<VysorWindows.Window> selectedDevices() {
        List<VysorWindows.Window> selected = new ArrayList<>();
        for (int row = 0; row < model.getRowCount(); row++) {
            if (Boolean.TRUE.equals(model.getValueAt(row, 0))) {
                selected.add(windows.get(row));
            }
        }
        return selected;
    }

    private void updateCount() {
        long total = windows.stream().filter(VysorWindows.Window::isDevice).count();
        count.setText("(" + selectedDevices().size() + "/" + total + ")");
    }

    private void setRunning(boolean running) {
        table.setEnabled(!running);
        refresh.setEnabled(!running);
        scroll.setEnabled(!running && table.getSelectedRow() >= 0);
        follow.setEnabled(!running && table.getSelectedRow() >= 0);
        start.setEnabled(true);
    }

    private void loadWindows() {
        start.setEnabled(false);
        refresh.setEnabled(false);
        scroll.setEnabled(false);
        follow.setEnabled(false);
        status.setText("Reading windows…");
        new SwingWorker<List<VysorWindows.Window>, Void>() {
            @Override
            protected List<VysorWindows.Window> doInBackground() {
                return VysorWindows.list();
            }

            @Override
            protected void done() {
                model.setRowCount(0);
                windows = List.of();
                try {
                    windows = get();
                    for (VysorWindows.Window window : windows) {
                        model.addRow(new Object[]{window.isDevice() ? Boolean.FALSE : null,
                                window.title(), window.handle()});
                    }
                    status.setText(windows.isEmpty() ? "No Vysor windows found" : windows.size() + " windows");
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    status.setText("Refresh interrupted");
                } catch (ExecutionException ex) {
                    status.setText("Could not read Windows desktop");
                } finally {
                    refresh.setEnabled(true);
                    start.setEnabled(true);
                    updateCount();
                }
            }
        }.execute();
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new VysorFrame().setVisible(true));
    }
}
