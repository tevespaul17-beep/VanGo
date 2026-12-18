import java.awt.*;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;

public class DriverConsolePanel extends JPanel {

    public interface Actions {
        void onJoinQueue(VanGoKiosk.Driver driver, String destination, String queueDate);
        void onRequestEarlyDeparture(String scheduleId);
        void onSwitchDriver();
        void onBackToLanding();
        String formatVan(VanGoKiosk.Van van);
        String formatDriver(VanGoKiosk.Van van);
    }

    private final Actions actions;
    private VanGoKiosk.Driver driver;
    private VanGoKiosk.Van assignedVan;

    private JLabel lblVehicle, lblMeta, lblQueueStatus, lblQueueTitle;
    private JComboBox<String> cbDestination;
    private JPanel tripsPanel;
    private DefaultTableModel modelRouteQueue;

    public DriverConsolePanel(Actions actions) {
        this.actions = actions;
        setLayout(new BorderLayout(0, 14));
        setBackground(VanGoTheme.BG);
        setBorder(new EmptyBorder(16, 22, 14, 22));

        add(buildTopCard(), BorderLayout.NORTH);
        add(buildCenterSplit(), BorderLayout.CENTER);
        add(buildFooter(), BorderLayout.SOUTH);
    }

    private JPanel buildTopCard() {
        lblVehicle = new JLabel("Driver — Assigned Vehicle");
        lblVehicle.setFont(VanGoTheme.font(20, Font.BOLD));
        lblVehicle.setForeground(VanGoTheme.NAVY);

        lblMeta = new JLabel("License: - | Phone: -");
        lblMeta.setFont(VanGoTheme.body());
        lblMeta.setForeground(VanGoTheme.TEXT_SECOND);

        lblQueueStatus = new JLabel("Queue Status: Not lined up yet");
        lblQueueStatus.setFont(VanGoTheme.font(12, Font.BOLD));

        cbDestination = new JComboBox<>(new ArrayList<>(RouteCorridor.getKnownDestinations()).toArray(new String[0]));
        VanGoModernUI.styleComboBox(cbDestination);
        cbDestination.setPreferredSize(new Dimension(210, 40));

        ClarityButton btnJoin = new ClarityButton("+ Join Route Queue", VanGoTheme.ORANGE, Color.WHITE, VanGoTheme.ORANGE, 13);
        btnJoin.setPreferredSize(new Dimension(185, 40));
        btnJoin.addActionListener(e -> {
            String dest = (String) cbDestination.getSelectedItem();
            if (driver != null && dest != null) {
                actions.onJoinQueue(driver, dest, LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE));
            }
        });

