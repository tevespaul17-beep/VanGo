import java.awt.*;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

public class AdminPortalPanel extends JPanel {

    public interface Actions {
        void onSyncNow();
        void onCleanResetData();
        void onLockPortal();
        void onDispatchTrip(String scheduleId);
        void onQueueVanToRoute(String destination, VanGoKiosk.Van van, String queueDate);
        void onEditQueueDate(String route, VanGoKiosk.Van van, String newDate);
        void onForfeitQueueSlot(String route, VanGoKiosk.Van van);
        void onConfirmBooking(String referenceNo);
        void onCancelBooking(String referenceNo);
        void onSaveStopFare(String stopName, double fare);
        void onSaveVan(VanGoKiosk.Van existing, String model, String plate, int capacity, VanGoKiosk.Driver driver);
        void onSaveDriver(VanGoKiosk.Driver existing, String name, String license, String phone);
        String formatVan(VanGoKiosk.Van van);
        String formatDriver(VanGoKiosk.Van van);
    }

    private final Actions actions;
    private final CardLayout contentLayout = new CardLayout();
    private final JPanel contentStack = new JPanel(contentLayout);
    private final Map<String, JButton> tabButtons = new LinkedHashMap<>();

    // Top KPIs
    private JLabel lblTripsToday, lblReadyToDispatch, lblBoarding;

    // Reports & Stats KPIs + Filters
    private JComboBox<String> cbReportPeriod, cbReportGroupBy;
    private JLabel lblReportShowing, lblRepRevenue, lblRepDepartures, lblRepPassengers, lblRepCancelRate;

    // Queue filter
    private JComboBox<String> cbQueueRouteFilter;

    // Tables & models
    private DefaultTableModel modelDispatch, modelQueue, modelCounter, modelReports;
    private DefaultTableModel modelDispatchLog, modelSchedules, modelStopFares, modelFleet, modelDrivers;
    private JTable tableDispatch, tableQueue, tableCounter, tableStopFares, tableFleet, tableDrivers;

    // Booking Counter controls
    private JTextField txtLookupRef;
    private JComboBox<String> cbBookingFilter;
    private JTextArea txtBookingDetails;
    private JButton btnConfirmBooking, btnCancelBooking;

    // Cached snapshots
    private List<VanGoKiosk.Schedule> currentSchedules = new ArrayList<>();
    private List<VanGoKiosk.Van> currentVans = new ArrayList<>();
    private List<VanGoKiosk.Driver> currentDrivers = new ArrayList<>();
    private Map<String, Double> currentStopFares = new LinkedHashMap<>();
    private Map<String, VanGoKiosk.Booking> currentBookings = new LinkedHashMap<>();

    public AdminPortalPanel(Actions actions) {
        this.actions = actions;
        setLayout(new BorderLayout(0, 14));
        setBackground(VanGoTheme.BG);
        setBorder(new EmptyBorder(16, 24, 16, 24));

        add(buildTopKpiStrip(), BorderLayout.NORTH);
        add(buildWorkspaceArea(), BorderLayout.CENTER);
        add(buildBottomBar(), BorderLayout.SOUTH);

        switchTab("DISPATCH_HUB");
    }

    public JPanel buildHeaderActionButtons() {
        JPanel box = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        box.setOpaque(false);

        JButton btnPass = VanGoModernUI.createSecondaryButton("Change Password");
        btnPass.addActionListener(e -> AdminAuthDialog.promptChangePassword(this));

        JButton btnReset = VanGoModernUI.createSecondaryButton("Clean / Reset Data");
        btnReset.setForeground(VanGoTheme.DANGER);
        btnReset.addActionListener(e -> actions.onCleanResetData());

        JButton btnSync = VanGoModernUI.createSecondaryButton("Push Sync to Kiosk");
        btnSync.addActionListener(e -> {
            actions.onSyncNow();
            KioskDialogs.info(this, "Synced", "Latest schedules, fares, and queue state pushed to Kiosk.");
        });

        box.add(btnPass);
        box.add(btnReset);
        box.add(btnSync);
        return box;
    }

    private JPanel buildTopKpiStrip() {
        JPanel strip = new JPanel(new GridLayout(1, 3, 18, 0));
        strip.setOpaque(false);
        strip.setPreferredSize(new Dimension(0, 96));

        lblTripsToday = new JLabel("0");
        lblReadyToDispatch = new JLabel("0");
        lblBoarding = new JLabel("0");

        strip.add(kpiCard("TRIPS TODAY", lblTripsToday, null, VanGoTheme.NAVY));
        strip.add(kpiCard("READY TO DISPATCH", lblReadyToDispatch, null, VanGoTheme.WARN));
        strip.add(kpiCard("BOARDING", lblBoarding, null, VanGoTheme.GO));
        return strip;
    }

