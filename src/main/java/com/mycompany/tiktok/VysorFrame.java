package com.mycompany.tiktok;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.util.List;
import java.util.concurrent.ExecutionException;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;

public final class VysorFrame extends JFrame {
    private final JButton refresh = new JButton("Refresh");
    private final JButton scroll = new JButton("Scroll");
    private final JButton follow = new JButton("Click Follow");
    private List<VysorWindows.Window> windows = List.of();
    private final JLabel status = new JLabel();
    private final DefaultTableModel model = new DefaultTableModel(new String[]{"Window title", "Handle"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };

    public VysorFrame() {
        super("tiktok | Vysor windows");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        JTable table = new JTable(model);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        Runnable updateActions = () -> {
            boolean enabled = refresh.isEnabled() && table.getSelectedRow() >= 0;
            scroll.setEnabled(enabled);
            follow.setEnabled(enabled);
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
        table.getColumnModel().getColumn(1).setMaxWidth(145);
        table.setPreferredScrollableViewportSize(new Dimension(520, 280));
        add(new JScrollPane(table), BorderLayout.CENTER);
        JPanel footer = new JPanel(new BorderLayout());
        footer.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        footer.add(status, BorderLayout.CENTER);
        JPanel actions = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 5, 0));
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

    private void loadWindows() {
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
                        model.addRow(new Object[]{window.title(), window.handle()});
                    }
                    status.setText(windows.isEmpty() ? "No Vysor windows found" : windows.size() + " windows");
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    status.setText("Refresh interrupted");
                } catch (ExecutionException ex) {
                    status.setText("Could not read Windows desktop");
                } finally {
                    refresh.setEnabled(true);
                }
            }
        }.execute();
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new VysorFrame().setVisible(true));
    }
}