        JPanel joinRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 4));
        joinRow.setOpaque(false);
        joinRow.add(new JLabel("Destination:"));
        joinRow.add(cbDestination);
        joinRow.add(btnJoin);

        JPanel info = new JPanel();
        info.setLayout(new BoxLayout(info, BoxLayout.Y_AXIS));
        info.setOpaque(false);
        info.add(lblVehicle);
        info.add(lblMeta);
        info.add(lblQueueStatus);

        JPanel card = VanGoModernUI.createRoundedCard(20, 22);
        card.setLayout(new BorderLayout(12, 10));
        card.add(info, BorderLayout.NORTH);
        card.add(joinRow, BorderLayout.SOUTH);
        return card;
    }

    private JPanel buildCenterSplit() {
        tripsPanel = new JPanel();
        tripsPanel.setLayout(new BoxLayout(tripsPanel, BoxLayout.Y_AXIS));
        tripsPanel.setOpaque(false);

        lblQueueTitle = new JLabel("Route Queue");
        lblQueueTitle.setFont(VanGoTheme.h3());
        lblQueueTitle.setForeground(VanGoTheme.NAVY);

        modelRouteQueue = new DefaultTableModel(new String[]{"Queue #", "Queue Date", "Van Model", "Plate No.", "Driver", "Load", "Status"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        JTable tbl = new JTable(modelRouteQueue);
        VanGoModernUI.styleTable(tbl);

        JPanel right = VanGoModernUI.createRoundedCard(20, 22);
        right.setLayout(new BorderLayout(0, 10));
        right.add(lblQueueTitle, BorderLayout.NORTH);
        right.add(VanGoModernUI.wrapTable(tbl), BorderLayout.CENTER);

        JPanel split = new JPanel(new GridLayout(1, 2, 16, 0));
        split.setOpaque(false);
        split.add(new JScrollPane(tripsPanel));
        split.add(right);
        return split;
    }

    private JPanel buildFooter() {
        JButton btnSwitch = VanGoModernUI.createSecondaryButton("<- Switch Driver");
        btnSwitch.addActionListener(e -> actions.onSwitchDriver());
        JButton btnLand = VanGoModernUI.createSecondaryButton("Portal Landing");
        btnLand.addActionListener(e -> actions.onBackToLanding());

        JPanel bar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        bar.setOpaque(false);
        bar.add(btnSwitch);
        bar.add(btnLand);
        return bar;
    }

    public void render(
            VanGoKiosk.Driver driver,
            VanGoKiosk.Van van,
            List<VanGoKiosk.Schedule> schedules,
            VanGoKiosk.DriverQueue queue,
            java.util.Map<String, String> queueDates
    ) {
        this.driver = driver;
        this.assignedVan = van;
        if (driver == null) return;

        lblVehicle.setText(driver.getName() + " — " + (van != null ? actions.formatVan(van) : "No Van Assigned"));
        lblMeta.setText("License: " + driver.getLicenseNo() + "  |  Phone: " + driver.getPhone());

        List<String> active = new ArrayList<>();
        queue.getAllQueues().forEach((dest, q) -> {
            int pos = queue.positionOf(dest, van);
            if (pos > 0) active.add(dest + " (#" + pos + "/" + q.size() + ")");
        });
        lblQueueStatus.setText(active.isEmpty() ? "Queue Status: Not lined up yet" : "Active Queue: " + String.join(" • ", active));
        lblQueueStatus.setForeground(active.isEmpty() ? VanGoTheme.WARN : VanGoTheme.GO);

        tripsPanel.removeAll();
        if (van != null) {
            for (VanGoKiosk.Schedule s : schedules) {
                if (s.getVan() == null || !s.getVan().getId().equalsIgnoreCase(van.getId())) continue;
                int qPos = queue.positionOf(s.getDestination(), van);
                int minEarly = (int) Math.ceil(s.getCapacity() * 0.70);

                JPanel card = VanGoModernUI.createRoundedCard(16, 16);
                card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
                JLabel title = new JLabel(s.getDestination() + " (" + s.getId() + ")" + (s.isDispatched() ? " [DISPATCHED]" : qPos == 1 ? " [#1 BOARDING]" : ""));
                title.setFont(VanGoTheme.font(14, Font.BOLD));
                title.setForeground(VanGoTheme.NAVY);

                ClarityButton btnEarly = new ClarityButton(
                        s.isDispatched() ? "Dispatched" : (s.getDriverDepartureRequested() ? "Requested" : "Request Early Departure"),
                        VanGoTheme.WARN, Color.WHITE, VanGoTheme.WARN, 12
                );
                btnEarly.setEnabled(!s.isDispatched() && !s.getDriverDepartureRequested() && qPos == 1);
                btnEarly.addActionListener(e -> actions.onRequestEarlyDeparture(s.getId()));

                card.add(title);
                card.add(Box.createRigidArea(new Dimension(0, 6)));
                card.add(new JLabel("Load: " + s.getBookedCount() + " / " + s.getCapacity() + " (Min early: " + minEarly + ")"));
                card.add(Box.createRigidArea(new Dimension(0, 8)));
                card.add(btnEarly);
                card.setMaximumSize(new Dimension(Integer.MAX_VALUE, card.getPreferredSize().height + 8));
                tripsPanel.add(card);
                tripsPanel.add(Box.createRigidArea(new Dimension(0, 10)));
            }
        }
        tripsPanel.revalidate();
        tripsPanel.repaint();

        String selectedDest = (String) cbDestination.getSelectedItem();
        if (selectedDest == null) return;
        lblQueueTitle.setText("Route Queue — " + selectedDest);
        modelRouteQueue.setRowCount(0);
        List<VanGoKiosk.Van> q = queue.getQueue(selectedDest);
        for (int i = 0; i < q.size(); i++) {
            VanGoKiosk.Van v = q.get(i);
            String load = "0 / " + v.getCapacity();
            for (VanGoKiosk.Schedule s : schedules) {
                if (!s.isDispatched() && s.getDestination().equalsIgnoreCase(selectedDest)
                        && s.getVan() != null && s.getVan().getId().equalsIgnoreCase(v.getId())) {
                    load = s.getBookedCount() + " / " + s.getCapacity();
                    break;
                }
            }
            String dKey = selectedDest.trim().toUpperCase() + "|" + v.getId();
            modelRouteQueue.addRow(new Object[]{
                    "#" + (i + 1), queueDates.getOrDefault(dKey, ""), v.getModel(), v.getPlateNumber(),
                    actions.formatDriver(v), load, i == 0 ? "#1 BOARDING" : "STANDBY"
            });
        }
    }
}