    private JPanel kpiCard(String title, JLabel valueLabel, String subtitle, Color accent) {
        JPanel card = VanGoModernUI.createRoundedCard(14, 16);
        card.setLayout(new BorderLayout(12, 0));

        JPanel bar = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setColor(accent);
                g2.fillRoundRect(0, 2, 5, getHeight() - 4, 5, 5);
                g2.dispose();
            }
        };
        bar.setOpaque(false);
        bar.setPreferredSize(new Dimension(7, 0));

        valueLabel.setFont(VanGoTheme.font(24, Font.BOLD));
        valueLabel.setForeground(VanGoTheme.NAVY);

        JLabel lblTitle = new JLabel(title);
        lblTitle.setFont(VanGoTheme.font(11, Font.BOLD));
        lblTitle.setForeground(VanGoTheme.TEXT_SECOND);

        JPanel col = new JPanel();
        col.setLayout(new BoxLayout(col, BoxLayout.Y_AXIS));
        col.setOpaque(false);
        col.add(lblTitle);
        col.add(Box.createRigidArea(new Dimension(0, 4)));
        col.add(valueLabel);
        if (subtitle != null) {
            JLabel sub = new JLabel(subtitle);
            sub.setFont(VanGoTheme.font(11, Font.PLAIN));
            sub.setForeground(VanGoTheme.TEXT_TERT);
            col.add(Box.createRigidArea(new Dimension(0, 2)));
            col.add(sub);
        }

        card.add(bar, BorderLayout.WEST);
        card.add(col, BorderLayout.CENTER);
        return card;
    }

    private JPanel buildWorkspaceArea() {
        JPanel outer = new JPanel(new BorderLayout(0, 10));
        outer.setOpaque(false);

        JPanel tabsRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        tabsRow.setOpaque(false);

        addTab(tabsRow, "DISPATCH_HUB", "Dispatch Hub");
        addTab(tabsRow, "ROUTE_QUEUE", "Route Queue");
        addTab(tabsRow, "BOOKING_COUNTER", "Booking Counter");
        addTab(tabsRow, "REPORTS_STATS", "Reports & Stats");
        addTab(tabsRow, "DISPATCHED_LOG", "Dispatched Log");
        addTab(tabsRow, "SCHEDULES", "Schedules");
        addTab(tabsRow, "STOP_FARES", "Stop Fares");
        addTab(tabsRow, "FLEET", "Fleet");
        addTab(tabsRow, "DRIVERS", "Drivers");

        contentStack.add(buildDispatchHubTab(), "DISPATCH_HUB");
        contentStack.add(buildRouteQueueTab(), "ROUTE_QUEUE");
        contentStack.add(buildBookingCounterTab(), "BOOKING_COUNTER");
        contentStack.add(buildReportsStatsTab(), "REPORTS_STATS");
        contentStack.add(buildSimpleTableTab(modelDispatchLog = readOnlyModel("Trip ID", "Destination", "Dispatch Rule", "Vehicle", "Driver", "Dispatched At", "Corridor")), "DISPATCHED_LOG");
        contentStack.add(buildSimpleTableTab(modelSchedules = readOnlyModel("Trip ID", "Destination", "Queue #", "Queue Date", "Dispatch Rule", "Fare", "Vehicle", "Driver")), "SCHEDULES");
        contentStack.add(buildStopFaresTab(), "STOP_FARES");
        contentStack.add(buildFleetTab(), "FLEET");
        contentStack.add(buildDriversTab(), "DRIVERS");

        JPanel workspaceCard = VanGoModernUI.createRoundedCard(18, 18);
        workspaceCard.setLayout(new BorderLayout());
        workspaceCard.add(contentStack, BorderLayout.CENTER);

        outer.add(tabsRow, BorderLayout.NORTH);
        outer.add(workspaceCard, BorderLayout.CENTER);
        return outer;
    }

    private void addTab(JPanel container, String key, String label) {
        JButton btn = VanGoModernUI.createSecondaryButton(label);
        btn.setPreferredSize(new Dimension(132, 38));
        btn.setBorder(new EmptyBorder(0, 12, 0, 12));
        btn.addActionListener(e -> switchTab(key));
        tabButtons.put(key, btn);
        container.add(btn);
    }

    public void switchTab(String key) {
        contentLayout.show(contentStack, key);
        tabButtons.forEach((k, b) -> {
            boolean active = k.equals(key);
            b.setBackground(active ? VanGoTheme.NAVY : VanGoTheme.SURFACE);
            b.setForeground(active ? Color.WHITE : VanGoTheme.NAVY);
            b.setBorder(active
                    ? BorderFactory.createCompoundBorder(new javax.swing.border.LineBorder(VanGoTheme.ORANGE, 2, true), new EmptyBorder(0, 10, 0, 10))
                    : new EmptyBorder(0, 12, 0, 12));
            b.repaint();
        });
    }

    // ==================== TAB 1: DISPATCH HUB ====================

    private JPanel buildDispatchHubTab() {
        modelDispatch = readOnlyModel("Trip ID", "Destination", "Queue #", "Queue Date", "Occupancy", "Vehicle", "Driver", "Status");
        tableDispatch = styledTable(modelDispatch);
        tableDispatch.getColumnModel().getColumn(7).setCellRenderer(new StatusBadgeRenderer());

        JPanel side = VanGoModernUI.createRoundedCard(16, 18, VanGoTheme.SURFACE_ALT, VanGoTheme.BORDER, 1);
        side.setLayout(new BoxLayout(side, BoxLayout.Y_AXIS));
        side.setPreferredSize(new Dimension(290, 0));

        JLabel heading = new JLabel("Quick Dispatch");
        heading.setFont(VanGoTheme.h3());
        heading.setForeground(VanGoTheme.NAVY);
        heading.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel hint = new JLabel("<html><body style='width:240px;color:#475569;font-size:12px;'>"
                + "Select a <b>#1 queued</b> trip row on the left to dispatch a full van immediately, or authorize an <b>early departure</b> at the counter's discretion."
                + "</body></html>");
        hint.setAlignmentX(Component.LEFT_ALIGNMENT);

        ClarityButton btnDispatch = new ClarityButton("Dispatch Van", VanGoTheme.ORANGE, Color.WHITE, VanGoTheme.ORANGE, 14);
        btnDispatch.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        btnDispatch.setAlignmentX(Component.LEFT_ALIGNMENT);
        btnDispatch.addActionListener(e -> {
            int row = tableDispatch.getSelectedRow();
            if (row < 0) {
                KioskDialogs.warn(this, "Select a Trip", "Please choose a queued trip from the table first.");
                return;
            }
            actions.onDispatchTrip(String.valueOf(modelDispatch.getValueAt(row, 0)));
        });

        side.add(heading);
        side.add(Box.createRigidArea(new Dimension(0, 8)));
        side.add(hint);
        side.add(Box.createRigidArea(new Dimension(0, 18)));
        side.add(btnDispatch);

        JPanel wrap = new JPanel(new BorderLayout(16, 0));
        wrap.setOpaque(false);
        wrap.add(VanGoModernUI.wrapTable(tableDispatch), BorderLayout.CENTER);
        wrap.add(side, BorderLayout.EAST);
        return wrap;
    }

    // ==================== TAB 2: ROUTE QUEUE ====================

    private JPanel buildRouteQueueTab() {
        List<String> routes = new ArrayList<>();
        routes.add("All Routes (Masterlist)");
        routes.addAll(RouteCorridor.getKnownDestinations());
        cbQueueRouteFilter = new JComboBox<>(routes.toArray(new String[0]));
        VanGoModernUI.styleComboBox(cbQueueRouteFilter);
        cbQueueRouteFilter.setPreferredSize(new Dimension(230, 38));
        cbQueueRouteFilter.addActionListener(e -> actions.onSyncNow());

        JPanel filterBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        filterBar.setOpaque(false);
        JLabel lblFilter = new JLabel("Filter Route:");
        lblFilter.setFont(VanGoTheme.font(13, Font.BOLD));
        lblFilter.setForeground(VanGoTheme.NAVY);
        filterBar.add(lblFilter);
        filterBar.add(cbQueueRouteFilter);

        modelQueue = readOnlyModel("Route", "Queue #", "Queue Date", "Van Model", "Plate No", "Driver Name", "Occupancy", "Status");
        tableQueue = styledTable(modelQueue);

        JPanel side = VanGoModernUI.createRoundedCard(16, 18, VanGoTheme.SURFACE_ALT, VanGoTheme.BORDER, 1);
        side.setLayout(new BoxLayout(side, BoxLayout.Y_AXIS));
        side.setPreferredSize(new Dimension(290, 0));

        JLabel title = new JLabel("Queue Actions");
        title.setFont(VanGoTheme.h3());
        title.setForeground(VanGoTheme.NAVY);
        title.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel desc = new JLabel("<html><body style='width:240px;color:#475569;font-size:12px;'>"
                + "Assign a van to a route lineup, or select a queue row to edit its Queue Date or remove an absent driver."
                + "</body></html>");
        desc.setAlignmentX(Component.LEFT_ALIGNMENT);

        ClarityButton btnQueueVan = new ClarityButton("+ Queue Van to Route", VanGoTheme.ORANGE, Color.WHITE, VanGoTheme.ORANGE, 13);
        btnQueueVan.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        btnQueueVan.setAlignmentX(Component.LEFT_ALIGNMENT);
        btnQueueVan.addActionListener(e -> openQueueVanDialog());

        ClarityButton btnEditDate = new ClarityButton("Edit Queue Date", VanGoTheme.NAVY, Color.WHITE, VanGoTheme.NAVY, 13);
        btnEditDate.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        btnEditDate.setAlignmentX(Component.LEFT_ALIGNMENT);
        btnEditDate.addActionListener(e -> {
            int r = tableQueue.getSelectedRow();
            if (r < 0) return;
            String route = String.valueOf(modelQueue.getValueAt(r, 0));
            String curDate = String.valueOf(modelQueue.getValueAt(r, 2));
            VanGoKiosk.Van van = findVanByPlate(String.valueOf(modelQueue.getValueAt(r, 4)));
            if (van == null) return;
            String nextDate = KioskDialogs.input(this, "Edit Queue Date", "Queue Date (YYYY-MM-DD):", curDate);
            if (nextDate != null && !nextDate.isBlank()) {
                actions.onEditQueueDate(route, van, nextDate.trim());
            }
        });

        ClarityButton btnForfeit = new ClarityButton("Forfeit Absent Driver", VanGoTheme.DANGER, Color.WHITE, VanGoTheme.DANGER, 13);
        btnForfeit.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        btnForfeit.setAlignmentX(Component.LEFT_ALIGNMENT);
        btnForfeit.addActionListener(e -> {
            int r = tableQueue.getSelectedRow();
            if (r < 0) return;
            String route = String.valueOf(modelQueue.getValueAt(r, 0));
            VanGoKiosk.Van van = findVanByPlate(String.valueOf(modelQueue.getValueAt(r, 4)));
            if (van != null && KioskDialogs.confirm(this, "Forfeit Absent Driver",
                    "Remove " + actions.formatVan(van) + " from " + route + "?", "Forfeit", "Cancel")) {
                actions.onForfeitQueueSlot(route, van);
            }
        });

        side.add(title);
        side.add(Box.createRigidArea(new Dimension(0, 6)));
        side.add(desc);
        side.add(Box.createRigidArea(new Dimension(0, 14)));
        side.add(btnQueueVan);
        side.add(Box.createRigidArea(new Dimension(0, 10)));
        side.add(btnEditDate);
        side.add(Box.createRigidArea(new Dimension(0, 10)));
        side.add(btnForfeit);

        JPanel center = new JPanel(new BorderLayout(0, 10));
        center.setOpaque(false);
        center.add(filterBar, BorderLayout.NORTH);
        center.add(VanGoModernUI.wrapTable(tableQueue), BorderLayout.CENTER);

        JPanel wrap = new JPanel(new BorderLayout(16, 0));
        wrap.setOpaque(false);
        wrap.add(center, BorderLayout.CENTER);
        wrap.add(side, BorderLayout.EAST);
        return wrap;
    }

    private void openQueueVanDialog() {
        if (currentVans.isEmpty()) {
            KioskDialogs.warn(this, "No Fleet Vans", "Add a van under the Fleet tab first.");
            return;
        }
        JComboBox<String> cbDest = new JComboBox<>(new ArrayList<>(RouteCorridor.getKnownDestinations()).toArray(new String[0]));
        VanGoModernUI.styleComboBox(cbDest);
        JComboBox<VanGoKiosk.Van> cbVan = new JComboBox<>(currentVans.toArray(new VanGoKiosk.Van[0]));
        VanGoModernUI.styleComboBox(cbVan);
        JTextField txtDate = VanGoModernUI.createStyledTextField("YYYY-MM-DD");
        txtDate.setText(LocalDate.now().toString());

        JPanel form = new JPanel();
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.add(new JLabel("Route Destination:")); form.add(cbDest);
        form.add(Box.createRigidArea(new Dimension(0, 10)));
        form.add(new JLabel("Van:")); form.add(cbVan);
        form.add(Box.createRigidArea(new Dimension(0, 10)));
        form.add(new JLabel("Queue Date:")); form.add(txtDate);

        if (KioskDialogs.panelDialog(this, "Queue Van to Route", "QUEUE", form, "Add to Queue")) {
            String dest = (String) cbDest.getSelectedItem();
            VanGoKiosk.Van van = (VanGoKiosk.Van) cbVan.getSelectedItem();
            if (dest != null && van != null) {
                actions.onQueueVanToRoute(dest, van, txtDate.getText().trim());
            }
        }
    }

    // ==================== TAB 3: BOOKING COUNTER ====================

    private JPanel buildBookingCounterTab() {
        JLabel lblLookup = new JLabel("Lookup Ref:");
        lblLookup.setFont(VanGoTheme.font(13, Font.BOLD));
        lblLookup.setForeground(VanGoTheme.NAVY);

        txtLookupRef = VanGoModernUI.createStyledTextField("");
        txtLookupRef.setPreferredSize(new Dimension(190, 38));

        ClarityButton btnFind = new ClarityButton("Find Pass", VanGoTheme.NAVY, Color.WHITE, VanGoTheme.NAVY, 13);
        btnFind.setPreferredSize(new Dimension(115, 38));
        btnFind.addActionListener(e -> refreshBookingCounter());

        cbBookingFilter = new JComboBox<>(new String[]{"Active & Confirmed", "Unconfirmed Only", "Confirmed Only", "All Bookings"});
        VanGoModernUI.styleComboBox(cbBookingFilter);
        cbBookingFilter.setPreferredSize(new Dimension(190, 38));
        cbBookingFilter.addActionListener(e -> refreshBookingCounter());

        JButton btnRefresh = VanGoModernUI.createSecondaryButton("Refresh");
        btnRefresh.setPreferredSize(new Dimension(105, 38));
        btnRefresh.addActionListener(e -> {
            txtLookupRef.setText("");
            actions.onSyncNow();
        });

        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        toolbar.setOpaque(false);
        toolbar.add(lblLookup);
        toolbar.add(txtLookupRef);
        toolbar.add(btnFind);
        toolbar.add(cbBookingFilter);
        toolbar.add(btnRefresh);

        modelCounter = readOnlyModel("Ref No.", "Passenger", "Destination", "Seats", "Total Due", "Status");
        tableCounter = styledTable(modelCounter);

        JPanel left = new JPanel(new BorderLayout(0, 10));
        left.setOpaque(false);
        left.add(toolbar, BorderLayout.NORTH);
        left.add(VanGoModernUI.wrapTable(tableCounter), BorderLayout.CENTER);

        JPanel detailCard = VanGoModernUI.createRoundedCard(16, 18, VanGoTheme.SURFACE_ALT, VanGoTheme.BORDER, 1);
        detailCard.setLayout(new BorderLayout(0, 12));
        detailCard.setPreferredSize(new Dimension(350, 0));

        JLabel lblDetails = new JLabel("Booking Details");
        lblDetails.setFont(VanGoTheme.h3());
        lblDetails.setForeground(VanGoTheme.NAVY);

        txtBookingDetails = new JTextArea("Select a booking row on the left or search by Reference No. to inspect and confirm booking.");
        txtBookingDetails.setEditable(false);
        txtBookingDetails.setLineWrap(true);
        txtBookingDetails.setWrapStyleWord(true);
        txtBookingDetails.setFont(VanGoTheme.font(12, Font.PLAIN));
        txtBookingDetails.setForeground(VanGoTheme.TEXT_SECOND);
        txtBookingDetails.setBackground(VanGoTheme.SURFACE);
        txtBookingDetails.setBorder(new EmptyBorder(12, 12, 12, 12));

        btnConfirmBooking = VanGoModernUI.createSecondaryButton("Confirm Booking & Issue Ticket");
        btnConfirmBooking.setEnabled(false);
        btnConfirmBooking.addActionListener(e -> {
            String ref = selectedBookingRef();
            if (ref != null) actions.onConfirmBooking(ref);
        });

        btnCancelBooking = VanGoModernUI.createSecondaryButton("Cancel / Reject Booking");
        btnCancelBooking.setEnabled(false);
        btnCancelBooking.addActionListener(e -> {
            String ref = selectedBookingRef();
            if (ref != null) actions.onCancelBooking(ref);
        });

        tableCounter.getSelectionModel().addListSelectionListener(e -> {
            if (e.getValueIsAdjusting()) return;
            String ref = selectedBookingRef();
            VanGoKiosk.Booking b = ref != null ? currentBookings.get(ref) : null;
            if (b == null) {
                btnConfirmBooking.setEnabled(false);
                btnCancelBooking.setEnabled(false);
                return;
            }
            String dest = b.getSchedule() != null ? b.getSchedule().getDestination() : "";
            String stop = (b.getDropOffStop() != null && !b.getDropOffStop().isBlank()) ? b.getDropOffStop() : dest;
            txtBookingDetails.setText(
                    "Ref No: " + b.getReferenceNo() + "\n"
                    + "Passenger: " + b.getPassengerName() + "\n"
                    + "Route: Ormoc City -> " + stop + "\n"
                    + "Seats: " + b.getSelectedSeats() + "\n"
                    + "Total Due: P" + String.format("%.2f", b.getTotalAmount()) + "\n"
                    + "Status: " + b.getStatus()
            );
            boolean confirmed = "CONFIRMED".equalsIgnoreCase(b.getStatus());
            boolean dispatched = b.getSchedule() != null && b.getSchedule().isDispatched();
            btnConfirmBooking.setEnabled(!confirmed && !dispatched);
            btnCancelBooking.setEnabled(!dispatched);
        });

        JPanel actionStack = new JPanel(new GridLayout(2, 1, 0, 8));
        actionStack.setOpaque(false);
        actionStack.add(btnConfirmBooking);
        actionStack.add(btnCancelBooking);

        detailCard.add(lblDetails, BorderLayout.NORTH);
        detailCard.add(new JScrollPane(txtBookingDetails), BorderLayout.CENTER);
        detailCard.add(actionStack, BorderLayout.SOUTH);

        JPanel wrap = new JPanel(new BorderLayout(16, 0));
        wrap.setOpaque(false);
        wrap.add(left, BorderLayout.CENTER);
        wrap.add(detailCard, BorderLayout.EAST);
        return wrap;
    }

    // ==================== TAB 4: REPORTS & STATS ====================

    private JPanel buildReportsStatsTab() {
        cbReportPeriod = new JComboBox<>(new String[]{"This Month", "Today", "All Time"});
        VanGoModernUI.styleComboBox(cbReportPeriod);
        cbReportPeriod.setPreferredSize(new Dimension(160, 38));
        cbReportPeriod.addActionListener(e -> refreshReportsTab());

        cbReportGroupBy = new JComboBox<>(new String[]{"By Destination Route", "By Driver Performance", "By Vehicle / Fleet"});
        VanGoModernUI.styleComboBox(cbReportGroupBy);
        cbReportGroupBy.setPreferredSize(new Dimension(210, 38));
        cbReportGroupBy.addActionListener(e -> refreshReportsTab());

        JButton btnRefresh = VanGoModernUI.createSecondaryButton("Refresh");
        btnRefresh.setPreferredSize(new Dimension(105, 38));
        btnRefresh.addActionListener(e -> refreshReportsTab());

        JPanel leftControls = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        leftControls.setOpaque(false);
        JLabel lblP = new JLabel("Period:");
        lblP.setFont(VanGoTheme.font(13, Font.BOLD));
        lblP.setForeground(VanGoTheme.NAVY);
        JLabel lblG = new JLabel("Group By:");
        lblG.setFont(VanGoTheme.font(13, Font.BOLD));
        lblG.setForeground(VanGoTheme.NAVY);
        leftControls.add(lblP);
        leftControls.add(cbReportPeriod);
        leftControls.add(lblG);
        leftControls.add(cbReportGroupBy);
        leftControls.add(btnRefresh);

        lblReportShowing = new JLabel("Showing: " + LocalDate.now().format(DateTimeFormatter.ofPattern("MMMM yyyy")));
        lblReportShowing.setFont(VanGoTheme.font(13, Font.BOLD));
        lblReportShowing.setForeground(VanGoTheme.ORANGE);

        JPanel topBar = new JPanel(new BorderLayout());
        topBar.setOpaque(false);
        topBar.add(leftControls, BorderLayout.WEST);
        topBar.add(lblReportShowing, BorderLayout.EAST);

        lblRepRevenue = new JLabel("P0.00");
        lblRepDepartures = new JLabel("0");
        lblRepPassengers = new JLabel("0");
        lblRepCancelRate = new JLabel("0% (0/0)");

        JPanel cards = new JPanel(new GridLayout(1, 4, 14, 0));
        cards.setOpaque(false);
        cards.setPreferredSize(new Dimension(0, 96));
        cards.add(kpiCard("CONFIRMED REVENUE", lblRepRevenue, "paid & issued tickets", VanGoTheme.GO));
        cards.add(kpiCard("DISPATCHED TRIPS", lblRepDepartures, "completed departures", VanGoTheme.NAVY));
        cards.add(kpiCard("CONFIRMED PASSENGERS", lblRepPassengers, "total seats sold", VanGoTheme.ORANGE));
        cards.add(kpiCard("CANCELLATION RATE", lblRepCancelRate, "cancelled vs. total", VanGoTheme.DANGER));

        modelReports = readOnlyModel("Destination Route", "Dispatched Trips", "Confirmed Seats", "Cancelled Bookings", "Confirmed Revenue");
        JTable tblRep = styledTable(modelReports);

        JPanel upper = new JPanel(new BorderLayout(0, 12));
        upper.setOpaque(false);
        upper.add(topBar, BorderLayout.NORTH);
        upper.add(cards, BorderLayout.CENTER);

        JPanel wrap = new JPanel(new BorderLayout(0, 14));
        wrap.setOpaque(false);
        wrap.add(upper, BorderLayout.NORTH);
        wrap.add(VanGoModernUI.wrapTable(tblRep), BorderLayout.CENTER);
        return wrap;
    }

    private void refreshReportsTab() {
        if (modelReports == null || cbReportGroupBy == null) return;
        String period = String.valueOf(cbReportPeriod.getSelectedItem());
        String groupBy = String.valueOf(cbReportGroupBy.getSelectedItem());
        lblReportShowing.setText("Showing: " + ("Today".equals(period) ? LocalDate.now().toString()
                : "All Time".equals(period) ? "All Recorded Trips"
                : LocalDate.now().format(DateTimeFormatter.ofPattern("MMMM yyyy"))));

        double confirmedRev = 0.0;
        int dispatchedCount = 0;
        int confirmedSeats = 0;
        int totalBookings = currentBookings.size();
        int unconfirmedOrCancelled = 0;

        for (VanGoKiosk.Schedule s : currentSchedules) {
            if (s.isDispatched()) dispatchedCount++;
        }
        for (VanGoKiosk.Booking b : currentBookings.values()) {
            boolean conf = b.getStatus() != null && (b.getStatus().toUpperCase(Locale.ROOT).startsWith("CONFIRMED") || b.getStatus().toUpperCase(Locale.ROOT).startsWith("PAID"));
            if (conf) {
                confirmedRev += b.getTotalAmount();
                confirmedSeats += b.getSelectedSeats() != null ? b.getSelectedSeats().size() : 0;
            } else {
                unconfirmedOrCancelled++;
            }
        }

        lblRepRevenue.setText("P" + String.format("%.2f", confirmedRev));
        lblRepDepartures.setText(String.valueOf(dispatchedCount));
        lblRepPassengers.setText(String.valueOf(confirmedSeats));
        int pct = totalBookings == 0 ? 0 : Math.round(unconfirmedOrCancelled * 100f / totalBookings);
        lblRepCancelRate.setText(pct + "% (" + unconfirmedOrCancelled + "/" + totalBookings + ")");

        String firstCol = "By Driver Performance".equals(groupBy) ? "Driver"
                : "By Vehicle / Fleet".equals(groupBy) ? "Vehicle / Fleet" : "Destination Route";
        modelReports.setColumnIdentifiers(new Object[]{firstCol, "Dispatched Trips", "Confirmed Seats", "Cancelled Bookings", "Confirmed Revenue"});
        modelReports.setRowCount(0);

        Map<String, int[]> counts = new LinkedHashMap<>();
        Map<String, Double> revMap = new LinkedHashMap<>();

        for (VanGoKiosk.Schedule s : currentSchedules) {
            String key = "By Driver Performance".equals(groupBy) ? actions.formatDriver(s.getVan())
                    : "By Vehicle / Fleet".equals(groupBy) ? actions.formatVan(s.getVan())
                    : "Ormoc City -> " + s.getDestination();
            int[] arr = counts.computeIfAbsent(key, k -> new int[3]);
            if (s.isDispatched()) arr[0]++;
            revMap.putIfAbsent(key, 0.0);
        }

        for (VanGoKiosk.Booking b : currentBookings.values()) {
            VanGoKiosk.Schedule s = b.getSchedule();
            if (s == null) continue;
            String key = "By Driver Performance".equals(groupBy) ? actions.formatDriver(s.getVan())
                    : "By Vehicle / Fleet".equals(groupBy) ? actions.formatVan(s.getVan())
                    : "Ormoc City -> " + s.getDestination();
            int[] arr = counts.computeIfAbsent(key, k -> new int[3]);
            boolean conf = b.getStatus() != null && (b.getStatus().toUpperCase(Locale.ROOT).startsWith("CONFIRMED") || b.getStatus().toUpperCase(Locale.ROOT).startsWith("PAID"));
            if (conf) {
                arr[1] += b.getSelectedSeats() != null ? b.getSelectedSeats().size() : 0;
                revMap.merge(key, b.getTotalAmount(), Double::sum);
            } else {
                arr[2]++;
            }
        }

        counts.forEach((k, arr) -> modelReports.addRow(new Object[]{
                k, arr[0], arr[1], arr[2], "P" + String.format("%.2f", revMap.getOrDefault(k, 0.0))
        }));
    }

    // ==================== REMAINING TABS ====================

    private JPanel buildStopFaresTab() {
        modelStopFares = readOnlyModel("Origin", "Drop-Off Stop", "Fare per Seat (PHP)");
        tableStopFares = styledTable(modelStopFares);
        JPanel side = sideActionCard("Stop Tariff Actions", "Add or update per-stop passenger fares.", "+ Add Stop Fare", "Edit Selected Fare",
                () -> editStopFare(null),
                () -> {
                    int r = tableStopFares.getSelectedRow();
                    if (r >= 0) editStopFare(String.valueOf(modelStopFares.getValueAt(r, 1)));
                });
        return wrapWithSide(tableStopFares, side);
    }

    private void editStopFare(String existingStop) {
        JTextField txtStop = VanGoModernUI.createStyledTextField("");
        JTextField txtFare = VanGoModernUI.createStyledTextField("");
        if (existingStop != null) {
            txtStop.setText(existingStop);
            txtStop.setEditable(false);
            txtFare.setText(String.format("%.2f", currentStopFares.getOrDefault(existingStop, 0.0)));
        }
        JPanel form = new JPanel();
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.add(new JLabel("Drop-Off Stop:")); form.add(txtStop);
        form.add(Box.createRigidArea(new Dimension(0, 8)));
        form.add(new JLabel("Fare (PHP):")); form.add(txtFare);
        if (!KioskDialogs.panelDialog(this, existingStop != null ? "Edit Stop Fare" : "Add Stop Fare", "TARIFF", form, "Save Fare")) return;
        try {
            double val = Double.parseDouble(txtFare.getText().trim());
            if (!txtStop.getText().trim().isEmpty() && val > 0) {
                actions.onSaveStopFare(txtStop.getText().trim(), val);
            }
        } catch (NumberFormatException ignored) {
            KioskDialogs.warn(this, "Invalid Fare", "Enter a valid positive number.");
        }
    }

    private JPanel buildFleetTab() {
        modelFleet = readOnlyModel("ID", "Model", "Plate No", "Capacity", "Assigned Driver");
        tableFleet = styledTable(modelFleet);
        JPanel side = sideActionCard("Fleet Management", "Register vans and assign drivers.", "+ Add Van", "Edit Selected Van",
                () -> editVan(null),
                () -> {
                    int r = tableFleet.getSelectedRow();
                    if (r >= 0) {
                        String id = String.valueOf(modelFleet.getValueAt(r, 0));
                        currentVans.stream().filter(v -> v.getId().equalsIgnoreCase(id)).findFirst().ifPresent(this::editVan);
                    }
                });
        return wrapWithSide(tableFleet, side);
    }

    private void editVan(VanGoKiosk.Van existing) {
        if (currentDrivers.isEmpty()) {
            KioskDialogs.warn(this, "No Drivers", "Add a driver first.");
            return;
        }
        JComboBox<String> cbModel = new JComboBox<>(new String[]{
                VanGoKiosk.MODEL_HIACE_COMMUTER, VanGoKiosk.MODEL_HIACE_DELUXE,
                VanGoKiosk.MODEL_NISSAN_NV350, VanGoKiosk.MODEL_NISSAN_URVAN
        });
        VanGoModernUI.styleComboBox(cbModel);
        JTextField txtPlate = VanGoModernUI.createStyledTextField("");
        JTextField txtCap = VanGoModernUI.createStyledTextField("");
        JComboBox<VanGoKiosk.Driver> cbDrv = new JComboBox<>(currentDrivers.toArray(new VanGoKiosk.Driver[0]));
        VanGoModernUI.styleComboBox(cbDrv);
        if (existing != null) {
            cbModel.setSelectedItem(existing.getModel());
            txtPlate.setText(existing.getPlateNumber());
            txtCap.setText(String.valueOf(existing.getCapacity()));
            if (existing.getDriver() != null) cbDrv.setSelectedItem(existing.getDriver());
        }
        JPanel form = new JPanel();
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.add(new JLabel("Model:")); form.add(cbModel);
        form.add(new JLabel("Plate Number:")); form.add(txtPlate);
        form.add(new JLabel("Capacity:")); form.add(txtCap);
        form.add(new JLabel("Driver:")); form.add(cbDrv);
        if (!KioskDialogs.panelDialog(this, existing != null ? "Edit Van" : "Add Van", "FLEET", form, "Save Van")) return;
        try {
            int cap = Integer.parseInt(txtCap.getText().trim());
            VanGoKiosk.Driver drv = (VanGoKiosk.Driver) cbDrv.getSelectedItem();
            if (!txtPlate.getText().trim().isEmpty() && cap >= 4 && cap <= 30 && drv != null) {
                actions.onSaveVan(existing, String.valueOf(cbModel.getSelectedItem()), txtPlate.getText().trim().toUpperCase(Locale.ROOT), cap, drv);
            }
        } catch (NumberFormatException ignored) {
            KioskDialogs.warn(this, "Invalid Capacity", "Capacity must be a valid integer.");
        }
    }

    private JPanel buildDriversTab() {
        modelDrivers = readOnlyModel("ID", "Full Name", "License No", "Phone");
        tableDrivers = styledTable(modelDrivers);
        JPanel side = sideActionCard("Driver Roster", "Add or update registered terminal drivers.", "+ Add Driver", "Edit Selected Driver",
                () -> editDriver(null),
                () -> {
                    int r = tableDrivers.getSelectedRow();
                    if (r >= 0) {
                        String id = String.valueOf(modelDrivers.getValueAt(r, 0));
                        currentDrivers.stream().filter(d -> d.getId().equalsIgnoreCase(id)).findFirst().ifPresent(this::editDriver);
                    }
                });
        return wrapWithSide(tableDrivers, side);
    }

    private void editDriver(VanGoKiosk.Driver existing) {
        JTextField txtName = VanGoModernUI.createStyledTextField("");
        JTextField txtLic = VanGoModernUI.createStyledTextField("");
        JTextField txtPhone = VanGoModernUI.createStyledTextField("");
        if (existing != null) {
            txtName.setText(existing.getName());
            txtLic.setText(existing.getLicenseNo());
            txtPhone.setText(existing.getPhone());
        }
        JPanel form = new JPanel();
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.add(new JLabel("Full Name:")); form.add(txtName);
        form.add(new JLabel("License No:")); form.add(txtLic);
        form.add(new JLabel("Phone:")); form.add(txtPhone);
        if (!KioskDialogs.panelDialog(this, existing != null ? "Edit Driver" : "Add Driver", "DRIVER", form, "Save Driver")) return;
        if (!txtName.getText().trim().isEmpty() && !txtLic.getText().trim().isEmpty()) {
            actions.onSaveDriver(existing, txtName.getText().trim(), txtLic.getText().trim().toUpperCase(Locale.ROOT), txtPhone.getText().trim());
        }
    }

    private JPanel buildSimpleTableTab(DefaultTableModel model) {
        JPanel p = new JPanel(new BorderLayout());
        p.setOpaque(false);
        p.add(VanGoModernUI.wrapTable(styledTable(model)), BorderLayout.CENTER);
        return p;
    }

    private JPanel buildBottomBar() {
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        bar.setOpaque(false);
        JButton btnLock = VanGoModernUI.createSecondaryButton("Lock Portal");
        btnLock.setPreferredSize(new Dimension(135, 38));
        btnLock.addActionListener(e -> actions.onLockPortal());
        bar.add(btnLock);
        return bar;
    }

    // ==================== REFRESH DATA ====================

    public void refreshData(
            List<VanGoKiosk.Schedule> schedules,
            List<VanGoKiosk.Van> vans,
            List<VanGoKiosk.Driver> drivers,
            Map<String, Double> stopFares,
            VanGoKiosk.DriverQueue queue,
            Map<String, String> queueDates,
            Map<String, VanGoKiosk.Booking> bookings
    ) {
        this.currentSchedules = new ArrayList<>(schedules);
        this.currentVans = new ArrayList<>(vans);
        this.currentDrivers = new ArrayList<>(drivers);
        this.currentStopFares = new LinkedHashMap<>(stopFares);
        this.currentBookings = new LinkedHashMap<>(bookings);

        int activeTrips = 0, ready = 0, boarding = 0;
        for (VanGoKiosk.Schedule s : schedules) {
            if (!s.isDispatched()) {
                activeTrips++;
                if (s.isFull() || s.getDriverDepartureRequested()) ready++;
                if (queue.positionOf(s.getDestination(), s.getVan()) == 1) boarding++;
            }
        }
        lblTripsToday.setText(String.valueOf(activeTrips));
        lblReadyToDispatch.setText(String.valueOf(ready));
        lblBoarding.setText(String.valueOf(boarding));

        modelDispatch.setRowCount(0);
        for (VanGoKiosk.Schedule s : schedules) {
            if (s.isDispatched()) continue;
            int qPos = queue.positionOf(s.getDestination(), s.getVan());
            String st = s.isFull() ? "FULL · READY"
                    : s.getDriverDepartureRequested() ? "PENDING APPROVAL"
                    : qPos == 1 ? "#1 BOARDING NOW"
                    : qPos > 1 ? "STANDBY (#" + qPos + ")" : "UNQUEUED";
            modelDispatch.addRow(new Object[]{
                    s.getId(), s.getDestination(), qPos > 0 ? "#" + qPos : "-",
                    queueDates.getOrDefault(key(s.getDestination(), s.getVan()), ""),
                    s.getBookedCount() + " / " + s.getCapacity(),
                    actions.formatVan(s.getVan()), actions.formatDriver(s.getVan()), st
            });
        }

        modelQueue.setRowCount(0);
        String routeFilter = cbQueueRouteFilter != null ? String.valueOf(cbQueueRouteFilter.getSelectedItem()) : "All Routes (Masterlist)";
        queue.getAllQueues().forEach((dest, q) -> {
            if (!routeFilter.startsWith("All Routes") && !routeFilter.equalsIgnoreCase(dest)) return;
            int idx = 1;
            for (VanGoKiosk.Van v : q) {
                String load = "0 / " + v.getCapacity();
                for (VanGoKiosk.Schedule s : schedules) {
                    if (!s.isDispatched() && s.getDestination().equalsIgnoreCase(dest)
                            && s.getVan() != null && s.getVan().getId().equalsIgnoreCase(v.getId())) {
                        load = s.getBookedCount() + " / " + s.getCapacity();
                        break;
                    }
                }
                modelQueue.addRow(new Object[]{
                        dest, "#" + idx, queueDates.getOrDefault(key(dest, v), ""),
                        v.getModel(), v.getPlateNumber(), actions.formatDriver(v), load,
                        idx == 1 ? "#1 BOARDING NOW" : "STANDBY (#" + idx + " IN LINE)"
                });
                idx++;
            }
        });

        modelSchedules.setRowCount(0);
        for (VanGoKiosk.Schedule s : schedules) {
            int qPos = queue.positionOf(s.getDestination(), s.getVan());
            modelSchedules.addRow(new Object[]{
                    s.getId(), s.getDestination(), qPos > 0 ? "#" + qPos : "Dispatched",
                    queueDates.getOrDefault(key(s.getDestination(), s.getVan()), ""),
                    s.getDepartureTime(), "P" + String.format("%.2f", s.getFare()),
                    actions.formatVan(s.getVan()), actions.formatDriver(s.getVan())
            });
        }

        modelDispatchLog.setRowCount(0);
        for (VanGoKiosk.Schedule s : schedules) {
            if (s.isDispatched()) {
                modelDispatchLog.addRow(new Object[]{
                        s.getId(), s.getDestination(), s.getDepartureTime(),
                        actions.formatVan(s.getVan()), actions.formatDriver(s.getVan()),
                        s.getDispatchedAt(), RouteCorridor.breadcrumb(s.getChosenRoute())
                });
            }
        }

        modelStopFares.setRowCount(0);
        stopFares.forEach((stop, fare) -> modelStopFares.addRow(new Object[]{"Ormoc City", stop, "P" + String.format("%.2f", fare != null ? fare : 0.0)}));

        modelFleet.setRowCount(0);
        vans.forEach(v -> modelFleet.addRow(new Object[]{v.getId(), v.getModel(), v.getPlateNumber(), v.getCapacity(), actions.formatDriver(v)}));

        modelDrivers.setRowCount(0);
        drivers.forEach(d -> modelDrivers.addRow(new Object[]{d.getId(), d.getName(), d.getLicenseNo(), d.getPhone()}));

        refreshBookingCounter();
        refreshReportsTab();
    }

    private void refreshBookingCounter() {
        if (modelCounter == null) return;
        String query = txtLookupRef != null ? txtLookupRef.getText().trim().toLowerCase(Locale.ROOT) : "";
        String mode = cbBookingFilter != null ? String.valueOf(cbBookingFilter.getSelectedItem()) : "Active & Confirmed";
        modelCounter.setRowCount(0);

        for (VanGoKiosk.Booking b : currentBookings.values()) {
            String dest = b.getSchedule() != null ? b.getSchedule().getDestination() : "";
            String stop = (b.getDropOffStop() != null && !b.getDropOffStop().isBlank()) ? b.getDropOffStop() : dest;
            String st = b.getStatus() != null ? b.getStatus().toUpperCase(Locale.ROOT) : "UNCONFIRMED";
            boolean confirmed = st.startsWith("CONFIRMED") || st.startsWith("PAID");

            if ("Confirmed Only".equals(mode) && !confirmed) continue;
            if ("Unconfirmed Only".equals(mode) && confirmed) continue;

            String hay = (b.getReferenceNo() + " " + b.getPassengerName() + " " + dest + " " + stop + " " + st).toLowerCase(Locale.ROOT);
            if (!query.isEmpty() && !hay.contains(query)) continue;

            modelCounter.addRow(new Object[]{
                    b.getReferenceNo(), b.getPassengerName(), stop, b.getSelectedSeats(),
                    "P" + String.format("%.2f", b.getTotalAmount()),
                    confirmed ? "CONFIRMED" : "PENDING BOOKING AT COUNTER"
            });
        }
    }

    private String selectedBookingRef() {
        int r = tableCounter != null ? tableCounter.getSelectedRow() : -1;
        return (r >= 0 && r < modelCounter.getRowCount()) ? String.valueOf(modelCounter.getValueAt(r, 0)) : null;
    }

    private VanGoKiosk.Van findVanByPlate(String plate) {
        return currentVans.stream().filter(v -> plate.equalsIgnoreCase(v.getPlateNumber())).findFirst().orElse(null);
    }

    private JPanel sideActionCard(String title, String subtitle, String primaryLabel, String secondaryLabel, Runnable onPrimary, Runnable onSecondary) {
        JPanel side = VanGoModernUI.createRoundedCard(16, 18, VanGoTheme.SURFACE_ALT, VanGoTheme.BORDER, 1);
        side.setLayout(new BoxLayout(side, BoxLayout.Y_AXIS));
        side.setPreferredSize(new Dimension(290, 0));

        JLabel h = new JLabel(title);
        h.setFont(VanGoTheme.h3());
        h.setForeground(VanGoTheme.NAVY);
        h.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel sub = new JLabel("<html><body style='width:240px;color:#475569;font-size:12px;'>" + subtitle + "</body></html>");
        sub.setAlignmentX(Component.LEFT_ALIGNMENT);

        ClarityButton btn1 = new ClarityButton(primaryLabel, VanGoTheme.ORANGE, Color.WHITE, VanGoTheme.ORANGE, 13);
        btn1.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        btn1.setAlignmentX(Component.LEFT_ALIGNMENT);
        btn1.addActionListener(e -> onPrimary.run());

        ClarityButton btn2 = new ClarityButton(secondaryLabel, VanGoTheme.NAVY, Color.WHITE, VanGoTheme.NAVY, 13);
        btn2.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        btn2.setAlignmentX(Component.LEFT_ALIGNMENT);
        btn2.addActionListener(e -> onSecondary.run());

        side.add(h);
        side.add(Box.createRigidArea(new Dimension(0, 6)));
        side.add(sub);
        side.add(Box.createRigidArea(new Dimension(0, 14)));
        side.add(btn1);
        side.add(Box.createRigidArea(new Dimension(0, 10)));
        side.add(btn2);
        return side;
    }

    private JPanel wrapWithSide(JTable table, JPanel side) {
        JPanel wrap = new JPanel(new BorderLayout(16, 0));
        wrap.setOpaque(false);
        wrap.add(VanGoModernUI.wrapTable(table), BorderLayout.CENTER);
        wrap.add(side, BorderLayout.EAST);
        return wrap;
    }

    private static String key(String dest, VanGoKiosk.Van van) {
        return (dest != null ? dest.trim().toUpperCase(Locale.ROOT) : "") + "|" + (van != null ? van.getId() : "");
    }

    private static DefaultTableModel readOnlyModel(String... cols) {
        return new DefaultTableModel(cols, 0) {
            @Override public boolean isCellEditable(int row, int col) { return false; }
        };
    }

    private static JTable styledTable(DefaultTableModel model) {
        JTable table = new JTable(model);
        VanGoModernUI.styleTable(table);
        return table;
    }

    private static final class StatusBadgeRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
            String text = value != null ? value.toString() : "";
            JLabel pill = new JLabel(text, SwingConstants.CENTER) {
                @Override
                protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(getBackground());
                    g2.fillRoundRect(4, 6, getWidth() - 8, getHeight() - 12, 12, 12);
                    g2.dispose();
                    super.paintComponent(g);
                }
            };
            pill.setOpaque(false);
            pill.setFont(VanGoTheme.font(11, Font.BOLD));
            if (text.contains("BOARDING") || text.contains("READY")) {
                pill.setBackground(VanGoTheme.GO_BG);
                pill.setForeground(VanGoTheme.GO);
                pill.setText("● " + text);
            } else if (text.contains("PENDING")) {
                pill.setBackground(VanGoTheme.WARN_BG);
                pill.setForeground(VanGoTheme.WARN);
            } else {
                pill.setBackground(VanGoModernUI.SLATE_100);
                pill.setForeground(VanGoTheme.TEXT_SECOND);
            }
            return pill;
        }
    }
}