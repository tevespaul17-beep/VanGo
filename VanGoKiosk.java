import java.awt.*;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.geom.RoundRectangle2D;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;
import javafx.embed.swing.JFXPanel;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;

public class VanGoKiosk extends JFrame {

    public enum PortalMode {
        PASSENGER, ADMIN, DRIVER
    }

    private static final String FILL_AND_DEPART_MODE = "Fill-and-Depart (No Fixed Time)";
    private static final double MIN_EARLY_LOAD_RATIO = 0.70;
    private static final int AUTO_SYNC_INTERVAL_MS = 3000;

    public static final String MODEL_HIACE_DELUXE = "TOYOTA COMMUTER DELUXE";
    public static final String MODEL_HIACE_COMMUTER = "TOYOTA HIACE COMMUTER";
    public static final String MODEL_NISSAN_NV350 = "NISSAN NV350";
    public static final String MODEL_NISSAN_URVAN = "NISSAN URVAN";

    private final PortalMode portalMode;

    private final List<Driver> drivers = new ArrayList<>();
    private final List<Van> vans = new ArrayList<>();
    private final List<Schedule> schedules = new ArrayList<>();
    private final Map<String, Double> stopFares = new LinkedHashMap<>();
    private final Map<String, Booking> bookingDatabase = new LinkedHashMap<>();
    private final DriverQueue driverQueue = new DriverQueue();
    private final Map<String, String> queueDates = new HashMap<>();

    // Passenger booking flow state
    private Schedule selectedSchedule;
    private String selectedPassengerRoute = "";
    private String selectedPassengerStop = "";
    private double selectedStopFare = 0.0;
    private List<Integer> currentSelectedSeats = new ArrayList<>();
    private String generatedReferenceNumber = "";
    private String activeMapDestination = "";
    private String selectedWaypoint = "";
    private Driver loggedInDriver;

    private CardLayout cardLayout;
    private JPanel mainContainer;
    private javax.swing.Timer autoSyncTimer;
    private boolean resetInProgress = false;

    // Welcome & Route/Map UI
    private JLabel lblWelcomeRoutes, lblWelcomeBoarding, lblWelcomeSeats;
    private JComboBox<String> cbRouteFilter;
    private JPanel leftCol;
    private ClarityButton btnToggleSidebar;
    private ClarityButton btnShowTripListOnMap;
    private int lastSidebarWidth = 500;
    private JPanel scheduleListSidebar;
    private JScrollPane scheduleListScroll;
    private JSplitPane scheduleSplitPane;
    private JLabel lblBreadcrumb;
    private RegionalMapCanvas regionalMapCanvas;
    private SeatMapPanel seatMapPanel;

    // Step 3 Summary UI
    private JLabel lblSumRef, lblSumDest, lblSumCorridor, lblSumTime, lblSumVan, lblSumDriver, lblSumSeats, lblSumTotal;

    // Full-window Admin Login UI
    private JPasswordField txtAdminPassword;
    private JLabel lblAdminLoginError;

    // Driver Login UI
    private JComboBox<Driver> cbDriverLogin;

    // Admin UI
    private JPanel tabBar;
    private CardLayout tabLayout;
    private JPanel tabPanel;
    private final Map<String, ClarityButton> tabButtons = new LinkedHashMap<>();
    private JLabel kpiTrips, kpiReady, kpiBoarding;
    private DefaultTableModel modelSchedules, modelVans, modelDrivers, modelQueue, modelDispatch, modelDispatchLog, modelStopFares, modelCounter, modelReports;
    private JTable tableSchedules, tableVans, tableDrivers, tableQueue, tableDispatch, tableDispatchLog, tableStopFares, tableCounter, tableReports;
    private JTextArea txtBookingDetails;
    private JTextField txtLookupRef;
    private JComboBox<String> cbCounterStatusFilter, cbAdminQueueFilter, cbReportPeriod, cbReportGroupBy;
    private JLabel lblReportShowing, lblReportRevenue, lblReportDispatched, lblReportPassengers, lblReportCancelRate;
    private ClarityButton btnConfirmIssue, btnCancelReject;

    // Driver Console UI
    private JLabel lblDrvVehicle, lblDrvMeta, lblDrvQueueStatus, lblDrvQueueTitle;
    private JComboBox<String> cbDrvQueueDest;
    private JPanel driverTripsPanel;
    private DefaultTableModel modelDrvRouteQueue;

    public VanGoKiosk() {
        this(PortalMode.PASSENGER);
    }

    public VanGoKiosk(PortalMode mode) {
        this.portalMode = mode != null ? mode : PortalMode.PASSENGER;
        syncQuietly();
        buildFrame();
        startAutoSync();
        applyPortalMode(this.portalMode);
    }

    @Override
    public void dispose() {
        if (autoSyncTimer != null) {
            autoSyncTimer.stop();
        }
        if (regionalMapCanvas != null) {
            regionalMapCanvas.disposeMap();
        }
        super.dispose();
    }

    private void startAutoSync() {
        autoSyncTimer = new javax.swing.Timer(AUTO_SYNC_INTERVAL_MS, e -> {
            if (resetInProgress || !isDisplayable() || !isShowing() || hasOpenModal()) {
                return;
            }
            if (txtLookupRef != null && txtLookupRef.isFocusOwner()) {
                return;
            }
            String selectedRef = getSelectedCounterRef();
            syncQuietly();
            refreshWelcomeMetrics();
            refreshAdminTables(selectedRef);
            if (loggedInDriver != null) {
                Driver fresh = findDriverById(loggedInDriver.getId());
                if (fresh != null) {
                    loggedInDriver = fresh;
                    refreshDriverRouteQueue();
                }
            }
        });
        autoSyncTimer.start();
    }

    private boolean hasOpenModal() {
        for (Window w : Window.getWindows()) {
            if (w instanceof JDialog d && d.isShowing() && d.isModal()) {
                return true;
            }
        }
        return false;
    }

    private void syncQuietly() {
        if (DatabaseManager.hasExistingData()) {
            DatabaseManager.loadAll(drivers, vans, stopFares, schedules, driverQueue, queueDates, bookingDatabase);
            refreshDriverLoginCombo();
        }
        for (Schedule s : schedules) {
            if (s.getChosenRoute() == null || s.getChosenRoute().isEmpty()
                    || "Sogod (So. Leyte)".equalsIgnoreCase(s.getDestination())
                    || "Sogod".equalsIgnoreCase(s.getDestination())) {
                s.setChosenRoute(RouteCorridor.getCanonicalRoute(s.getDestination()));
            }
        }
        for (Booking b : bookingDatabase.values()) {
            b.setStatus(normalizeBookingStatus(b.getStatus()));
        }
    }

    private void persistState() {
        DatabaseManager.saveAll(drivers, vans, stopFares, schedules, driverQueue, queueDates, bookingDatabase);
    }

    private void applyPortalMode(PortalMode mode) {
        switch (mode) {
            case ADMIN -> {
                setTitle("VanGO — Administrator Operations Portal");
                syncQuietly();
                resetAdminLoginForm();
                cardLayout.show(mainContainer, "ADMIN_LOGIN");
                SwingUtilities.invokeLater(() -> {
                    if (txtAdminPassword != null) {
                        txtAdminPassword.requestFocusInWindow();
                    }
                });
            }
            case DRIVER -> {
                setTitle("VanGO — Driver Queue & Trip Console");
                syncQuietly();
                openDriverLogin();
            }
            default -> {
                setTitle("VanGO — Terminal Wayfinding & Dispatch Kiosk");
                refreshWelcomeMetrics();
                cardLayout.show(mainContainer, "WELCOME");
            }
        }
    }

    private void lockAdminPortal() {
        resetAdminLoginForm();
        if (portalMode == PortalMode.ADMIN) {
            cardLayout.show(mainContainer, "ADMIN_LOGIN");
            SwingUtilities.invokeLater(() -> {
                if (txtAdminPassword != null) {
                    txtAdminPassword.requestFocusInWindow();
                }
            });
        } else {
            cardLayout.show(mainContainer, "PORTAL_LANDING");
        }
    }

    private void resetAdminLoginForm() {
        if (txtAdminPassword != null) {
            txtAdminPassword.setText("");
        }
        if (lblAdminLoginError != null) {
            lblAdminLoginError.setText(" ");
        }
    }

    private void buildFrame() {
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                if (autoSyncTimer != null) {
                    autoSyncTimer.stop();
                }
            }
        });
        setSize(1366, 920);
        setMinimumSize(new Dimension(1080, 780));
        setLocationRelativeTo(null);
        getContentPane().setBackground(VanGoTheme.BG);

        seatMapPanel = new SeatMapPanel(new SeatMapPanel.Callbacks() {
            @Override
            public void onBackToRoutes() {
                openScheduleView(false);
            }

            @Override
            public void onNextInQueue() {
                syncQuietly();
                Schedule next = findNextInQueueSchedule(selectedSchedule);
                if (next != null) {
                    selectedSchedule = next;
                    if (!selectedPassengerStop.isBlank()) {
                        selectedStopFare = getFareForStop(selectedPassengerStop);
                    }
                    seatMapPanel.loadSchedule(selectedSchedule, selectedPassengerStop, selectedStopFare);
                }
            }

            @Override
            public void onProceedToSummary(List<Integer> seats) {
                currentSelectedSeats = new ArrayList<>(seats);
                populateSummary();
                cardLayout.show(mainContainer, "SUMMARY");
            }

            @Override
            public String formatVanLabel(Van v) {
                return vanText(v);
            }

            @Override
            public int getQueuePosition(Schedule s) {
                return s != null ? driverQueue.positionOf(s.getDestination(), s.getVan()) : -1;
            }

            @Override
            public String getNextQueueLabel(Schedule s) {
                Schedule next = findNextInQueueSchedule(s);
                if (next == null || next.getVan() == null) {
                    return "No Next Van in Queue";
                }
                int pos = driverQueue.positionOf(next.getDestination(), next.getVan());
                return "Next in Queue (" + (pos > 0 ? "Queue #" + pos : "Next Van") + ")";
            }

            @Override
            public boolean hasNextInQueue(Schedule s) {
                return findNextInQueueSchedule(s) != null;
            }

            @Override
            public double getUnitFare(Schedule s, String stop) {
                double f = getFareForStop(stop);
                return f > 0 ? f : (s != null ? s.getFare() : 0.0);
            }
        });

        cardLayout = new CardLayout();
        mainContainer = new JPanel(cardLayout);
        mainContainer.setBackground(VanGoTheme.BG);

        mainContainer.add(buildWelcomeView(), "WELCOME");
        mainContainer.add(buildScheduleView(), "SCHEDULE");
        mainContainer.add(wrapWithHeader("Step 2 of 3", "Interactive Seat Map", true, seatMapPanel), "SEATS");
        mainContainer.add(buildSummaryView(), "SUMMARY");
        mainContainer.add(buildPortalLandingView(), "PORTAL_LANDING");
        mainContainer.add(buildAdminLoginView(), "ADMIN_LOGIN");
        mainContainer.add(buildDriverLoginView(), "DRIVER_LOGIN");
        mainContainer.add(buildAdminDashboardView(), "ADMIN_DASHBOARD");
        mainContainer.add(buildDriverDashboardView(), "DRIVER_DASHBOARD");

        add(mainContainer);
        cardLayout.show(mainContainer, "WELCOME");
    }

    private JPanel wrapWithHeader(String step, String title, boolean homeBtn, JComponent body) {
        JPanel p = new JPanel(new BorderLayout());
        p.setBackground(VanGoTheme.BG);
        p.add(createHeader(step, title, homeBtn, null), BorderLayout.NORTH);
        p.add(body, BorderLayout.CENTER);
        return p;
    }

    private JPanel createHeader(String eyebrow, String titleText, boolean showHome, JComponent rightComponent) {
        JPanel header = new JPanel(new BorderLayout(14, 0));
        header.setBackground(VanGoTheme.SURFACE);
        header.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, VanGoTheme.BORDER),
                new EmptyBorder(12, 22, 12, 22)
        ));

        VanGoLogoPanel logo = new VanGoLogoPanel(true);
        logo.setOpaque(false);
        logo.setPreferredSize(new Dimension(150, 48));

        JPanel titles = new JPanel();
        titles.setLayout(new BoxLayout(titles, BoxLayout.Y_AXIS));
        titles.setOpaque(false);

        JLabel lblEye = new JLabel(eyebrow.toUpperCase(Locale.ROOT));
        lblEye.setFont(VanGoTheme.font(11, Font.BOLD));
        lblEye.setForeground(VanGoTheme.ORANGE);

        JLabel lblTitle = new JLabel(titleText);
        lblTitle.setFont(VanGoTheme.font(20, Font.BOLD));
        lblTitle.setForeground(VanGoTheme.NAVY);

        titles.add(lblEye);
        titles.add(Box.createRigidArea(new Dimension(0, 2)));
        titles.add(lblTitle);

        JPanel sep = new JPanel();
        sep.setBackground(VanGoTheme.BORDER);
        sep.setPreferredSize(new Dimension(1, 38));

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 14, 0));
        left.setOpaque(false);
        left.add(logo);
        left.add(sep);
        left.add(titles);

        header.add(left, BorderLayout.CENTER);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        right.setOpaque(false);
        if (rightComponent != null) {
            right.add(rightComponent);
        }
        if (showHome) {
            ClarityButton btnHome = new ClarityButton("Start Over", VanGoTheme.SURFACE, VanGoTheme.NAVY, VanGoTheme.BORDER, 13);
            btnHome.setPreferredSize(new Dimension(136, 40));
            btnHome.addActionListener(e -> {
                resetPassengerFlow();
                syncQuietly();
                refreshWelcomeMetrics();
                cardLayout.show(mainContainer, "WELCOME");
            });
            right.add(btnHome);
        }
        if (right.getComponentCount() > 0) {
            header.add(right, BorderLayout.EAST);
        }
        return header;
    }

    private void resetPassengerFlow() {
        selectedSchedule = null;
        selectedPassengerRoute = "";
        selectedPassengerStop = "";
        selectedStopFare = 0.0;
        generatedReferenceNumber = "";
        currentSelectedSeats.clear();
    }

    // ==================== WELCOME & STEP 1 ====================
    private JPanel buildWelcomeView() {
        JPanel root = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setPaint(new GradientPaint(0, 0, VanGoTheme.BG, 0, getHeight(), new Color(0xEEF2F6)));
                g2.fillRect(0, 0, getWidth(), getHeight());
                g2.dispose();
            }
        };

        JPanel top = new JPanel(new BorderLayout());
        top.setBackground(VanGoTheme.SURFACE);
        top.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, VanGoTheme.BORDER),
                new EmptyBorder(14, 36, 14, 36)
        ));
        JLabel left = new JLabel("●  VANGO EXPRESS TERMINAL");
        left.setFont(VanGoTheme.font(17, Font.BOLD));
        left.setForeground(VanGoTheme.NAVY);
        JLabel right = new JLabel(LocalDate.now().format(DateTimeFormatter.ofPattern("EEE, MMM dd, yyyy")).toUpperCase(Locale.ROOT));
        right.setFont(VanGoTheme.font(17, Font.BOLD));
        right.setForeground(VanGoTheme.TEXT_SECOND);
        top.add(left, BorderLayout.WEST);
        top.add(right, BorderLayout.EAST);

        JPanel hero = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(VanGoTheme.SURFACE);
                g2.fill(new RoundRectangle2D.Float(0, 0, getWidth() - 1, getHeight() - 2, 28, 28));
                g2.setColor(VanGoTheme.ORANGE);
                g2.fill(new RoundRectangle2D.Float(getWidth() / 2f - 60, 0, 120, 6, 6, 6));
                g2.setColor(VanGoTheme.BORDER);
                g2.draw(new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 2f, getHeight() - 3f, 28, 28));
                g2.dispose();
            }
        };
        hero.setOpaque(false);
        hero.setLayout(new BoxLayout(hero, BoxLayout.Y_AXIS));
        hero.setBorder(new EmptyBorder(36, 56, 44, 56));
        hero.setPreferredSize(new Dimension(1040, 600));
        hero.setMaximumSize(new Dimension(1080, 700));

        VanGoLogoPanel logo = new VanGoLogoPanel(46, true);
        logo.setPreferredSize(new Dimension(640, 240));
        logo.setMaximumSize(new Dimension(640, 240));
        logo.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel title = new JLabel("Self-Service Ticket Kiosk");
        title.setFont(VanGoTheme.font(50, Font.BOLD));
        title.setForeground(VanGoTheme.NAVY);
        title.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel sub = new JLabel("Browse queued vans, pick your drop-off stop and seat, and print your boarding pass.");
        sub.setFont(VanGoTheme.font(20, Font.PLAIN));
        sub.setForeground(VanGoTheme.TEXT_SECOND);
        sub.setAlignmentX(Component.CENTER_ALIGNMENT);

        ClarityButton btnStart = new ClarityButton("START BOOKING", VanGoTheme.ORANGE, Color.WHITE, VanGoTheme.ORANGE, 24);
        btnStart.setPreferredSize(new Dimension(460, 72));
        btnStart.setMaximumSize(new Dimension(460, 72));
        btnStart.setAlignmentX(Component.CENTER_ALIGNMENT);
        btnStart.addActionListener(e -> openScheduleView(true));

        hero.add(Box.createVerticalGlue());
        hero.add(Box.createRigidArea(new Dimension(0, 64)));
        hero.add(logo);
        hero.add(Box.createRigidArea(new Dimension(0, 12)));
        hero.add(title);
        hero.add(Box.createRigidArea(new Dimension(0, 8)));
        hero.add(sub);
        hero.add(Box.createRigidArea(new Dimension(0, 24)));
        hero.add(btnStart);
        hero.add(Box.createRigidArea(new Dimension(0, 8)));

        lblWelcomeRoutes = new JLabel("0 Routes");
        lblWelcomeBoarding = new JLabel("0 Vans");
        lblWelcomeSeats = new JLabel("0 Seats");

        lblWelcomeRoutes.setFont(VanGoTheme.font(26, Font.BOLD));
        lblWelcomeBoarding.setFont(VanGoTheme.font(26, Font.BOLD));
        lblWelcomeSeats.setFont(VanGoTheme.font(26, Font.BOLD));

        JPanel metrics = new JPanel(new GridLayout(1, 3, 20, 0));
        metrics.setOpaque(false);
        metrics.setPreferredSize(new Dimension(1040, 116));
        metrics.setMaximumSize(new Dimension(1080, 124));
        metrics.add(statCard("ACTIVE CORRIDORS", lblWelcomeRoutes, "Live database routes", VanGoTheme.NAVY));
        metrics.add(statCard("BOARDING NOW (#1)", lblWelcomeBoarding, "Immediate queue loading", VanGoTheme.GO));
        metrics.add(statCard("AVAILABLE SEATS", lblWelcomeSeats, "Real-time seat inventory", VanGoTheme.ORANGE));

        JPanel col = new JPanel();
        col.setLayout(new BoxLayout(col, BoxLayout.Y_AXIS));
        col.setOpaque(false);
        col.add(hero);
        col.add(Box.createRigidArea(new Dimension(0, 18)));
        col.add(metrics);

        JPanel center = new JPanel(new GridBagLayout());
        center.setOpaque(false);
        center.add(col);

        root.add(top, BorderLayout.NORTH);
        root.add(center, BorderLayout.CENTER);
        refreshWelcomeMetrics();
        return root;
    }

    private void refreshWelcomeMetrics() {
        Set<String> activeDests = new HashSet<>();
        int boardingVans = 0, openSeats = 0;
        for (Schedule s : schedules) {
            if (!s.isDispatched()) {
                if (s.getDestination() != null) {
                    activeDests.add(s.getDestination().trim().toUpperCase(Locale.ROOT));
                }
                if (driverQueue.positionOf(s.getDestination(), s.getVan()) == 1) {
                    boardingVans++;
                    openSeats += Math.max(0, s.getCapacity() - s.getBookedCount());
                }
            }
        }
        if (lblWelcomeRoutes != null) {
            lblWelcomeRoutes.setText(activeDests.size() + " Route(s)");
        }
        if (lblWelcomeBoarding != null) {
            lblWelcomeBoarding.setText(boardingVans + " Van(s)");
        }
        if (lblWelcomeSeats != null) {
            lblWelcomeSeats.setText(openSeats + " Seat(s)");
        }
    }

    private JPanel buildScheduleView() {
        btnToggleSidebar = new ClarityButton("Hide Van List", VanGoTheme.NAVY, Color.WHITE, VanGoTheme.NAVY, 12);
        btnToggleSidebar.setPreferredSize(new Dimension(148, 38));

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(VanGoTheme.BG);
        root.add(createHeader("Step 1 of 3", "Queued Vans & Live Route Map", true, btnToggleSidebar), BorderLayout.NORTH);

        leftCol = new JPanel(new BorderLayout(0, 10));
        leftCol.setOpaque(false);
        leftCol.setMinimumSize(new Dimension(360, 0));
        leftCol.setPreferredSize(new Dimension(500, 0));

        JPanel filterBar = VanGoModernUI.createRoundedCard(14, 12);
        filterBar.setLayout(new BorderLayout(10, 0));
        JLabel lblFilter = new JLabel("Destination Route:");
        lblFilter.setFont(VanGoTheme.font(16, Font.BOLD));
        lblFilter.setForeground(VanGoTheme.NAVY);

        cbRouteFilter = new JComboBox<>(new String[]{"All Routes"});
        VanGoModernUI.styleComboBox(cbRouteFilter);
        cbRouteFilter.addActionListener(e -> {
            String picked = (String) cbRouteFilter.getSelectedItem();
            if (picked == null || "All Routes".equalsIgnoreCase(picked)) {
                selectedPassengerRoute = "";
            } else {
                selectedPassengerRoute = picked;
                selectedWaypoint = picked;
                activeMapDestination = picked;
                updateMap(picked, picked);
            }
            renderScheduleCards();
        });
        filterBar.add(lblFilter, BorderLayout.WEST);
        filterBar.add(cbRouteFilter, BorderLayout.CENTER);

        scheduleListSidebar = new JPanel();
        scheduleListSidebar.setLayout(new BoxLayout(scheduleListSidebar, BoxLayout.Y_AXIS));
        scheduleListSidebar.setOpaque(false);

        scheduleListScroll = new JScrollPane(scheduleListSidebar);
        scheduleListScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scheduleListScroll.setBorder(null);
        scheduleListScroll.getViewport().setBackground(VanGoTheme.BG);
        scheduleListScroll.getVerticalScrollBar().setUnitIncrement(16);
        scheduleListScroll.getViewport().addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                if (leftCol != null && leftCol.isVisible()) {
                    renderScheduleCards();
                }
            }
        });

        leftCol.add(filterBar, BorderLayout.NORTH);
        leftCol.add(scheduleListScroll, BorderLayout.CENTER);

        JPanel mapCard = VanGoModernUI.createRoundedCard(20, 22);
        mapCard.setLayout(new BorderLayout(0, 8));

        JLabel lblMap = new JLabel("Live Route Map");
        lblMap.setFont(VanGoTheme.h3());
        lblMap.setForeground(VanGoTheme.NAVY);
        lblBreadcrumb = new JLabel(" ");
        lblBreadcrumb.setFont(VanGoTheme.font(12, Font.BOLD));
        lblBreadcrumb.setForeground(VanGoTheme.ORANGE);

        JPanel mapTitles = new JPanel();
        mapTitles.setLayout(new BoxLayout(mapTitles, BoxLayout.Y_AXIS));
        mapTitles.setOpaque(false);
        mapTitles.add(lblMap);
        mapTitles.add(Box.createRigidArea(new Dimension(0, 3)));
        mapTitles.add(lblBreadcrumb);

        btnShowTripListOnMap = new ClarityButton("Trip List", VanGoTheme.ORANGE, Color.WHITE, VanGoTheme.ORANGE, 12);
        btnShowTripListOnMap.setPreferredSize(new Dimension(132, 36));
        btnShowTripListOnMap.setVisible(false);
        btnShowTripListOnMap.addActionListener(e -> showTripList());

        JPanel mapTopBar = new JPanel(new BorderLayout(10, 0));
        mapTopBar.setOpaque(false);
        mapTopBar.add(mapTitles, BorderLayout.CENTER);
        mapTopBar.add(btnShowTripListOnMap, BorderLayout.EAST);

        regionalMapCanvas = new RegionalMapCanvas(pickedDest -> {
            selectedPassengerRoute = pickedDest;
            activeMapDestination = pickedDest;
            selectedWaypoint = pickedDest;
            refreshRouteDropdown(false);
            renderScheduleCards();
            updateMap(pickedDest, pickedDest);
        });

        mapCard.add(mapTopBar, BorderLayout.NORTH);
        mapCard.add(regionalMapCanvas, BorderLayout.CENTER);

        scheduleSplitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftCol, mapCard);
        scheduleSplitPane.setResizeWeight(0.42);
        scheduleSplitPane.setDividerSize(6);
        scheduleSplitPane.setContinuousLayout(true);
        scheduleSplitPane.setOneTouchExpandable(false);
        scheduleSplitPane.setBorder(null);
        scheduleSplitPane.setOpaque(false);

        btnToggleSidebar.addActionListener(e -> toggleVanSidebar());

        scheduleSplitPane.addPropertyChangeListener(JSplitPane.DIVIDER_LOCATION_PROPERTY, evt -> {
            if (leftCol != null && leftCol.isVisible()) {
                renderScheduleCards();
            }
            if (regionalMapCanvas != null) {
                regionalMapCanvas.refreshMapLayout();
            }
        });

        mapCard.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                if (regionalMapCanvas != null) {
                    regionalMapCanvas.refreshMapLayout();
                }
            }
        });

        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.setBorder(new EmptyBorder(16, 20, 16, 20));
        wrapper.setOpaque(false);
        wrapper.add(scheduleSplitPane, BorderLayout.CENTER);
        root.add(wrapper, BorderLayout.CENTER);

        SwingUtilities.invokeLater(() -> {
            if (scheduleSplitPane != null) {
                scheduleSplitPane.setDividerLocation(0.42);
            }
            if (regionalMapCanvas != null) {
                regionalMapCanvas.refreshMapLayout();
            }
        });
        return root;
    }

    private void showTripList() {
        if (leftCol == null || scheduleSplitPane == null) {
            return;
        }
        int restoreW = Math.max(420, lastSidebarWidth);
        leftCol.setVisible(true);
        leftCol.setMinimumSize(new Dimension(360, 0));
        leftCol.setPreferredSize(new Dimension(restoreW, 0));
        if (btnToggleSidebar != null) {
            btnToggleSidebar.setText("Hide Van List");
        }
        if (btnShowTripListOnMap != null) {
            btnShowTripListOnMap.setVisible(false);
        }
        scheduleSplitPane.setDividerSize(6);
        scheduleSplitPane.resetToPreferredSizes();
        scheduleSplitPane.setDividerLocation(restoreW);
        renderScheduleCards();
        if (scheduleSplitPane.getParent() != null) {
            scheduleSplitPane.getParent().revalidate();
            scheduleSplitPane.getParent().repaint();
        }
        if (regionalMapCanvas != null) {
            regionalMapCanvas.refreshMapLayout();
        }
    }

    private void toggleVanSidebar() {
        if (leftCol == null || scheduleSplitPane == null || btnToggleSidebar == null) {
            return;
        }
        if (!leftCol.isVisible()) {
            showTripList();
            return;
        }
        if (leftCol.getWidth() > 140) {
            lastSidebarWidth = leftCol.getWidth();
        }
        leftCol.setVisible(false);
        leftCol.setMinimumSize(new Dimension(0, 0));
        leftCol.setPreferredSize(new Dimension(0, 0));
        btnToggleSidebar.setText("Show Van List");
        if (btnShowTripListOnMap != null) {
            btnShowTripListOnMap.setVisible(true);
        }
        scheduleSplitPane.setDividerSize(0);
        scheduleSplitPane.setDividerLocation(0);
        if (scheduleSplitPane.getParent() != null) {
            scheduleSplitPane.getParent().revalidate();
            scheduleSplitPane.getParent().repaint();
        }
        if (regionalMapCanvas != null) {
            regionalMapCanvas.refreshMapLayout();
        }
    }

    private void openScheduleView(boolean resetToAll) {
        syncQuietly();
        refreshRouteDropdown(resetToAll);
        renderScheduleCards();
        cardLayout.show(mainContainer, "SCHEDULE");
        if (regionalMapCanvas != null) {
            SwingUtilities.invokeLater(() -> {
                updateMap(selectedPassengerRoute, selectedWaypoint);
                regionalMapCanvas.refreshMapLayout();
            });
        }
    }

    private void refreshRouteDropdown(boolean resetToAll) {
        if (cbRouteFilter == null) {
            return;
        }
        List<String> routes = new ArrayList<>();
        for (Schedule s : schedules) {
            if (!s.isDispatched() && s.getDestination() != null && !s.getDestination().isBlank()) {
                if (routes.stream().noneMatch(r -> r.equalsIgnoreCase(s.getDestination().trim()))) {
                    routes.add(s.getDestination().trim());
                }
            }
        }
        for (String known : RouteCorridor.getKnownDestinations()) {
            if (routes.stream().noneMatch(r -> r.equalsIgnoreCase(known))) {
                routes.add(known);
            }
        }

        DefaultComboBoxModel<String> model = new DefaultComboBoxModel<>();
        model.addElement("All Routes");
        routes.forEach(model::addElement);
        cbRouteFilter.setModel(model);

        if (resetToAll || selectedPassengerRoute.isBlank()
                || routes.stream().noneMatch(r -> r.equalsIgnoreCase(selectedPassengerRoute))) {
            selectedPassengerRoute = "";
            cbRouteFilter.setSelectedIndex(0);
        } else {
            for (int i = 1; i < model.getSize(); i++) {
                if (model.getElementAt(i).equalsIgnoreCase(selectedPassengerRoute)) {
                    cbRouteFilter.setSelectedIndex(i);
                    break;
                }
            }
        }
    }

    private void renderScheduleCards() {
    if (scheduleListSidebar == null) {
        return;
    }
    scheduleListSidebar.removeAll();
    List<Schedule> visible = new ArrayList<>();
    boolean specificRouteSelected = !selectedPassengerRoute.isBlank();

    for (Schedule s : schedules) {
        if (s.isDispatched()) {
            continue;
        }
        int qPos = driverQueue.positionOf(s.getDestination(), s.getVan());
        if (qPos <= 0) {
            continue;
        }
        if (specificRouteSelected
                && (s.getDestination() == null || !s.getDestination().equalsIgnoreCase(selectedPassengerRoute.trim()))) {
            continue;
        }
        if (!specificRouteSelected && qPos > 1) {
            continue;
        }
        visible.add(s);
    }

    visible.sort((a, b) -> {
        int dc = a.getDestination().compareToIgnoreCase(b.getDestination());
        if (dc != 0) {
            return dc;
        }
        int pa = driverQueue.positionOf(a.getDestination(), a.getVan());
        int pb = driverQueue.positionOf(b.getDestination(), b.getVan());
        return Integer.compare(pa, pb);
    });

    int viewW = (scheduleListScroll != null && scheduleListScroll.getViewport().getWidth() > 0)
            ? scheduleListScroll.getViewport().getWidth()
            : (scheduleListSidebar.getWidth() > 0 ? scheduleListSidebar.getWidth() : 460);
    int cardW = Math.max(260, viewW - 8);
    int wrapPx = Math.max(180, cardW - 64);

    if (visible.isEmpty()) {
        JLabel empty = new JLabel("No vans currently queued for " + (selectedPassengerRoute.isBlank() ? "this route" : selectedPassengerRoute) + ".");
        empty.setFont(VanGoTheme.body());
        empty.setForeground(VanGoTheme.TEXT_SECOND);
        ClarityButton btnAll = new ClarityButton("Show All Routes", VanGoTheme.ORANGE, Color.WHITE, VanGoTheme.ORANGE, 13);
        btnAll.setMaximumSize(new Dimension(220, 40));
        btnAll.addActionListener(e -> openScheduleView(true));
        scheduleListSidebar.add(empty);
        scheduleListSidebar.add(Box.createRigidArea(new Dimension(0, 10)));
        scheduleListSidebar.add(btnAll);
        scheduleListSidebar.revalidate();
        scheduleListSidebar.repaint();
        return;
    }

    for (Schedule s : visible) {
        List<String> corridor = RouteCorridor.getCanonicalRoute(s.getDestination());
        s.setChosenRoute(corridor);

        int qPos = driverQueue.positionOf(s.getDestination(), s.getVan());
        int qTotal = driverQueue.size(s.getDestination());
        boolean isLeader = (qPos == 1);
        boolean activeHighlight = isLeader && !activeMapDestination.isEmpty() && activeMapDestination.equalsIgnoreCase(s.getDestination());

        List<String> stops = getStopsFor(s);
        String defaultStop = stops.contains(s.getDestination()) ? s.getDestination() : stops.get(stops.size() - 1);

        JPanel card = VanGoModernUI.createRoundedCard(
                16, 16,
                isLeader ? VanGoTheme.SURFACE : VanGoTheme.SURFACE_ALT,
                activeHighlight ? VanGoTheme.ORANGE : VanGoTheme.BORDER,
                activeHighlight ? 2 : 1
        );
        card.setLayout(new BorderLayout(0, 8));

        JLabel lblDest = new JLabel(s.getDestination() + (isLeader ? " · #1 BOARDING" : " · #" + qPos + "/" + qTotal + " STANDBY"));
        lblDest.setFont(VanGoTheme.font(17, Font.BOLD));
        lblDest.setForeground(isLeader ? VanGoTheme.NAVY : VanGoTheme.TEXT_SECOND);

        JLabel lblFare = new JLabel("₱" + String.format("%.2f", getFareForStop(defaultStop)));
        lblFare.setFont(VanGoTheme.font(20, Font.BOLD));
        lblFare.setForeground(isLeader ? VanGoTheme.ORANGE : VanGoTheme.TEXT_SECOND);

        JPanel head = new JPanel(new BorderLayout(8, 0));
        head.setOpaque(false);
        head.add(lblDest, BorderLayout.CENTER);
        head.add(lblFare, BorderLayout.EAST);

        JPanel body = new JPanel();
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.setOpaque(false);
        addMiniRow(body, "Queue Date", getQueueDate(s.getDestination(), s.getVan()));
        addMiniRow(body, "Vehicle", vanText(s.getVan()));
        addMiniRow(body, "Driver", driverText(s.getVan()));
        addMiniRow(body, "Load", s.getBookedCount() + " / " + s.getCapacity() + " seats");

        JTextArea txtCorr = new JTextArea("Corridor: " + RouteCorridor.breadcrumb(corridor));
        txtCorr.setEditable(false);
        txtCorr.setFocusable(false);
        txtCorr.setLineWrap(true);
        txtCorr.setWrapStyleWord(true);
        txtCorr.setOpaque(false);
        txtCorr.setFont(VanGoTheme.font(14, Font.BOLD));
        txtCorr.setForeground(VanGoTheme.ORANGE);
        txtCorr.setBorder(new EmptyBorder(4, 0, 6, 0));
        txtCorr.setAlignmentX(Component.LEFT_ALIGNMENT);
        txtCorr.setSize(new Dimension(wrapPx, Short.MAX_VALUE));
        int corrH = Math.max(24, txtCorr.getPreferredSize().height);
        txtCorr.setPreferredSize(new Dimension(wrapPx, corrH));
        txtCorr.setMaximumSize(new Dimension(Integer.MAX_VALUE, corrH + 4));
        body.add(txtCorr);

        JComboBox<String> cbStop = new JComboBox<>(stops.toArray(new String[0]));
        VanGoModernUI.styleComboBox(cbStop);
        cbStop.setSelectedItem(defaultStop);
        cbStop.addActionListener(e -> {
            String picked = (String) cbStop.getSelectedItem();
            if (picked != null) {
                selectedWaypoint = picked;
                activeMapDestination = s.getDestination();
                lblFare.setText("₱" + String.format("%.2f", getFareForStop(picked)));
                updateMap(s.getDestination(), picked);
            }
        });

        JPanel stopRow = new JPanel(new BorderLayout(8, 0));
        stopRow.setOpaque(false);
        stopRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        stopRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
        JLabel lblStop = new JLabel("Drop-Off Stop:");
        lblStop.setFont(VanGoTheme.font(14, Font.BOLD));
        lblStop.setForeground(VanGoTheme.NAVY);
        stopRow.add(lblStop, BorderLayout.WEST);
        stopRow.add(cbStop, BorderLayout.CENTER);
        body.add(stopRow);

        ClarityButton btnSelect;
        if (!isLeader) {
            btnSelect = new ClarityButton("STANDBY (#" + qPos + ") — WAITING FOR #1",
                    new Color(0x64748B), Color.WHITE, VanGoTheme.BORDER, 11);
            btnSelect.setEnabled(false);
        } else if (s.isFull()) {
            btnSelect = new ClarityButton("FULL (100%) — READY FOR DISPATCH", VanGoTheme.WARN, Color.WHITE, VanGoTheme.WARN, 11);
            btnSelect.setEnabled(false);
        } else {
            btnSelect = new ClarityButton("Select This Trip (Boarding #1)", VanGoTheme.ORANGE, Color.WHITE, VanGoTheme.ORANGE, 13);
            btnSelect.addActionListener(e -> {
                String chosenStop = Objects.toString(cbStop.getSelectedItem(), defaultStop);
                double fare = getFareForStop(chosenStop);
                activeMapDestination = s.getDestination();
                selectedWaypoint = chosenStop;
                updateMap(s.getDestination(), chosenStop);
                renderScheduleCards();

                boolean ok = KioskDialogs.confirm(
                        this,
                        "Confirm Trip & Drop-Off Stop",
                        "Route Van: Ormoc City to " + s.getDestination() + " (Queue #1)\n"
                        + "Drop-Off Stop: " + chosenStop + "\n"
                        + "Fare per Seat: ₱" + String.format("%.2f", fare) + "\n"
                        + "Vehicle: " + vanText(s.getVan()) + "\n\nProceed to seat selection?",
                        "Proceed to Seats",
                        "Cancel"
                );
                if (ok) {
                    selectedSchedule = s;
                    selectedPassengerStop = chosenStop;
                    selectedStopFare = fare;
                    seatMapPanel.loadSchedule(s, chosenStop, fare);
                    cardLayout.show(mainContainer, "SEATS");
                }
            });
        }
        btnSelect.setPreferredSize(new Dimension(280, 42));

        card.add(head, BorderLayout.NORTH);
        card.add(body, BorderLayout.CENTER);
        card.add(btnSelect, BorderLayout.SOUTH);

        int prefH = card.getPreferredSize().height;
        card.setPreferredSize(new Dimension(cardW, prefH));
        card.setMaximumSize(new Dimension(cardW, prefH + 6));
        card.setAlignmentX(Component.LEFT_ALIGNMENT);

        scheduleListSidebar.add(card);
        scheduleListSidebar.add(Box.createRigidArea(new Dimension(0, 12)));
    }

    scheduleListSidebar.revalidate();
    scheduleListSidebar.repaint();
}

    private void updateMap(String dest, String waypoint) {
        List<String> full = RouteCorridor.getCanonicalRoute(dest);
        if (lblBreadcrumb != null) {
            lblBreadcrumb.setText("Corridor: " + RouteCorridor.breadcrumb(full));
        }
        if (regionalMapCanvas != null) {
            regionalMapCanvas.setCorridorAndWaypoint(dest, waypoint);
        }
    }

    private List<String> getStopsFor(Schedule s) {
        List<String> route = (s.getChosenRoute() != null && !s.getChosenRoute().isEmpty())
                ? s.getChosenRoute()
                : RouteCorridor.getCanonicalRoute(s.getDestination());
        List<String> out = new ArrayList<>();
        for (String st : route) {
            if (!st.equalsIgnoreCase("Ormoc City") && !out.contains(st)) {
                out.add(st);
            }
        }
        if (out.isEmpty()) {
            out.add(s.getDestination());
        }
        return out;
    }

    // ==================== STEP 3: SUMMARY & SUBMISSION ====================
    private JPanel buildSummaryView() {
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(VanGoTheme.BG);
        root.add(createHeader("Step 3 of 3", "Trip Summary & Pass Confirmation", true, null), BorderLayout.NORTH);

        JPanel center = new JPanel(new GridBagLayout());
        center.setOpaque(false);
        center.setBorder(new EmptyBorder(20, 28, 20, 28));

        JPanel card = VanGoModernUI.createRoundedCard(24, 28);
        card.setLayout(new BorderLayout(0, 16));
        card.setPreferredSize(new Dimension(640, 560));

        JLabel badge = new JLabel("PASS PREVIEW");
        badge.setFont(VanGoTheme.font(11, Font.BOLD));
        badge.setForeground(VanGoTheme.ORANGE);
        JLabel title = new JLabel("Trip Summary Breakdown");
        title.setFont(VanGoTheme.h2());
        title.setForeground(VanGoTheme.NAVY);

        JPanel top = new JPanel();
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        top.setOpaque(false);
        top.add(badge);
        top.add(Box.createRigidArea(new Dimension(0, 4)));
        top.add(title);

        JPanel rows = new JPanel();
        rows.setLayout(new BoxLayout(rows, BoxLayout.Y_AXIS));
        rows.setOpaque(false);
        lblSumRef = VanGoModernUI.addDetailRow(rows, "Booking Ref No", "-", false);
        lblSumDest = VanGoModernUI.addDetailRow(rows, "Drop-Off Stop", "-", false);
        lblSumCorridor = VanGoModernUI.addDetailRow(rows, "Van Route", "-", false);
        lblSumTime = VanGoModernUI.addDetailRow(rows, "Dispatch Rule", "-", false);
        lblSumVan = VanGoModernUI.addDetailRow(rows, "Vehicle Model", "-", false);
        lblSumDriver = VanGoModernUI.addDetailRow(rows, "Driver", "-", false);
        lblSumSeats = VanGoModernUI.addDetailRow(rows, "Selected Seats", "-", false);

        JPanel notice = VanGoModernUI.createRoundedCard(12, 12, VanGoTheme.SURFACE_ALT, VanGoTheme.BORDER, 1);
        notice.setLayout(new BorderLayout());
        JLabel lblNotice = new JLabel("<html><body style='color:#475569;font-size:12px;'>"
                + "<b>Per-Stop Fare Applied:</b> Your fare is calculated from Ormoc Terminal directly to your selected drop-off stop. Present your booking code at the counter."
                + "</body></html>");
        notice.add(lblNotice, BorderLayout.CENTER);

        JPanel totalBox = VanGoModernUI.createRoundedCard(14, 16, new Color(0xFFEDD5), new Color(0xFED7AA), 1);
        totalBox.setLayout(new BorderLayout());
        JLabel lblTotalCap = new JLabel("Total Fare Due at Counter");
        lblTotalCap.setFont(VanGoTheme.font(13, Font.BOLD));
        lblTotalCap.setForeground(VanGoTheme.NAVY);
        lblSumTotal = new JLabel("₱0.00");
        lblSumTotal.setFont(VanGoTheme.font(24, Font.BOLD));
        lblSumTotal.setForeground(VanGoTheme.ORANGE);
        totalBox.add(lblTotalCap, BorderLayout.WEST);
        totalBox.add(lblSumTotal, BorderLayout.EAST);

        ClarityButton btnBack = new ClarityButton("Change Seats", VanGoTheme.SURFACE, VanGoTheme.NAVY, VanGoTheme.BORDER, 14);
        btnBack.setPreferredSize(new Dimension(160, 48));
        btnBack.addActionListener(e -> cardLayout.show(mainContainer, "SEATS"));

        ClarityButton btnSubmit = new ClarityButton("Submit Booking", VanGoTheme.ORANGE, Color.WHITE, VanGoTheme.ORANGE, 14);
        btnSubmit.setPreferredSize(new Dimension(210, 48));
        btnSubmit.addActionListener(e -> submitBooking());

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 0));
        actions.setOpaque(false);
        actions.add(btnBack);
        actions.add(btnSubmit);

        JPanel bottomStack = new JPanel();
        bottomStack.setLayout(new BoxLayout(bottomStack, BoxLayout.Y_AXIS));
        bottomStack.setOpaque(false);
        bottomStack.add(notice);
        bottomStack.add(Box.createRigidArea(new Dimension(0, 10)));
        bottomStack.add(totalBox);
        bottomStack.add(Box.createRigidArea(new Dimension(0, 14)));
        bottomStack.add(actions);

        card.add(top, BorderLayout.NORTH);
        card.add(rows, BorderLayout.CENTER);
        card.add(bottomStack, BorderLayout.SOUTH);

        center.add(card);
        root.add(center, BorderLayout.CENTER);
        return root;
    }

    private void populateSummary() {
        if (selectedSchedule == null) {
            return;
        }
        generatedReferenceNumber = "VG-" + (100000 + new Random().nextInt(900000));
        String stop = !selectedPassengerStop.isBlank() ? selectedPassengerStop : selectedSchedule.getDestination();
        double fare = selectedStopFare > 0 ? selectedStopFare : getFareForStop(stop);
        List<String> path = RouteCorridor.trimCorridorToWaypoint(RouteCorridor.getCanonicalRoute(selectedSchedule.getDestination()), stop);

        lblSumRef.setText(generatedReferenceNumber);
        lblSumDest.setText("Ormoc City to " + stop + " (₱" + String.format("%.2f", fare) + "/seat)");
        lblSumCorridor.setText(RouteCorridor.breadcrumb(path));
        lblSumTime.setText(selectedSchedule.getDepartureTime());
        lblSumVan.setText(vanText(selectedSchedule.getVan()));
        lblSumDriver.setText(driverText(selectedSchedule.getVan()));
        lblSumSeats.setText(currentSelectedSeats.toString());
        lblSumTotal.setText("₱" + String.format("%.2f", currentSelectedSeats.size() * fare));
    }

    private void submitBooking() {
        if (selectedSchedule == null || currentSelectedSeats.isEmpty()) {
            KioskDialogs.warn(this, "Incomplete Selection", "Please select a trip and at least one seat first.");
            return;
        }
        String schId = selectedSchedule.getId();
        List<Integer> seats = new ArrayList<>(currentSelectedSeats);
        String stop = !selectedPassengerStop.isBlank() ? selectedPassengerStop : selectedSchedule.getDestination();
        double unitFare = selectedStopFare > 0 ? selectedStopFare : getFareForStop(stop);
        String refNo = !generatedReferenceNumber.isBlank() ? generatedReferenceNumber : ("VG-" + (100000 + new Random().nextInt(900000)));

        syncQuietly();
        Schedule active = findScheduleById(schId);
        if (active == null || active.isDispatched()) {
            KioskDialogs.warn(this, "Trip Unavailable", "This trip was already dispatched. Please select another trip.");
            openScheduleView(false);
            return;
        }
        for (int seat : seats) {
            if (active.isSeatBooked(seat)) {
                selectedSchedule = active;
                KioskDialogs.error(this, "Seat Unavailable", "Seat #" + seat + " is already booked. Please choose another seat.");
                seatMapPanel.loadSchedule(active, stop, unitFare);
                cardLayout.show(mainContainer, "SEATS");
                return;
            }
        }

        seats.forEach(active::bookSeat);
        double total = seats.size() * unitFare;
        Booking booking = new Booking(refNo, active, seats, "Walk-in Passenger", "N/A", stop, unitFare, total);
        booking.setStatus("UNCONFIRMED");
        bookingDatabase.put(refNo, booking);
        persistState();

        KioskDialogs.showBoardingPassReceipt(
                this,
                refNo,
                active.getDestination(),
                stop,
                vanText(active.getVan()),
                driverText(active.getVan()),
                seats,
                unitFare,
                total
        );

        resetPassengerFlow();
        refreshAdminTables(null);
        renderScheduleCards();
        refreshWelcomeMetrics();
        cardLayout.show(mainContainer, "WELCOME");
    }

    // ==================== PORTAL LANDING, ADMIN LOGIN, DRIVER LOGIN & ADMIN ====================
    private JPanel buildPortalLandingView() {
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(VanGoTheme.BG);
        root.add(createHeader("Operations Portal", "Admin & Driver Portal Landing", false, null), BorderLayout.NORTH);

        JPanel adminCard = VanGoModernUI.createRoundedCard(20, 22);
        adminCard.setLayout(new BorderLayout(0, 12));
        JLabel aTitle = new JLabel("Administrator Portal");
        aTitle.setFont(VanGoTheme.h2());
        aTitle.setForeground(VanGoTheme.NAVY);
        JLabel aDesc = new JLabel("<html><body style='color:#475569;'>Dispatch vans, manage route queues, confirm bookings, view reports &amp; stats, update stop fares, and manage fleet &amp; drivers.</body></html>");
        ClarityButton btnAdmin = new ClarityButton("Admin Sign-In", VanGoTheme.NAVY, Color.WHITE, VanGoTheme.NAVY, 14);
        btnAdmin.setPreferredSize(new Dimension(0, 46));
        btnAdmin.addActionListener(e -> {
            syncQuietly();
            resetAdminLoginForm();
            cardLayout.show(mainContainer, "ADMIN_LOGIN");
            SwingUtilities.invokeLater(() -> {
                if (txtAdminPassword != null) {
                    txtAdminPassword.requestFocusInWindow();
                }
            });
        });
        adminCard.add(aTitle, BorderLayout.NORTH);
        adminCard.add(aDesc, BorderLayout.CENTER);
        adminCard.add(btnAdmin, BorderLayout.SOUTH);

        JPanel driverCard = VanGoModernUI.createRoundedCard(20, 22);
        driverCard.setLayout(new BorderLayout(0, 12));
        JLabel dTitle = new JLabel("Driver Portal");
        dTitle.setFont(VanGoTheme.h2());
        dTitle.setForeground(VanGoTheme.NAVY);
        JLabel dDesc = new JLabel("<html><body style='color:#475569;'>Select your driver profile to join route queues, pick corridors, and request early departure.</body></html>");
        ClarityButton btnDriver = new ClarityButton("Driver Sign-In", VanGoTheme.ORANGE, Color.WHITE, VanGoTheme.ORANGE, 14);
        btnDriver.setPreferredSize(new Dimension(0, 46));
        btnDriver.addActionListener(e -> openDriverLogin());
        driverCard.add(dTitle, BorderLayout.NORTH);
        driverCard.add(dDesc, BorderLayout.CENTER);
        driverCard.add(btnDriver, BorderLayout.SOUTH);

        JPanel row = new JPanel(new GridLayout(1, 2, 22, 0));
        row.setOpaque(false);
        row.setPreferredSize(new Dimension(760, 240));
        row.add(adminCard);
        row.add(driverCard);

        JPanel center = new JPanel(new GridBagLayout());
        center.setOpaque(false);
        center.add(row);
        root.add(center, BorderLayout.CENTER);
        return root;
    }

    private JPanel buildAdminLoginView() {
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(VanGoTheme.BG);
        root.setOpaque(true);
        root.add(createHeader("Administrator Portal", "Administrator Sign-In", false, null), BorderLayout.NORTH);

        JPanel card = VanGoModernUI.createRoundedCard(20, 26);
        card.setPreferredSize(new Dimension(470, 360));
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));

        JLabel badge = new JLabel("ADMINISTRATOR ACCESS");
        badge.setFont(VanGoTheme.font(11, Font.BOLD));
        badge.setForeground(VanGoTheme.ORANGE);
        badge.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel title = new JLabel("Enter Admin Password");
        title.setFont(VanGoTheme.h2());
        title.setForeground(VanGoTheme.NAVY);
        title.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel sub = new JLabel("Sign in to manage dispatch, route queues, bookings, fares, and fleet.");
        sub.setFont(VanGoTheme.font(13, Font.PLAIN));
        sub.setForeground(VanGoTheme.TEXT_SECOND);
        sub.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel lblPass = new JLabel("Password *");
        lblPass.setFont(VanGoTheme.font(12, Font.BOLD));
        lblPass.setForeground(VanGoTheme.NAVY);
        lblPass.setAlignmentX(Component.LEFT_ALIGNMENT);

        txtAdminPassword = new JPasswordField();
        txtAdminPassword.setFont(VanGoTheme.font(15, Font.PLAIN));
        txtAdminPassword.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        txtAdminPassword.setBorder(BorderFactory.createCompoundBorder(
                new javax.swing.border.LineBorder(VanGoTheme.BORDER, 1, true),
                new EmptyBorder(8, 12, 8, 12)
        ));
        txtAdminPassword.setAlignmentX(Component.LEFT_ALIGNMENT);

        lblAdminLoginError = new JLabel(" ");
        lblAdminLoginError.setFont(VanGoTheme.font(12, Font.BOLD));
        lblAdminLoginError.setForeground(VanGoTheme.DANGER);
        lblAdminLoginError.setAlignmentX(Component.LEFT_ALIGNMENT);

        ClarityButton btnUnlock = new ClarityButton("Unlock Portal", VanGoTheme.ORANGE, Color.WHITE, VanGoTheme.ORANGE, 14);
        btnUnlock.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        btnUnlock.setAlignmentX(Component.LEFT_ALIGNMENT);

        JButton btnChange = VanGoModernUI.createSecondaryButton("Change Password");
        JButton btnSecondary = VanGoModernUI.createSecondaryButton(portalMode == PortalMode.ADMIN ? "Exit App" : "Landing");
        if (portalMode == PortalMode.ADMIN) {
            btnSecondary.setForeground(VanGoTheme.DANGER);
        }

        JPanel actionsRow = new JPanel(new GridLayout(1, 2, 12, 0));
        actionsRow.setOpaque(false);
        actionsRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        actionsRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        actionsRow.add(btnChange);
        actionsRow.add(btnSecondary);

        Runnable attemptLogin = () -> {
            char[] rawPass = txtAdminPassword.getPassword();
            if (AdminAuthDialog.verifyPassword(rawPass)) {
                Arrays.fill(rawPass, '\0');
                resetAdminLoginForm();
                syncQuietly();
                refreshAdminTables(null);
                cardLayout.show(mainContainer, "ADMIN_DASHBOARD");
            } else {
                Arrays.fill(rawPass, '\0');
                txtAdminPassword.setText("");
                lblAdminLoginError.setText("Incorrect administrator password. Please try again.");
                txtAdminPassword.requestFocusInWindow();
            }
        };

        btnUnlock.addActionListener(e -> attemptLogin.run());
        txtAdminPassword.addActionListener(e -> attemptLogin.run());
        btnChange.addActionListener(e -> AdminAuthDialog.promptChangePassword(this));
        btnSecondary.addActionListener(e -> {
            resetAdminLoginForm();
            if (portalMode == PortalMode.ADMIN) {
                dispose();
            } else {
                cardLayout.show(mainContainer, "PORTAL_LANDING");
            }
        });

        card.add(badge);
        card.add(Box.createRigidArea(new Dimension(0, 4)));
        card.add(title);
        card.add(Box.createRigidArea(new Dimension(0, 4)));
        card.add(sub);
        card.add(Box.createRigidArea(new Dimension(0, 18)));
        card.add(lblPass);
        card.add(Box.createRigidArea(new Dimension(0, 6)));
        card.add(txtAdminPassword);
        card.add(Box.createRigidArea(new Dimension(0, 6)));
        card.add(lblAdminLoginError);
        card.add(Box.createRigidArea(new Dimension(0, 12)));
        card.add(btnUnlock);
        card.add(Box.createRigidArea(new Dimension(0, 12)));
        card.add(actionsRow);

        JPanel center = new JPanel(new GridBagLayout());
        center.setOpaque(false);
        center.add(card);
        root.add(center, BorderLayout.CENTER);
        return root;
    }

    private void openDriverLogin() {
        syncQuietly();
        refreshDriverLoginCombo();
        cardLayout.show(mainContainer, "DRIVER_LOGIN");
    }

    private JPanel buildDriverLoginView() {
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(VanGoTheme.BG);
        root.add(createHeader("Driver Portal", "Select Driver Profile", false, null), BorderLayout.NORTH);

        JPanel card = VanGoModernUI.createRoundedCard(20, 22);
        card.setPreferredSize(new Dimension(450, 270));
        card.setLayout(new BorderLayout(0, 14));

        JLabel badge = new JLabel("DRIVER ACCESS");
        badge.setFont(VanGoTheme.font(11, Font.BOLD));
        badge.setForeground(VanGoTheme.ORANGE);
        JLabel title = new JLabel("Driver Portal Sign-In");
        title.setFont(VanGoTheme.h2());
        title.setForeground(VanGoTheme.NAVY);
        JLabel sub = new JLabel("Choose your driver profile to open the Driver Console.");
        sub.setFont(VanGoTheme.font(12, Font.PLAIN));
        sub.setForeground(VanGoTheme.TEXT_SECOND);

        JPanel top = new JPanel();
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        top.setOpaque(false);
        top.add(badge);
        top.add(title);
        top.add(sub);

        JLabel lblDrv = new JLabel("Select Driver Profile:");
        lblDrv.setFont(VanGoTheme.font(12, Font.BOLD));
        cbDriverLogin = new JComboBox<>(drivers.toArray(new Driver[0]));
        VanGoModernUI.styleComboBox(cbDriverLogin);

        JPanel fields = new JPanel();
        fields.setLayout(new BoxLayout(fields, BoxLayout.Y_AXIS));
        fields.setOpaque(false);
        fields.add(lblDrv);
        fields.add(Box.createRigidArea(new Dimension(0, 6)));
        fields.add(cbDriverLogin);

        ClarityButton btnBack = new ClarityButton("Landing", VanGoTheme.SURFACE, VanGoTheme.NAVY, VanGoTheme.BORDER, 13);
        btnBack.addActionListener(e -> cardLayout.show(mainContainer, "PORTAL_LANDING"));

        ClarityButton btnContinue = new ClarityButton("Continue", VanGoTheme.ORANGE, Color.WHITE, VanGoTheme.ORANGE, 13);
        btnContinue.addActionListener(e -> {
            Driver d = (Driver) cbDriverLogin.getSelectedItem();
            if (d == null) {
                KioskDialogs.warn(this, "No Driver Selected", "No driver profiles found.");
                return;
            }
            loggedInDriver = d;
            renderDriverDashboard();
            cardLayout.show(mainContainer, "DRIVER_DASHBOARD");
        });

        JPanel btns = new JPanel(new GridLayout(1, 2, 10, 0));
        btns.setOpaque(false);
        btns.setPreferredSize(new Dimension(0, 44));
        btns.add(btnBack);
        btns.add(btnContinue);

        card.add(top, BorderLayout.NORTH);
        card.add(fields, BorderLayout.CENTER);
        card.add(btns, BorderLayout.SOUTH);

        JPanel center = new JPanel(new GridBagLayout());
        center.setOpaque(false);
        center.add(card);
        root.add(center, BorderLayout.CENTER);
        return root;
    }

    private JPanel buildAdminDashboardView() {
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(VanGoTheme.BG);

        ClarityButton btnChangePass = new ClarityButton("Change Password", VanGoTheme.SURFACE, VanGoTheme.NAVY, VanGoTheme.BORDER, 13);
        btnChangePass.setPreferredSize(new Dimension(155, 42));
        btnChangePass.addActionListener(e -> AdminAuthDialog.promptChangePassword(this));

        ClarityButton btnReset = new ClarityButton("Clean / Reset Data", VanGoTheme.SURFACE, VanGoTheme.DANGER, VanGoTheme.DANGER, 13);
        btnReset.setPreferredSize(new Dimension(170, 42));
        btnReset.setEnabled(true);
        btnReset.addActionListener(e -> cleanResetData());

        ClarityButton btnSync = new ClarityButton("↻ Push Sync to Kiosk", VanGoTheme.SURFACE, VanGoTheme.NAVY, VanGoTheme.BORDER, 13);
        btnSync.setPreferredSize(new Dimension(175, 42));
        btnSync.addActionListener(e -> {
            String selectedRef = getSelectedCounterRef();
            persistState();
            syncQuietly();
            refreshAllViews(selectedRef);
            KioskDialogs.info(this, "Synced", "Operations state synced to kiosk.");
        });

        JPanel headerRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        headerRight.setOpaque(false);
        headerRight.add(btnChangePass);
        headerRight.add(btnReset);
        headerRight.add(btnSync);

        root.add(createHeader("Administrator Workspace", "Terminal Counter & Operations Control", false, headerRight), BorderLayout.NORTH);

        kpiTrips = new JLabel("0");
        kpiReady = new JLabel("0");
        kpiBoarding = new JLabel("0");

        JPanel kpis = new JPanel(new GridLayout(1, 3, 18, 0));
        kpis.setOpaque(false);
        kpis.setPreferredSize(new Dimension(0, 96));
        kpis.add(statCard("TRIPS TODAY", kpiTrips, "queued & active", VanGoTheme.NAVY));
        kpis.add(statCard("READY TO DISPATCH", kpiReady, "full or approved", VanGoTheme.WARN));
        kpis.add(statCard("BOARDING", kpiBoarding, "#1 vans loading", VanGoTheme.GO));

        tabBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 6));
        tabBar.setOpaque(false);
        tabLayout = new CardLayout();
        tabPanel = new JPanel(tabLayout);
        tabPanel.setOpaque(false);

        tabPanel.add(buildDispatchTab(), "DISPATCH");
        tabPanel.add(buildQueueTab(), "QUEUE");
        tabPanel.add(buildCounterTab(), "COUNTER");
        tabPanel.add(buildReportsTab(), "REPORTS");
        tabPanel.add(buildDispatchLogTab(), "LOG");
        tabPanel.add(buildSchedulesTab(), "SCHEDULES");
        tabPanel.add(buildStopFaresTab(), "STOP_FARES");
        tabPanel.add(buildVansTab(), "VANS");
        tabPanel.add(buildDriversTab(), "DRIVERS");

        addAdminTab("DISPATCH", "Dispatch Hub");
        addAdminTab("QUEUE", "Route Queue");
        addAdminTab("COUNTER", "Booking Counter");
        addAdminTab("REPORTS", "Reports & Stats");
        addAdminTab("LOG", "Dispatched Log");
        addAdminTab("SCHEDULES", "Schedules");
        addAdminTab("STOP_FARES", "Stop Fares");
        addAdminTab("VANS", "Fleet");
        addAdminTab("DRIVERS", "Drivers");

        JPanel center = new JPanel(new BorderLayout(0, 10));
        center.setOpaque(false);
        center.add(tabBar, BorderLayout.NORTH);
        JPanel frame = VanGoModernUI.createRoundedCard(0, 0);
        frame.setLayout(new BorderLayout());
        frame.add(tabPanel, BorderLayout.CENTER);
        center.add(frame, BorderLayout.CENTER);

        JPanel body = new JPanel(new BorderLayout(0, 14));
        body.setBorder(new EmptyBorder(16, 24, 10, 24));
        body.setOpaque(false);
        body.add(kpis, BorderLayout.NORTH);
        body.add(center, BorderLayout.CENTER);

        ClarityButton btnLock = new ClarityButton("Lock Portal", VanGoTheme.SURFACE, VanGoTheme.NAVY, VanGoTheme.BORDER, 13);
        btnLock.setPreferredSize(new Dimension(150, 42));
        btnLock.addActionListener(e -> lockAdminPortal());

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 24, 6));
        footer.setOpaque(false);
        footer.add(btnLock);

        root.add(body, BorderLayout.CENTER);
        root.add(footer, BorderLayout.SOUTH);
        showAdminTab("DISPATCH");
        return root;
    }

    private void cleanResetData() {
        resetInProgress = true;
        try {
            boolean ok = KioskDialogs.confirm(
                    this,
                    "Clean / Reset Data",
                    "Erase all booking records and reset seat occupancy and trips?",
                    "Erase Data",
                    "Cancel"
            );
            if (!ok) {
                return;
            }

            boolean wipeAllDb = KioskDialogs.confirm(
                    this,
                    "Full Database Wipe",
                    "Also wipe schedules, queues, vans, drivers, and stop fares from the database?\n"
                    + "Select 'Wipe All DB Data' for a complete wipe, or 'Bookings & Trips Only' to keep fleet/routes.",
                    "Wipe All DB Data",
                    "Bookings & Trips Only"
            );

            bookingDatabase.clear();
            queueDates.clear();

            if (wipeAllDb) {
                schedules.clear();
                driverQueue.getAllQueues().clear();
                vans.clear();
                drivers.clear();
                stopFares.clear();
                try {
                    DatabaseManager.class.getMethod("clearAll").invoke(null);
                } catch (NoSuchMethodException nsme) {
                    DatabaseManager.saveAll(drivers, vans, stopFares, schedules, driverQueue, queueDates, bookingDatabase);
                }
            } else {
                for (Schedule s : schedules) {
                    for (int seat = 1; seat <= s.getCapacity(); seat++) {
                        s.releaseSeat(seat);
                    }
                    s.setDispatched(false);
                    s.setDriverDepartureRequested(false);
                    s.setDispatchedAt("");
                    s.setRejectionReason("");
                    s.setState(Schedule.DispatchState.SCHEDULED);
                }
                DatabaseManager.saveAll(drivers, vans, stopFares, schedules, driverQueue, queueDates, bookingDatabase);
            }

            if (txtBookingDetails != null) {
                txtBookingDetails.setText("No bookings in database.");
            }
            refreshAllViews(null);
            syncCounterActionButtons();

            KioskDialogs.info(
                    this,
                    "Data Cleared",
                    wipeAllDb ? "All database data has been erased." : "Booking counter and seat occupancy have been cleared."
            );
        } catch (Exception ex) {
            KioskDialogs.error(this, "Reset Failed", "Error while clearing data: " + ex.getMessage());
        } finally {
            resetInProgress = false;
        }
    }

    private void refreshAllViews(String preserveCounterRef) {
        refreshWelcomeMetrics();
        renderScheduleCards();
        refreshAdminTables(preserveCounterRef);
        refreshDriverLoginCombo();
        renderDriverDashboard();
    }

    private void addAdminTab(String key, String label) {
        ClarityButton btn = new ClarityButton(label, VanGoTheme.SURFACE, VanGoTheme.TEXT_SECOND, VanGoTheme.BORDER, 12);
        btn.setPreferredSize(new Dimension(132, 38));
        btn.setBorder(new EmptyBorder(0, 0, 0, 0));
        btn.addActionListener(e -> {
            String selectedRef = getSelectedCounterRef();
            syncQuietly();
            refreshAdminTables(selectedRef);
            showAdminTab(key);
        });
        tabButtons.put(key, btn);
        tabBar.add(btn);
    }

    private void showAdminTab(String key) {
        tabLayout.show(tabPanel, key);
        tabButtons.forEach((k, b) -> {
            boolean active = k.equals(key);
            b.setBaseBackground(active ? VanGoTheme.NAVY : VanGoTheme.SURFACE);
            b.setForeground(active ? Color.WHITE : VanGoTheme.TEXT_SECOND);
            b.repaint();
        });
    }

    private JPanel buildDispatchTab() {
        modelDispatch = tableModel("Trip ID", "Destination", "Queue #", "Queue Date", "Occupancy", "Vehicle", "Driver", "Status");
        JTable table = styledTable(modelDispatch);
        JPanel panel = new JPanel(new BorderLayout(16, 0));
        panel.setBorder(new EmptyBorder(16, 16, 16, 16));
        panel.setOpaque(false);
        panel.add(VanGoModernUI.wrapTable(table), BorderLayout.CENTER);

        JPanel side = VanGoModernUI.createRoundedCard(20, 22);
        side.setLayout(new BoxLayout(side, BoxLayout.Y_AXIS));
        side.setPreferredSize(new Dimension(300, 0));

        JLabel title = new JLabel("Quick Dispatch");
        title.setFont(VanGoTheme.h3());
        title.setForeground(VanGoTheme.NAVY);
        title.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel desc = new JLabel("<html><body style='width:240px;color:#475569;font-size:12px;'>"
                + "Select a <b>#1 queued</b> trip row on the left to dispatch a full van immediately, or authorize an <b>early departure</b> at the counter's discretion."
                + "</body></html>");
        desc.setAlignmentX(Component.LEFT_ALIGNMENT);

        ClarityButton btnDispatch = new ClarityButton("Dispatch Van", VanGoTheme.ORANGE, Color.WHITE, VanGoTheme.ORANGE, 14);
        btnDispatch.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        btnDispatch.setAlignmentX(Component.LEFT_ALIGNMENT);
        btnDispatch.addActionListener(e -> {
            int row = table.getSelectedRow();
            if (row < 0) {
                KioskDialogs.warn(this, "Select a Trip", "Please select a trip row first.");
                return;
            }
            syncQuietly();
            Schedule sch = findScheduleById((String) modelDispatch.getValueAt(row, 0));
            if (sch != null) {
                dispatchSchedule(sch);
            }
        });

        ClarityButton btnReject = new ClarityButton("Reject Early Request", VanGoTheme.DANGER, Color.WHITE, VanGoTheme.DANGER, 12);
        btnReject.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        btnReject.setAlignmentX(Component.LEFT_ALIGNMENT);
        btnReject.addActionListener(e -> {
            int row = table.getSelectedRow();
            if (row < 0) {
                return;
            }
            syncQuietly();
            Schedule sch = findScheduleById((String) modelDispatch.getValueAt(row, 0));
            if (sch != null && sch.getDriverDepartureRequested()) {
                String reason = KioskDialogs.input(this, "Reject Early Departure", "Reason for driver:", "");
                if (reason != null && !reason.isBlank()) {
                    sch.setDriverDepartureRequested(false);
                    sch.setState(Schedule.DispatchState.SCHEDULED);
                    sch.setRejectionReason(reason.trim());
                    persistState();
                    refreshAdminTables(null);
                    KioskDialogs.info(this, "Request Rejected", "Early departure rejected.");
                }
            } else {
                KioskDialogs.warn(this, "No Request", "Selected trip has no active early departure request.");
            }
        });

        side.add(title);
        side.add(Box.createRigidArea(new Dimension(0, 8)));
        side.add(desc);
        side.add(Box.createRigidArea(new Dimension(0, 18)));
        side.add(btnDispatch);
        side.add(Box.createRigidArea(new Dimension(0, 10)));
        side.add(btnReject);
        panel.add(side, BorderLayout.EAST);
        return panel;
    }

    private void dispatchSchedule(Schedule sch) {
        String dest = sch.getDestination();
        Van front = driverQueue.peek(dest);
        if (front == null) {
            driverQueue.enqueueIfAbsent(dest, sch.getVan());
            front = driverQueue.peek(dest);
        }
        if (front == null || !front.getId().equalsIgnoreCase(sch.getVan().getId())) {
            KioskDialogs.warn(this, "FCFS Queue Order Lock", "Queue #1 must depart before later vans in " + dest + ".");
            return;
        }
        int minSeats = (int) Math.ceil(sch.getCapacity() * MIN_EARLY_LOAD_RATIO);
        if (!sch.isFull() && !sch.getDriverDepartureRequested()) {
            KioskDialogs.warn(this, "Van Not Full Yet", "Requires 100% load or an early departure request with at least " + minSeats + " seats.");
            return;
        }
        if (!sch.isFull() && sch.getBookedCount() < minSeats) {
            KioskDialogs.warn(this, "Minimum Load Not Met", "At least " + minSeats + " passengers (70%) are required.");
            return;
        }
        driverQueue.dequeue(dest);
        removeQueueDate(dest, sch.getVan());
        sch.setDispatched(true);
        sch.setDriverDepartureRequested(false);
        sch.getVan().incrementTripsCompleted();
        sch.setDispatchedAt(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")));
        persistState();
        refreshAdminTables(null);
        renderScheduleCards();
        refreshWelcomeMetrics();
        KioskDialogs.info(this, "Trip Dispatched", sch.getId() + " (" + dest + ") has been dispatched.");
    }

    private JPanel buildQueueTab() {
        List<String> items = new ArrayList<>();
        items.add("All Routes (Masterlist)");
        items.addAll(RouteCorridor.getKnownDestinations());
        cbAdminQueueFilter = new JComboBox<>(items.toArray(new String[0]));
        VanGoModernUI.styleComboBox(cbAdminQueueFilter);
        cbAdminQueueFilter.setPreferredSize(new Dimension(240, 38));
        cbAdminQueueFilter.addActionListener(e -> refreshAdminTables(null));

        modelQueue = tableModel("Route", "Queue #", "Queue Date", "Van Model", "Plate No", "Driver Name", "Occupancy", "Status");
        JTable table = styledTable(modelQueue);

        JPanel side = VanGoModernUI.createRoundedCard(20, 22);
        side.setLayout(new BoxLayout(side, BoxLayout.Y_AXIS));
        side.setPreferredSize(new Dimension(300, 0));

        JLabel title = new JLabel("Queue Actions");
        title.setFont(VanGoTheme.h3());
        title.setForeground(VanGoTheme.NAVY);
        title.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel desc = new JLabel("<html><body style='width:240px;color:#475569;font-size:12px;'>"
                + "Assign a van to a route lineup, or select a queued row to edit its Queue Date or remove an absent driver."
                + "</body></html>");
        desc.setAlignmentX(Component.LEFT_ALIGNMENT);

        ClarityButton btnQueueVan = new ClarityButton("+ Queue Van to Route", VanGoTheme.ORANGE, Color.WHITE, VanGoTheme.ORANGE, 13);
        btnQueueVan.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        btnQueueVan.setAlignmentX(Component.LEFT_ALIGNMENT);
        btnQueueVan.addActionListener(e -> queueVanToRouteDialog());

        ClarityButton btnDate = new ClarityButton("Edit Queue Date", VanGoTheme.NAVY, Color.WHITE, VanGoTheme.NAVY, 13);
        btnDate.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        btnDate.setAlignmentX(Component.LEFT_ALIGNMENT);
        btnDate.addActionListener(e -> {
            int row = table.getSelectedRow();
            if (row < 0) {
                KioskDialogs.warn(this, "Select a Row", "Select a queued van row first.");
                return;
            }
            String route = (String) modelQueue.getValueAt(row, 0);
            String curDate = (String) modelQueue.getValueAt(row, 2);
            Van v = findVanByPlate((String) modelQueue.getValueAt(row, 4));
            if (v == null) {
                return;
            }
            String nextDate = KioskDialogs.input(this, "Edit Queue Date", "Queue Date (YYYY-MM-DD):", curDate);
            if (nextDate != null && !nextDate.isBlank()) {
                setQueueDate(route, v, nextDate.trim());
                persistState();
                refreshAdminTables(null);
                renderScheduleCards();
            }
        });

        ClarityButton btnForfeit = new ClarityButton("Forfeit Absent Driver", VanGoTheme.DANGER, Color.WHITE, VanGoTheme.DANGER, 13);
        btnForfeit.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        btnForfeit.setAlignmentX(Component.LEFT_ALIGNMENT);
        btnForfeit.addActionListener(e -> {
            int row = table.getSelectedRow();
            if (row < 0) {
                KioskDialogs.warn(this, "Select a Row", "Select a queued van row first.");
                return;
            }
            String route = (String) modelQueue.getValueAt(row, 0);
            Van v = findVanByPlate((String) modelQueue.getValueAt(row, 4));
            if (v != null && KioskDialogs.confirm(this, "Forfeit Queue Slot", "Remove " + vanText(v) + " from " + route + "?", "Forfeit", "Cancel")) {
                driverQueue.removeVan(route, v);
                removeQueueDate(route, v);
                schedules.removeIf(s -> !s.isDispatched() && s.getDestination().equalsIgnoreCase(route) && s.getVan() != null && s.getVan().getId().equalsIgnoreCase(v.getId()));
                persistState();
                refreshAdminTables(null);
                renderScheduleCards();
                refreshWelcomeMetrics();
            }
        });

        side.add(title);
        side.add(Box.createRigidArea(new Dimension(0, 8)));
        side.add(desc);
        side.add(Box.createRigidArea(new Dimension(0, 16)));
        side.add(btnQueueVan);
        side.add(Box.createRigidArea(new Dimension(0, 10)));
        side.add(btnDate);
        side.add(Box.createRigidArea(new Dimension(0, 10)));
        side.add(btnForfeit);

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        top.setOpaque(false);
        top.add(new JLabel("Filter Route:"));
        top.add(cbAdminQueueFilter);

        JPanel panel = new JPanel(new BorderLayout(16, 12));
        panel.setBorder(new EmptyBorder(16, 16, 16, 16));
        panel.setOpaque(false);
        panel.add(top, BorderLayout.NORTH);
        panel.add(VanGoModernUI.wrapTable(table), BorderLayout.CENTER);
        panel.add(side, BorderLayout.EAST);
        return panel;
    }

    private void queueVanToRouteDialog() {
        if (vans.isEmpty()) {
            KioskDialogs.warn(this, "No Vans", "Add a van in Fleet first.");
            return;
        }
        JComboBox<String> cbDest = new JComboBox<>(new ArrayList<>(RouteCorridor.getKnownDestinations()).toArray(new String[0]));
        VanGoModernUI.styleComboBox(cbDest);
        JComboBox<Van> cbVan = new JComboBox<>(vans.toArray(new Van[0]));
        VanGoModernUI.styleComboBox(cbVan);
        JTextField txtDate = VanGoModernUI.createStyledTextField("");
        txtDate.setText(LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE));

        JPanel form = new JPanel();
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.add(new JLabel("Destination Route:"));
        form.add(cbDest);
        form.add(Box.createRigidArea(new Dimension(0, 8)));
        form.add(new JLabel("Vehicle:"));
        form.add(cbVan);
        form.add(Box.createRigidArea(new Dimension(0, 8)));
        form.add(new JLabel("Queue Date (YYYY-MM-DD):"));
        form.add(txtDate);

        if (!KioskDialogs.panelDialog(this, "Queue Van to Route", "QUEUE", form, "Add to Queue")) {
            return;
        }
        String dest = (String) cbDest.getSelectedItem();
        Van van = (Van) cbVan.getSelectedItem();
        String date = txtDate.getText().trim().isBlank() ? LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE) : txtDate.getText().trim();
        if (dest == null || van == null) {
            return;
        }

        driverQueue.enqueueIfAbsent(dest, van);
        setQueueDate(dest, van, date);
        boolean exists = schedules.stream().anyMatch(s -> !s.isDispatched()
                && s.getDestination().equalsIgnoreCase(dest)
                && s.getVan() != null && s.getVan().getId().equalsIgnoreCase(van.getId()));
        if (!exists) {
            schedules.add(new Schedule(nextId("SCH", schedules.stream().map(Schedule::getId).toList()), dest, FILL_AND_DEPART_MODE, getFareForStop(dest), van));
        }
        persistState();
        refreshAllViews(null);
    }

    private String getSelectedCounterRef() {
        if (tableCounter == null || modelCounter == null) {
            return null;
        }
        int r = tableCounter.getSelectedRow();
        if (r < 0 || r >= modelCounter.getRowCount()) {
            return null;
        }
        return String.valueOf(modelCounter.getValueAt(r, 0));
    }

    private Booking findBookingByRef(String ref) {
        if (ref == null || ref.isBlank()) {
            return null;
        }
        Booking direct = bookingDatabase.get(ref.trim());
        if (direct != null) {
            return direct;
        }
        for (Map.Entry<String, Booking> e : bookingDatabase.entrySet()) {
            if (e.getKey() != null && e.getKey().equalsIgnoreCase(ref.trim())) {
                return e.getValue();
            }
            Booking b = e.getValue();
            if (b != null && b.getReferenceNo() != null && b.getReferenceNo().equalsIgnoreCase(ref.trim())) {
                return b;
            }
        }
        return null;
    }

    private Schedule resolveLiveSchedule(Booking b) {
        if (b == null) {
            return null;
        }
        if (b.getSchedule() != null) {
            Schedule byId = findScheduleById(b.getSchedule().getId());
            if (byId != null) {
                return byId;
            }
            String dest = b.getSchedule().getDestination();
            String vanId = b.getSchedule().getVan() != null ? b.getSchedule().getVan().getId() : null;
            for (Schedule s : schedules) {
                boolean sameDest = dest != null && dest.equalsIgnoreCase(s.getDestination());
                boolean sameVan = vanId == null || (s.getVan() != null && vanId.equalsIgnoreCase(s.getVan().getId()));
                if (sameDest && sameVan) {
                    return s;
                }
            }
            return b.getSchedule();
        }
        if (b.getDropOffStop() != null && !b.getDropOffStop().isBlank()) {
            for (Schedule s : schedules) {
                if (!s.isDispatched() && s.getDestination() != null
                        && s.getDestination().equalsIgnoreCase(b.getDropOffStop())) {
                    return s;
                }
            }
        }
        return null;
    }

    private void applyButtonVisual(ClarityButton btn, boolean enabled, Color activeBg, Color activeFg) {
        if (btn == null) {
            return;
        }
        btn.setEnabled(enabled);
        Color bg = enabled ? activeBg : new Color(0xE2E8F0);
        Color fg = enabled ? activeFg : new Color(0x64748B);
        btn.setBackground(bg);
        btn.setForeground(fg);
        try {
            btn.setBaseBackground(bg);
        } catch (Throwable ignored) {
        }
        btn.revalidate();
        btn.repaint();
    }

    private void syncCounterActionButtons() {
        if (tableCounter == null || modelCounter == null || btnConfirmIssue == null || btnCancelReject == null) {
            return;
        }
        int r = tableCounter.getSelectedRow();
        if (r < 0 || r >= modelCounter.getRowCount()) {
            applyButtonVisual(btnConfirmIssue, false, VanGoTheme.GO, Color.WHITE);
            applyButtonVisual(btnCancelReject, false, VanGoTheme.DANGER, Color.WHITE);
            return;
        }

        String refNo = String.valueOf(modelCounter.getValueAt(r, 0));
        Booking b = findBookingByRef(refNo);
        if (b == null) {
            applyButtonVisual(btnConfirmIssue, false, VanGoTheme.GO, Color.WHITE);
            applyButtonVisual(btnCancelReject, false, VanGoTheme.DANGER, Color.WHITE);
            return;
        }

        Schedule liveSch = resolveLiveSchedule(b);
        String st = normalizeBookingStatus(b.getStatus());
        String vanDest = liveSch != null ? liveSch.getDestination()
                : (b.getSchedule() != null ? b.getSchedule().getDestination() : "-");

        if (txtBookingDetails != null) {
            txtBookingDetails.setText(
                    "Reference No : " + b.getReferenceNo() + "\n"
                    + "Passenger    : " + b.getPassengerName() + "\n"
                    + "Van Route    : Ormoc City to " + vanDest + "\n"
                    + "Drop-Off Stop: " + b.getDropOffStop() + "\n"
                    + "Seats        : " + b.getSelectedSeats() + "\n"
                    + "Total Due    : ₱" + String.format("%.2f", b.getTotalAmount()) + "\n"
                    + "Status       : " + ("CONFIRMED".equals(st) ? "CONFIRMED & ISSUED" : "PENDING BOOKING AT COUNTER")
            );
        }

        boolean canConfirm = !"CONFIRMED".equalsIgnoreCase(st);
        boolean canCancel = (liveSch == null || !liveSch.isDispatched());

        applyButtonVisual(btnConfirmIssue, canConfirm, VanGoTheme.GO, Color.WHITE);
        applyButtonVisual(btnCancelReject, canCancel, VanGoTheme.DANGER, Color.WHITE);
    }

    private JPanel buildCounterTab() {
        txtLookupRef = VanGoModernUI.createStyledTextField("Enter Booking Ref No...");
        txtLookupRef.setPreferredSize(new Dimension(210, 38));
        txtLookupRef.addActionListener(e -> {
            refreshCounterTable(null);
            syncCounterActionButtons();
        });

        ClarityButton btnFind = new ClarityButton("Find Pass", VanGoTheme.NAVY, Color.WHITE, VanGoTheme.NAVY, 13);
        btnFind.setPreferredSize(new Dimension(120, 38));
        btnFind.addActionListener(e -> {
            refreshCounterTable(null);
            syncCounterActionButtons();
        });

        cbCounterStatusFilter = new JComboBox<>(new String[]{"Active & Confirmed", "Unconfirmed Only", "Confirmed Only", "All Bookings"});
        VanGoModernUI.styleComboBox(cbCounterStatusFilter);
        cbCounterStatusFilter.setPreferredSize(new Dimension(190, 38));
        cbCounterStatusFilter.addActionListener(e -> {
            refreshCounterTable(null);
            syncCounterActionButtons();
        });

        ClarityButton btnRefresh = new ClarityButton("↻ Refresh", VanGoTheme.SURFACE, VanGoTheme.NAVY, VanGoTheme.BORDER, 13);
        btnRefresh.setPreferredSize(new Dimension(115, 38));
        btnRefresh.addActionListener(e -> {
            String ref = getSelectedCounterRef();
            syncQuietly();
            refreshCounterTable(ref);
            syncCounterActionButtons();
        });

        JPanel filterRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        filterRow.setOpaque(false);
        JLabel lblLookup = new JLabel("Lookup Ref:");
        lblLookup.setFont(VanGoTheme.font(13, Font.BOLD));
        lblLookup.setForeground(VanGoTheme.NAVY);
        filterRow.add(lblLookup);
        filterRow.add(txtLookupRef);
        filterRow.add(btnFind);
        filterRow.add(cbCounterStatusFilter);
        filterRow.add(btnRefresh);

        modelCounter = tableModel("Ref No.", "Passenger", "Destination", "Seats", "Total Due", "Status");
        tableCounter = styledTable(modelCounter);

        txtBookingDetails = new JTextArea("Select a booking row on the left or search by Reference No. to inspect and confirm booking.");
        txtBookingDetails.setEditable(false);
        txtBookingDetails.setLineWrap(true);
        txtBookingDetails.setWrapStyleWord(true);
        txtBookingDetails.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        txtBookingDetails.setBackground(VanGoTheme.SURFACE_ALT);
        txtBookingDetails.setBorder(new EmptyBorder(14, 16, 14, 16));

        btnConfirmIssue = new ClarityButton("Confirm Booking & Issue Ticket", VanGoTheme.GO, Color.WHITE, VanGoTheme.GO, 13);
        btnConfirmIssue.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        btnConfirmIssue.setEnabled(false);

        btnCancelReject = new ClarityButton("Cancel / Reject Booking", VanGoTheme.DANGER, Color.WHITE, VanGoTheme.DANGER, 13);
        btnCancelReject.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        btnCancelReject.setEnabled(false);

        tableCounter.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                syncCounterActionButtons();
            }
        });

        tableCounter.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                int row = tableCounter.rowAtPoint(e.getPoint());
                if (row >= 0 && row < modelCounter.getRowCount()) {
                    tableCounter.setRowSelectionInterval(row, row);
                    syncCounterActionButtons();
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                int row = tableCounter.rowAtPoint(e.getPoint());
                if (row >= 0 && row < modelCounter.getRowCount()) {
                    if (tableCounter.getSelectedRow() != row) {
                        tableCounter.setRowSelectionInterval(row, row);
                    }
                    syncCounterActionButtons();
                }
            }
        });

        btnConfirmIssue.addActionListener(e -> {
            String ref = getSelectedCounterRef();
            if (ref == null) {
                return;
            }
            syncQuietly();
            Booking b = findBookingByRef(ref);
            if (b != null) {
                b.setStatus("CONFIRMED");
                persistState();
                refreshAdminTables(b.getReferenceNo());
                syncCounterActionButtons();
                KioskDialogs.info(this, "Booking Confirmed", "Ticket confirmed and issued for " + b.getReferenceNo() + ".");
            }
        });

        btnCancelReject.addActionListener(e -> {
            String ref = getSelectedCounterRef();
            if (ref == null) {
                return;
            }
            syncQuietly();
            Booking b = findBookingByRef(ref);
            if (b != null && KioskDialogs.confirm(
                    this,
                    "Cancel / Reject Booking",
                    "Release seats and remove booking " + b.getReferenceNo() + "?",
                    "Cancel Booking",
                    "Keep"
            )) {
                Schedule s = resolveLiveSchedule(b);
                if (s != null && b.getSelectedSeats() != null) {
                    b.getSelectedSeats().forEach(s::releaseSeat);
                }
                bookingDatabase.remove(b.getReferenceNo());
                bookingDatabase.remove(ref);
                persistState();
                refreshAllViews(null);
                syncCounterActionButtons();
            }
        });

        JPanel left = new JPanel(new BorderLayout(0, 12));
        left.setOpaque(false);
        left.add(filterRow, BorderLayout.NORTH);
        left.add(VanGoModernUI.wrapTable(tableCounter), BorderLayout.CENTER);

        JPanel btns = new JPanel();
        btns.setLayout(new BoxLayout(btns, BoxLayout.Y_AXIS));
        btns.setOpaque(false);
        btns.add(btnConfirmIssue);
        btns.add(Box.createRigidArea(new Dimension(0, 10)));
        btns.add(btnCancelReject);

        JLabel lblDetails = new JLabel("Booking Details");
        lblDetails.setFont(VanGoTheme.h3());
        lblDetails.setForeground(VanGoTheme.NAVY);

        JPanel right = VanGoModernUI.createRoundedCard(20, 22);
        right.setLayout(new BorderLayout(0, 12));
        right.setPreferredSize(new Dimension(360, 0));
        right.add(lblDetails, BorderLayout.NORTH);
        right.add(new JScrollPane(txtBookingDetails), BorderLayout.CENTER);
        right.add(btns, BorderLayout.SOUTH);

        JPanel panel = new JPanel(new BorderLayout(18, 0));
        panel.setBorder(new EmptyBorder(16, 16, 16, 16));
        panel.setOpaque(false);
        panel.add(left, BorderLayout.CENTER);
        panel.add(right, BorderLayout.EAST);
        return panel;
    }

    private JPanel buildReportsTab() {
        cbReportPeriod = new JComboBox<>(new String[]{"This Month", "All Time"});
        VanGoModernUI.styleComboBox(cbReportPeriod);
        cbReportPeriod.setPreferredSize(new Dimension(150, 38));
        cbReportPeriod.addActionListener(e -> refreshReportsTab());

        cbReportGroupBy = new JComboBox<>(new String[]{"By Destination Route", "By Driver Performance", "By Vehicle / Fleet"});
        VanGoModernUI.styleComboBox(cbReportGroupBy);
        cbReportGroupBy.setPreferredSize(new Dimension(210, 38));
        cbReportGroupBy.addActionListener(e -> refreshReportsTab());

        ClarityButton btnRefresh = new ClarityButton("↻ Refresh", VanGoTheme.SURFACE, VanGoTheme.NAVY, VanGoTheme.BORDER, 13);
        btnRefresh.setPreferredSize(new Dimension(115, 38));
        btnRefresh.addActionListener(e -> {
            syncQuietly();
            refreshReportsTab();
        });

        lblReportShowing = new JLabel("Showing: " + LocalDate.now().format(DateTimeFormatter.ofPattern("MMMM yyyy")));
        lblReportShowing.setFont(VanGoTheme.font(13, Font.BOLD));
        lblReportShowing.setForeground(VanGoTheme.ORANGE);

        JPanel controlsLeft = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        controlsLeft.setOpaque(false);
        controlsLeft.add(new JLabel("Period:"));
        controlsLeft.add(cbReportPeriod);
        controlsLeft.add(new JLabel("Group By:"));
        controlsLeft.add(cbReportGroupBy);
        controlsLeft.add(btnRefresh);

        JPanel topBar = new JPanel(new BorderLayout());
        topBar.setOpaque(false);
        topBar.add(controlsLeft, BorderLayout.WEST);
        topBar.add(lblReportShowing, BorderLayout.EAST);

        lblReportRevenue = new JLabel("₱0.00");
        lblReportDispatched = new JLabel("0");
        lblReportPassengers = new JLabel("0");
        lblReportCancelRate = new JLabel("0% (0/0)");

        JPanel rKpis = new JPanel(new GridLayout(1, 4, 14, 0));
        rKpis.setOpaque(false);
        rKpis.setPreferredSize(new Dimension(0, 92));
        rKpis.add(statCard("CONFIRMED REVENUE", lblReportRevenue, "paid & issued tickets", VanGoTheme.GO));
        rKpis.add(statCard("DISPATCHED TRIPS", lblReportDispatched, "completed departures", VanGoTheme.NAVY));
        rKpis.add(statCard("CONFIRMED PASSENGERS", lblReportPassengers, "total seats sold", VanGoTheme.ORANGE));
        rKpis.add(statCard("CANCELLATION RATE", lblReportCancelRate, "cancelled vs. total", VanGoTheme.DANGER));

        modelReports = tableModel("Destination Route", "Dispatched Trips", "Confirmed Seats", "Cancelled Bookings", "Confirmed Revenue");
        tableReports = styledTable(modelReports);

        JPanel topStack = new JPanel();
        topStack.setLayout(new BoxLayout(topStack, BoxLayout.Y_AXIS));
        topStack.setOpaque(false);
        topStack.add(topBar);
        topStack.add(Box.createRigidArea(new Dimension(0, 12)));
        topStack.add(rKpis);

        JPanel panel = new JPanel(new BorderLayout(0, 14));
        panel.setBorder(new EmptyBorder(16, 16, 16, 16));
        panel.setOpaque(false);
        panel.add(topStack, BorderLayout.NORTH);
        panel.add(VanGoModernUI.wrapTable(tableReports), BorderLayout.CENTER);
        return panel;
    }

    private void refreshReportsTab() {
        if (modelReports == null) {
            return;
        }
        int prevRow = tableReports != null ? tableReports.getSelectedRow() : -1;
        String period = cbReportPeriod != null ? String.valueOf(cbReportPeriod.getSelectedItem()) : "This Month";
        String groupBy = cbReportGroupBy != null ? String.valueOf(cbReportGroupBy.getSelectedItem()) : "By Destination Route";
        String curYM = YearMonth.now().toString();
        if (lblReportShowing != null) {
            lblReportShowing.setText("Showing: " + ("This Month".equals(period) ? LocalDate.now().format(DateTimeFormatter.ofPattern("MMMM yyyy")) : "All Time"));
        }

        double confirmedRevenue = 0.0;
        int dispatchedTrips = 0;
        int confirmedSeats = 0;
        int cancelledCount = 0;
        int totalBookings = bookingDatabase.size();

        Map<String, int[]> counts = new LinkedHashMap<>();
        Map<String, Double> revenues = new LinkedHashMap<>();

        if ("By Driver Performance".equals(groupBy)) {
            modelReports.setColumnIdentifiers(new Object[]{"Driver", "Dispatched Trips", "Confirmed Seats", "Cancelled Bookings", "Confirmed Revenue"});
            for (Driver d : drivers) {
                counts.put(d.getName(), new int[3]);
                revenues.put(d.getName(), 0.0);
            }
        } else if ("By Vehicle / Fleet".equals(groupBy)) {
            modelReports.setColumnIdentifiers(new Object[]{"Vehicle / Fleet", "Dispatched Trips", "Confirmed Seats", "Cancelled Bookings", "Confirmed Revenue"});
            for (Van v : vans) {
                String key = vanText(v);
                counts.put(key, new int[3]);
                revenues.put(key, 0.0);
            }
        } else {
            modelReports.setColumnIdentifiers(new Object[]{"Destination Route", "Dispatched Trips", "Confirmed Seats", "Cancelled Bookings", "Confirmed Revenue"});
            for (String dest : RouteCorridor.getKnownDestinations()) {
                String key = "Ormoc City to " + dest;
                counts.put(key, new int[3]);
                revenues.put(key, 0.0);
            }
        }

        for (Schedule s : schedules) {
            boolean matchesPeriod = !"This Month".equals(period) || s.getDispatchedAt() == null || s.getDispatchedAt().isBlank() || s.getDispatchedAt().startsWith(curYM);
            if (s.isDispatched() && matchesPeriod) {
                dispatchedTrips++;
                String key = keyForSchedule(s, groupBy);
                counts.computeIfAbsent(key, k -> new int[3])[0]++;
            }
        }

        for (Booking b : bookingDatabase.values()) {
            String st = normalizeBookingStatus(b.getStatus());
            int seatCount = b.getSelectedSeats() != null ? b.getSelectedSeats().size() : 0;
            String key = keyForBooking(b, groupBy);
            counts.computeIfAbsent(key, k -> new int[3]);
            revenues.putIfAbsent(key, 0.0);
            if ("CONFIRMED".equalsIgnoreCase(st)) {
                confirmedRevenue += b.getTotalAmount();
                confirmedSeats += seatCount;
                counts.get(key)[1] += seatCount;
                revenues.put(key, revenues.get(key) + b.getTotalAmount());
            } else if (st.contains("CANCEL") || st.contains("REJECT")) {
                cancelledCount++;
                counts.get(key)[2]++;
            }
        }

        modelReports.setRowCount(0);
        for (Map.Entry<String, int[]> e : counts.entrySet()) {
            String k = e.getKey();
            int[] arr = e.getValue();
            double rev = revenues.getOrDefault(k, 0.0);
            modelReports.addRow(new Object[]{k, arr[0], arr[1], arr[2], "₱" + String.format("%.2f", rev)});
        }
        restoreSelection(tableReports, prevRow);

        if (lblReportRevenue != null) {
            lblReportRevenue.setText("₱" + String.format("%.2f", confirmedRevenue));
        }
        if (lblReportDispatched != null) {
            lblReportDispatched.setText(String.valueOf(dispatchedTrips));
        }
        if (lblReportPassengers != null) {
            lblReportPassengers.setText(String.valueOf(confirmedSeats));
        }
        if (lblReportCancelRate != null) {
            int pct = totalBookings == 0 ? 0 : Math.round(cancelledCount * 100f / totalBookings);
            lblReportCancelRate.setText(pct + "% (" + cancelledCount + "/" + totalBookings + ")");
        }
    }

    private String keyForSchedule(Schedule s, String groupBy) {
        if ("By Driver Performance".equals(groupBy)) {
            return driverText(s.getVan());
        }
        if ("By Vehicle / Fleet".equals(groupBy)) {
            return vanText(s.getVan());
        }
        return "Ormoc City to " + s.getDestination();
    }

    private String keyForBooking(Booking b, String groupBy) {
        Schedule s = resolveLiveSchedule(b);
        if ("By Driver Performance".equals(groupBy)) {
            return s != null ? driverText(s.getVan()) : "Unassigned";
        }
        if ("By Vehicle / Fleet".equals(groupBy)) {
            return s != null ? vanText(s.getVan()) : "Unassigned";
        }
        String stop = (b.getDropOffStop() != null && !b.getDropOffStop().isBlank()) ? b.getDropOffStop() : (s != null ? s.getDestination() : "Unknown");
        return "Ormoc City to " + stop;
    }

    private JPanel buildDispatchLogTab() {
        modelDispatchLog = tableModel("Trip ID", "Destination", "Dispatch Rule", "Vehicle", "Driver", "Dispatched At", "Corridor");
        JPanel p = new JPanel(new BorderLayout());
        p.setBorder(new EmptyBorder(16, 16, 16, 16));
        p.setOpaque(false);
        p.add(VanGoModernUI.wrapTable(styledTable(modelDispatchLog)), BorderLayout.CENTER);
        return p;
    }

    private JPanel buildSchedulesTab() {
        modelSchedules = tableModel("ID", "Destination", "Queue #", "Queue Date", "Dispatch Rule", "End Fare", "Assigned Van", "Driver");
        JPanel p = new JPanel(new BorderLayout());
        p.setBorder(new EmptyBorder(16, 16, 16, 16));
        p.setOpaque(false);
        p.add(VanGoModernUI.wrapTable(styledTable(modelSchedules)), BorderLayout.CENTER);
        return p;
    }

    private JPanel buildStopFaresTab() {
        modelStopFares = tableModel("Origin Terminal", "Drop-Off Stop", "Fare per Seat (PHP)");
        JTable table = styledTable(modelStopFares);
        JPanel side = VanGoModernUI.createRoundedCard(20, 22);
        side.setLayout(new BoxLayout(side, BoxLayout.Y_AXIS));
        side.setPreferredSize(new Dimension(280, 0));

        ClarityButton btnAdd = new ClarityButton("+ Add Stop Fare", VanGoTheme.ORANGE, Color.WHITE, VanGoTheme.ORANGE, 13);
        btnAdd.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        btnAdd.addActionListener(e -> editStopFareDialog(null));

        ClarityButton btnEdit = new ClarityButton("Edit Selected Stop Fare", VanGoTheme.NAVY, Color.WHITE, VanGoTheme.NAVY, 13);
        btnEdit.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        btnEdit.addActionListener(e -> {
            int r = table.getSelectedRow();
            if (r >= 0) {
                editStopFareDialog((String) modelStopFares.getValueAt(r, 1));
            }
        });

        side.add(btnAdd);
        side.add(Box.createRigidArea(new Dimension(0, 10)));
        side.add(btnEdit);

        JPanel panel = new JPanel(new BorderLayout(16, 0));
        panel.setBorder(new EmptyBorder(16, 16, 16, 16));
        panel.setOpaque(false);
        panel.add(VanGoModernUI.wrapTable(table), BorderLayout.CENTER);
        panel.add(side, BorderLayout.EAST);
        return panel;
    }

    private void editStopFareDialog(String existingStop) {
        JTextField txtStop = VanGoModernUI.createStyledTextField("");
        JTextField txtFare = VanGoModernUI.createStyledTextField("");
        if (existingStop != null) {
            txtStop.setText(existingStop);
            txtStop.setEditable(false);
            txtFare.setText(String.format("%.2f", getFareForStop(existingStop)));
        }
        JPanel form = new JPanel();
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.add(new JLabel("Drop-Off Stop:"));
        form.add(txtStop);
        form.add(Box.createRigidArea(new Dimension(0, 10)));
        form.add(new JLabel("Fare (PHP):"));
        form.add(txtFare);

        if (!KioskDialogs.panelDialog(this, existingStop != null ? "Edit Stop Fare" : "Add Stop Fare", "TARIFF", form, "Save Fare")) {
            return;
        }
        try {
            String stop = txtStop.getText().trim();
            double val = Double.parseDouble(txtFare.getText().trim());
            if (stop.isEmpty() || val <= 0) {
                return;
            }
            stopFares.put(stop, val);
            schedules.stream().filter(s -> s.getDestination().equalsIgnoreCase(stop)).forEach(s -> s.setFare(val));
            persistState();
            refreshAdminTables(null);
            renderScheduleCards();
        } catch (NumberFormatException ignored) {
            KioskDialogs.warn(this, "Invalid Fare", "Enter a valid number greater than 0.");
        }
    }

    private JPanel buildVansTab() {
        modelVans = tableModel("ID", "Model", "Plate Number", "Capacity", "Driver");
        JTable table = styledTable(modelVans);
        JPanel side = VanGoModernUI.createRoundedCard(20, 22);
        side.setLayout(new BoxLayout(side, BoxLayout.Y_AXIS));
        side.setPreferredSize(new Dimension(280, 0));

        ClarityButton btnAdd = new ClarityButton("+ Add Van", VanGoTheme.ORANGE, Color.WHITE, VanGoTheme.ORANGE, 13);
        btnAdd.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        btnAdd.addActionListener(e -> editVanDialog(null));

        ClarityButton btnEdit = new ClarityButton("Edit Selected Van", VanGoTheme.NAVY, Color.WHITE, VanGoTheme.NAVY, 13);
        btnEdit.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        btnEdit.addActionListener(e -> {
            int r = table.getSelectedRow();
            if (r >= 0) {
                editVanDialog(findVanById((String) modelVans.getValueAt(r, 0)));
            }
        });

        side.add(btnAdd);
        side.add(Box.createRigidArea(new Dimension(0, 10)));
        side.add(btnEdit);

        JPanel panel = new JPanel(new BorderLayout(16, 0));
        panel.setBorder(new EmptyBorder(16, 16, 16, 16));
        panel.setOpaque(false);
        panel.add(VanGoModernUI.wrapTable(table), BorderLayout.CENTER);
        panel.add(side, BorderLayout.EAST);
        return panel;
    }

    private void editVanDialog(Van existing) {
        if (drivers.isEmpty()) {
            KioskDialogs.warn(this, "No Drivers", "Add a driver first.");
            return;
        }
        JComboBox<String> cbModel = new JComboBox<>(new String[]{MODEL_HIACE_COMMUTER, MODEL_HIACE_DELUXE, MODEL_NISSAN_NV350, MODEL_NISSAN_URVAN});
        VanGoModernUI.styleComboBox(cbModel);
        JTextField txtPlate = VanGoModernUI.createStyledTextField("");
        JTextField txtCap = VanGoModernUI.createStyledTextField("");
        JComboBox<Driver> cbDrv = new JComboBox<>(drivers.toArray(new Driver[0]));
        VanGoModernUI.styleComboBox(cbDrv);

        if (existing != null) {
            cbModel.setSelectedItem(existing.getModel());
            txtPlate.setText(existing.getPlateNumber());
            txtCap.setText(String.valueOf(existing.getCapacity()));
            if (existing.getDriver() != null) {
                cbDrv.setSelectedItem(findDriverById(existing.getDriver().getId()));
            }
        }

        JPanel form = new JPanel();
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.add(new JLabel("Model:"));
        form.add(cbModel);
        form.add(Box.createRigidArea(new Dimension(0, 8)));
        form.add(new JLabel("Plate:"));
        form.add(txtPlate);
        form.add(Box.createRigidArea(new Dimension(0, 8)));
        form.add(new JLabel("Capacity:"));
        form.add(txtCap);
        form.add(Box.createRigidArea(new Dimension(0, 8)));
        form.add(new JLabel("Driver:"));
        form.add(cbDrv);

        if (!KioskDialogs.panelDialog(this, existing != null ? "Edit Van" : "Add Van", "FLEET", form, "Save Van")) {
            return;
        }
        try {
            String model = (String) cbModel.getSelectedItem();
            String plate = txtPlate.getText().trim().toUpperCase(Locale.ROOT);
            int cap = Integer.parseInt(txtCap.getText().trim());
            Driver drv = (Driver) cbDrv.getSelectedItem();
            if (plate.isEmpty() || cap < 4 || cap > 30 || drv == null) {
                return;
            }
            String img = MODEL_HIACE_DELUXE.equalsIgnoreCase(model) ? VanLayout.IMG_DELUXE
                    : MODEL_NISSAN_NV350.equalsIgnoreCase(model) ? VanLayout.IMG_NV350
                    : MODEL_NISSAN_URVAN.equalsIgnoreCase(model) ? VanLayout.IMG_CARGO : VanLayout.IMG_COMMUTER;

            if (existing != null) {
                existing.setModel(model);
                existing.setPlateNumber(plate);
                existing.setCapacity(cap);
                existing.setDriver(drv);
                existing.setLayoutImagePath(img);
            } else {
                String id = nextId("VAN", vans.stream().map(Van::getId).toList());
                vans.add(new Van(id, model, plate, cap, drv, img));
            }
            persistState();
            refreshAdminTables(null);
            renderScheduleCards();
        } catch (NumberFormatException ignored) {
            KioskDialogs.warn(this, "Invalid Capacity", "Capacity must be a number.");
        }
    }

    private JPanel buildDriversTab() {
        modelDrivers = tableModel("ID", "Full Name", "License Number", "Phone");
        JTable table = styledTable(modelDrivers);
        JPanel side = VanGoModernUI.createRoundedCard(20, 22);
        side.setLayout(new BoxLayout(side, BoxLayout.Y_AXIS));
        side.setPreferredSize(new Dimension(280, 0));

        ClarityButton btnAdd = new ClarityButton("+ Add Driver", VanGoTheme.ORANGE, Color.WHITE, VanGoTheme.ORANGE, 13);
        btnAdd.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        btnAdd.addActionListener(e -> editDriverDialog(null));

        ClarityButton btnEdit = new ClarityButton("Edit Selected Driver", VanGoTheme.NAVY, Color.WHITE, VanGoTheme.NAVY, 13);
        btnEdit.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        btnEdit.addActionListener(e -> {
            int r = table.getSelectedRow();
            if (r >= 0) {
                editDriverDialog(findDriverById((String) modelDrivers.getValueAt(r, 0)));
            }
        });

        side.add(btnAdd);
        side.add(Box.createRigidArea(new Dimension(0, 10)));
        side.add(btnEdit);

        JPanel panel = new JPanel(new BorderLayout(16, 0));
        panel.setBorder(new EmptyBorder(16, 16, 16, 16));
        panel.setOpaque(false);
        panel.add(VanGoModernUI.wrapTable(table), BorderLayout.CENTER);
        panel.add(side, BorderLayout.EAST);
        return panel;
    }

    private void editDriverDialog(Driver existing) {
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
        form.add(new JLabel("Full Name:"));
        form.add(txtName);
        form.add(Box.createRigidArea(new Dimension(0, 8)));
        form.add(new JLabel("License:"));
        form.add(txtLic);
        form.add(Box.createRigidArea(new Dimension(0, 8)));
        form.add(new JLabel("Phone:"));
        form.add(txtPhone);

        if (!KioskDialogs.panelDialog(this, existing != null ? "Edit Driver" : "Add Driver", "DRIVER", form, "Save Driver")) {
            return;
        }
        String name = txtName.getText().trim();
        String lic = txtLic.getText().trim().toUpperCase(Locale.ROOT);
        String phone = txtPhone.getText().trim();
        if (name.isEmpty() || lic.isEmpty() || phone.isEmpty()) {
            return;
        }

        if (existing != null) {
            existing.setName(name);
            existing.setLicenseNo(lic);
            existing.setPhone(phone);
        } else {
            String id = nextId("DRV", drivers.stream().map(Driver::getId).toList());
            drivers.add(new Driver(id, name, lic, phone));
        }
        persistState();
        refreshAdminTables(null);
        refreshDriverLoginCombo();
    }

    // ==================== DRIVER CONSOLE ====================
    private JPanel buildDriverDashboardView() {
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(VanGoTheme.BG);
        root.add(createHeader("Driver Console", "Queue Lineup & Trip Status", false, null), BorderLayout.NORTH);

        lblDrvVehicle = new JLabel("Assigned Vehicle: -");
        lblDrvVehicle.setFont(VanGoTheme.font(20, Font.BOLD));
        lblDrvVehicle.setForeground(VanGoTheme.NAVY);
        lblDrvMeta = new JLabel("Plate: - | License: -");
        lblDrvMeta.setFont(VanGoTheme.body());
        lblDrvMeta.setForeground(VanGoTheme.TEXT_SECOND);
        lblDrvQueueStatus = new JLabel("Queue Status: -");
        lblDrvQueueStatus.setFont(VanGoTheme.font(12, Font.BOLD));

        cbDrvQueueDest = new JComboBox<>(new ArrayList<>(RouteCorridor.getKnownDestinations()).toArray(new String[0]));
        VanGoModernUI.styleComboBox(cbDrvQueueDest);
        cbDrvQueueDest.setPreferredSize(new Dimension(210, 40));
        cbDrvQueueDest.addActionListener(e -> refreshDriverRouteQueue());

        ClarityButton btnJoin = new ClarityButton("+ Join Route Queue", VanGoTheme.ORANGE, Color.WHITE, VanGoTheme.ORANGE, 13);
        btnJoin.setPreferredSize(new Dimension(185, 40));
        btnJoin.addActionListener(e -> handleJoinQueue());

        JPanel joinRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 4));
        joinRow.setOpaque(false);
        joinRow.add(new JLabel("Destination:"));
        joinRow.add(cbDrvQueueDest);
        joinRow.add(btnJoin);

        JPanel topInfo = new JPanel();
        topInfo.setLayout(new BoxLayout(topInfo, BoxLayout.Y_AXIS));
        topInfo.setOpaque(false);
        topInfo.add(lblDrvVehicle);
        topInfo.add(lblDrvMeta);
        topInfo.add(lblDrvQueueStatus);

        JPanel topCard = VanGoModernUI.createRoundedCard(20, 22);
        topCard.setLayout(new BorderLayout(12, 10));
        topCard.add(topInfo, BorderLayout.NORTH);
        topCard.add(joinRow, BorderLayout.SOUTH);

        driverTripsPanel = new JPanel();
        driverTripsPanel.setLayout(new BoxLayout(driverTripsPanel, BoxLayout.Y_AXIS));
        driverTripsPanel.setOpaque(false);

        lblDrvQueueTitle = new JLabel("Route Queue");
        lblDrvQueueTitle.setFont(VanGoTheme.h3());
        lblDrvQueueTitle.setForeground(VanGoTheme.NAVY);

        modelDrvRouteQueue = tableModel("Queue #", "Queue Date", "Van Model", "Plate No.", "Driver", "Load", "Status");
        JPanel rightQueue = VanGoModernUI.createRoundedCard(20, 22);
        rightQueue.setLayout(new BorderLayout(0, 10));
        rightQueue.add(lblDrvQueueTitle, BorderLayout.NORTH);
        rightQueue.add(VanGoModernUI.wrapTable(styledTable(modelDrvRouteQueue)), BorderLayout.CENTER);

        JPanel split = new JPanel(new GridLayout(1, 2, 16, 0));
        split.setOpaque(false);
        split.add(new JScrollPane(driverTripsPanel));
        split.add(rightQueue);

        JPanel body = new JPanel(new BorderLayout(0, 14));
        body.setBorder(new EmptyBorder(16, 22, 12, 22));
        body.setOpaque(false);
        body.add(topCard, BorderLayout.NORTH);
        body.add(split, BorderLayout.CENTER);

        ClarityButton btnSwitch = new ClarityButton("Switch Driver", VanGoTheme.SURFACE, VanGoTheme.NAVY, VanGoTheme.BORDER, 13);
        btnSwitch.addActionListener(e -> openDriverLogin());
        ClarityButton btnLand = new ClarityButton("Portal Landing", VanGoTheme.SURFACE, VanGoTheme.NAVY, VanGoTheme.BORDER, 13);
        btnLand.addActionListener(e -> {
            loggedInDriver = null;
            cardLayout.show(mainContainer, "PORTAL_LANDING");
        });
        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        footer.setOpaque(false);
        footer.add(btnSwitch);
        footer.add(btnLand);

        root.add(body, BorderLayout.CENTER);
        root.add(footer, BorderLayout.SOUTH);
        return root;
    }

    private void handleJoinQueue() {
        if (loggedInDriver == null) {
            return;
        }
        syncQuietly();
        Van van = getVanForDriver(loggedInDriver);
        if (van == null) {
            KioskDialogs.warn(this, "No Van Assigned", "Ask Admin to assign a van to your driver profile.");
            return;
        }
        String dest = (String) cbDrvQueueDest.getSelectedItem();
        if (dest == null) {
            return;
        }

        driverQueue.enqueueIfAbsent(dest, van);
        setQueueDate(dest, van, LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE));

        boolean exists = schedules.stream().anyMatch(s -> !s.isDispatched()
                && s.getDestination().equalsIgnoreCase(dest)
                && s.getVan() != null && s.getVan().getId().equalsIgnoreCase(van.getId()));
        if (!exists) {
            String id = nextId("SCH", schedules.stream().map(Schedule::getId).toList());
            schedules.add(new Schedule(id, dest, FILL_AND_DEPART_MODE, getFareForStop(dest), van));
        }
        persistState();
        refreshAllViews(null);
    }

    private void renderDriverDashboard() {
        if (loggedInDriver == null) {
            return;
        }
        Van van = getVanForDriver(loggedInDriver);
        lblDrvVehicle.setText(loggedInDriver.getName() + " — " + (van != null ? vanText(van) : "No Van Assigned"));
        lblDrvMeta.setText("License: " + loggedInDriver.getLicenseNo() + "  |  Phone: " + loggedInDriver.getPhone());

        List<String> active = new ArrayList<>();
        driverQueue.getAllQueues().forEach((dest, q) -> {
            int pos = driverQueue.positionOf(dest, van);
            if (pos > 0) {
                active.add(dest + " (#" + pos + "/" + q.size() + ")");
            }
        });
        lblDrvQueueStatus.setText(active.isEmpty() ? "Queue Status: Not lined up yet" : "Active Queue: " + String.join(" • ", active));
        lblDrvQueueStatus.setForeground(active.isEmpty() ? VanGoTheme.WARN : VanGoTheme.GO);

        driverTripsPanel.removeAll();
        if (van != null) {
            for (Schedule s : schedules) {
                if (s.getVan() == null || !s.getVan().getId().equalsIgnoreCase(van.getId())) {
                    continue;
                }
                int qPos = driverQueue.positionOf(s.getDestination(), van);
                boolean isLeader = (qPos == 1);
                int minEarly = (int) Math.ceil(s.getCapacity() * MIN_EARLY_LOAD_RATIO);

                JPanel card = VanGoModernUI.createRoundedCard(16, 16);
                card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
                JLabel lbl = new JLabel(s.getDestination() + " (" + s.getId() + ")" + (s.isDispatched() ? " [DISPATCHED]" : isLeader ? " [#1 BOARDING]" : ""));
                lbl.setFont(VanGoTheme.font(14, Font.BOLD));
                lbl.setForeground(VanGoTheme.NAVY);

                ClarityButton btnEarly = new ClarityButton(
                        s.isDispatched() ? "Dispatched" : (s.getDriverDepartureRequested() ? "Requested" : "Early Depart"),
                        VanGoTheme.WARN, Color.WHITE, VanGoTheme.WARN, 11
                );
                btnEarly.setEnabled(!s.isDispatched() && !s.getDriverDepartureRequested() && isLeader);
                btnEarly.addActionListener(e -> {
                    syncQuietly();
                    Schedule fresh = findScheduleById(s.getId());
                    if (fresh == null || fresh.isDispatched()) {
                        return;
                    }
                    if (fresh.getBookedCount() < minEarly) {
                        KioskDialogs.warn(this, "Minimum Load Not Reached", "At least " + minEarly + " passengers (70%) required.");
                        return;
                    }
                    fresh.setDriverDepartureRequested(true);
                    persistState();
                    refreshAdminTables(null);
                    renderDriverDashboard();
                    KioskDialogs.info(this, "Request Sent", "Early departure request sent to Admin.");
                });

                card.add(lbl);
                card.add(Box.createRigidArea(new Dimension(0, 6)));
                card.add(new JLabel("Load: " + s.getBookedCount() + " / " + s.getCapacity() + " (Min early: " + minEarly + ")"));
                card.add(Box.createRigidArea(new Dimension(0, 8)));
                card.add(btnEarly);
                card.setMaximumSize(new Dimension(Integer.MAX_VALUE, card.getPreferredSize().height + 8));
                driverTripsPanel.add(card);
                driverTripsPanel.add(Box.createRigidArea(new Dimension(0, 10)));
            }
        }
        refreshDriverRouteQueue();
        driverTripsPanel.revalidate();
        driverTripsPanel.repaint();
    }

    private void refreshDriverRouteQueue() {
        if (modelDrvRouteQueue == null || cbDrvQueueDest == null) {
            return;
        }
        String dest = (String) cbDrvQueueDest.getSelectedItem();
        if (dest == null) {
            return;
        }
        lblDrvQueueTitle.setText("Route Queue — " + dest);
        modelDrvRouteQueue.setRowCount(0);
        List<Van> q = driverQueue.getQueue(dest);
        for (int i = 0; i < q.size(); i++) {
            Van v = q.get(i);
            String load = "0 / " + v.getCapacity();
            boolean full = false;
            for (Schedule s : schedules) {
                if (!s.isDispatched() && s.getDestination().equalsIgnoreCase(dest) && s.getVan() != null && s.getVan().getId().equalsIgnoreCase(v.getId())) {
                    load = s.getBookedCount() + " / " + s.getCapacity();
                    full = s.isFull();
                    break;
                }
            }
            modelDrvRouteQueue.addRow(new Object[]{"#" + (i + 1), getQueueDate(dest, v), v.getModel(), v.getPlateNumber(), driverText(v), load, i == 0 ? (full ? "FULL" : "#1 BOARDING") : "STANDBY"});
        }
    }

    // ==================== REFRESH & HELPERS ====================
    private void refreshAdminTables(String preserveCounterRef) {
        if (modelSchedules != null) {
            int prevRow = tableSchedules != null ? tableSchedules.getSelectedRow() : -1;
            modelSchedules.setRowCount(0);
            for (Schedule s : schedules) {
                double f = getFareForStop(s.getDestination());
                s.setFare(f);
                int qPos = driverQueue.positionOf(s.getDestination(), s.getVan());
                modelSchedules.addRow(new Object[]{s.getId(), s.getDestination(), qPos > 0 ? "#" + qPos : "Dispatched",
                    getQueueDate(s.getDestination(), s.getVan()), s.getDepartureTime(), "₱" + String.format("%.2f", f), vanText(s.getVan()), driverText(s.getVan())});
            }
            restoreSelection(tableSchedules, prevRow);
        }
        if (modelStopFares != null) {
            int prevRow = tableStopFares != null ? tableStopFares.getSelectedRow() : -1;
            modelStopFares.setRowCount(0);
            stopFares.forEach((stop, val) -> modelStopFares.addRow(new Object[]{"Ormoc City", stop, "₱" + String.format("%.2f", val != null ? val : 0.0)}));
            restoreSelection(tableStopFares, prevRow);
        }
        if (modelVans != null) {
            int prevRow = tableVans != null ? tableVans.getSelectedRow() : -1;
            modelVans.setRowCount(0);
            vans.forEach(v -> modelVans.addRow(new Object[]{v.getId(), v.getModel(), v.getPlateNumber(), v.getCapacity(), driverText(v)}));
            restoreSelection(tableVans, prevRow);
        }
        if (modelDrivers != null) {
            int prevRow = tableDrivers != null ? tableDrivers.getSelectedRow() : -1;
            modelDrivers.setRowCount(0);
            drivers.forEach(d -> modelDrivers.addRow(new Object[]{d.getId(), d.getName(), d.getLicenseNo(), d.getPhone()}));
            restoreSelection(tableDrivers, prevRow);
        }
        if (modelQueue != null) {
            int prevRow = tableQueue != null ? tableQueue.getSelectedRow() : -1;
            modelQueue.setRowCount(0);
            String filter = cbAdminQueueFilter != null ? (String) cbAdminQueueFilter.getSelectedItem() : "All Routes (Masterlist)";
            driverQueue.getAllQueues().forEach((dest, q) -> {
                if (filter != null && !filter.startsWith("All Routes") && !filter.equalsIgnoreCase(dest)) {
                    return;
                }
                int pos = 1;
                for (Van v : q) {
                    String load = "0 / " + v.getCapacity();
                    boolean full = false;
                    for (Schedule s : schedules) {
                        if (!s.isDispatched() && s.getDestination().equalsIgnoreCase(dest) && s.getVan() != null && s.getVan().getId().equalsIgnoreCase(v.getId())) {
                            load = s.getBookedCount() + " / " + s.getCapacity();
                            full = s.isFull();
                            break;
                        }
                    }
                    modelQueue.addRow(new Object[]{dest, "#" + (pos++), getQueueDate(dest, v), v.getModel(), v.getPlateNumber(), driverText(v), load, pos == 2 ? (full ? "FULL" : "#1 BOARDING") : "STANDBY"});
                }
            });
            restoreSelection(tableQueue, prevRow);
        }
        if (modelDispatch != null) {
            int prevRow = tableDispatch != null ? tableDispatch.getSelectedRow() : -1;
            modelDispatch.setRowCount(0);
            for (Schedule s : schedules) {
                if (s.isDispatched()) {
                    continue;
                }
                int qPos = driverQueue.positionOf(s.getDestination(), s.getVan());
                String st = s.isFull() ? "FULL · READY" : s.getDriverDepartureRequested() ? "AWAITING APPROVAL" : qPos > 1 ? "STANDBY (#" + qPos + ")" : "• #1 BOARDING NOW";
                modelDispatch.addRow(new Object[]{s.getId(), s.getDestination(), qPos > 0 ? "#" + qPos : "-", getQueueDate(s.getDestination(), s.getVan()),
                    s.getBookedCount() + " / " + s.getCapacity(), vanText(s.getVan()), driverText(s.getVan()), st});
            }
            restoreSelection(tableDispatch, prevRow);
        }
        if (modelDispatchLog != null) {
            int prevRow = tableDispatchLog != null ? tableDispatchLog.getSelectedRow() : -1;
            modelDispatchLog.setRowCount(0);
            schedules.stream().filter(Schedule::isDispatched).forEach(s -> modelDispatchLog.addRow(new Object[]{
                s.getId(), s.getDestination(), s.getDepartureTime(), vanText(s.getVan()), driverText(s.getVan()), s.getDispatchedAt(), RouteCorridor.breadcrumb(s.getChosenRoute())
            }));
            restoreSelection(tableDispatchLog, prevRow);
        }
        refreshCounterTable(preserveCounterRef);
        refreshReportsTab();
        refreshAdminKpis();
    }

    private void refreshCounterTable(String preserveRef) {
        if (modelCounter == null) {
            return;
        }
        String targetRef = (preserveRef != null && !preserveRef.isBlank()) ? preserveRef : getSelectedCounterRef();
        int prevRow = tableCounter != null ? tableCounter.getSelectedRow() : -1;
        String rawText = txtLookupRef != null ? txtLookupRef.getText().trim() : "";
        String refQuery = (!rawText.isEmpty() && !rawText.equalsIgnoreCase("enter booking ref no..."))
                ? rawText.toLowerCase(Locale.ROOT) : "";
        String statusMode = cbCounterStatusFilter != null ? String.valueOf(cbCounterStatusFilter.getSelectedItem()) : "Active & Confirmed";
        modelCounter.setRowCount(0);
        for (Booking b : bookingDatabase.values()) {
            String vanDest = b.getSchedule() != null ? b.getSchedule().getDestination() : "";
            String stop = (b.getDropOffStop() != null && !b.getDropOffStop().isBlank()) ? b.getDropOffStop() : vanDest;
            String st = normalizeBookingStatus(b.getStatus());
            if ("Unconfirmed Only".equals(statusMode) && !"UNCONFIRMED".equalsIgnoreCase(st)) {
                continue;
            }
            if ("Confirmed Only".equals(statusMode) && !"CONFIRMED".equalsIgnoreCase(st)) {
                continue;
            }
            String hay = (b.getReferenceNo() + " " + b.getPassengerName() + " " + vanDest + " " + stop + " " + st).toLowerCase(Locale.ROOT);
            if (!refQuery.isEmpty() && !hay.contains(refQuery)) {
                continue;
            }
            modelCounter.addRow(new Object[]{
                b.getReferenceNo(),
                b.getPassengerName(),
                stop,
                b.getSelectedSeats() != null ? b.getSelectedSeats().toString() : "[]",
                "₱" + String.format("%.2f", b.getTotalAmount()),
                "CONFIRMED".equalsIgnoreCase(st) ? "CONFIRMED & ISSUED" : "PENDING BOOKING AT COUNTER"
            });
        }

        if (tableCounter != null && modelCounter.getRowCount() > 0) {
            if (!refQuery.isEmpty()) {
                tableCounter.setRowSelectionInterval(0, 0);
                tableCounter.scrollRectToVisible(tableCounter.getCellRect(0, 0, true));
            } else if (targetRef != null) {
                int matchedRow = -1;
                for (int i = 0; i < modelCounter.getRowCount(); i++) {
                    if (targetRef.equalsIgnoreCase(String.valueOf(modelCounter.getValueAt(i, 0)))) {
                        matchedRow = i;
                        break;
                    }
                }
                if (matchedRow >= 0) {
                    tableCounter.setRowSelectionInterval(matchedRow, matchedRow);
                } else {
                    restoreSelection(tableCounter, prevRow);
                }
            } else {
                restoreSelection(tableCounter, prevRow);
            }
            syncCounterActionButtons();
        } else {
            if (txtBookingDetails != null) {
                txtBookingDetails.setText("No matching bookings found.");
            }
            syncCounterActionButtons();
        }
    }

    private void refreshAdminKpis() {
        if (kpiTrips == null) {
            return;
        }
        int ready = 0, boarding = 0;
        for (Schedule s : schedules) {
            if (!s.isDispatched()) {
                if (s.isFull() || s.getDriverDepartureRequested()) {
                    ready++;
                }
                if (!s.isFull() && !s.getDriverDepartureRequested() && driverQueue.positionOf(s.getDestination(), s.getVan()) == 1) {
                    boarding++;
                }
            }
        }
        kpiTrips.setText(String.valueOf(schedules.size()));
        kpiReady.setText(String.valueOf(ready));
        kpiBoarding.setText(String.valueOf(boarding));
    }

    private void refreshDriverLoginCombo() {
        if (cbDriverLogin != null) {
            cbDriverLogin.setModel(new DefaultComboBoxModel<>(drivers.toArray(new Driver[0])));
        }
    }

    public double getFareForStop(String stop) {
        if (stop == null || stop.isBlank()) {
            return 0.0;
        }
        String t = stop.trim();
        String normT = t.replace(" (So. Leyte)", "").trim();
        for (Map.Entry<String, Double> e : stopFares.entrySet()) {
            String k = e.getKey().trim();
            if (k.equalsIgnoreCase(t) || k.replace(" (So. Leyte)", "").trim().equalsIgnoreCase(normT)) {
                return e.getValue() != null ? e.getValue() : 0.0;
            }
        }
        return 0.0;
    }

    private String normalizeBookingStatus(String raw) {
        if (raw == null || raw.isBlank()) {
            return "UNCONFIRMED";
        }
        String u = raw.trim().toUpperCase(Locale.ROOT);
        return (u.startsWith("CONFIRMED") || u.startsWith("PAID")) ? "CONFIRMED" : "UNCONFIRMED";
    }

    private String getQueueDate(String dest, Van v) {
        String key = (dest != null ? dest.trim().toUpperCase(Locale.ROOT) : "") + "|" + (v != null ? v.getId() : "");
        return queueDates.computeIfAbsent(key, k -> LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE));
    }

    private void setQueueDate(String dest, Van v, String date) {
        queueDates.put((dest != null ? dest.trim().toUpperCase(Locale.ROOT) : "") + "|" + (v != null ? v.getId() : ""), date);
    }

    private void removeQueueDate(String dest, Van v) {
        queueDates.remove((dest != null ? dest.trim().toUpperCase(Locale.ROOT) : "") + "|" + (v != null ? v.getId() : ""));
    }

    private Schedule findScheduleById(String id) {
        return id == null ? null : schedules.stream().filter(s -> id.equalsIgnoreCase(s.getId())).findFirst().orElse(null);
    }

    private Van findVanById(String id) {
        return id == null ? null : vans.stream().filter(v -> id.equalsIgnoreCase(v.getId())).findFirst().orElse(null);
    }

    private Van findVanByPlate(String plate) {
        return plate == null ? null : vans.stream().filter(v -> plate.equalsIgnoreCase(v.getPlateNumber())).findFirst().orElse(null);
    }

    private Driver findDriverById(String id) {
        return id == null ? null : drivers.stream().filter(d -> id.equalsIgnoreCase(d.getId())).findFirst().orElse(null);
    }

    private Van getVanForDriver(Driver d) {
        return d == null ? null : vans.stream().filter(v -> v.getDriver() != null && d.getId().equalsIgnoreCase(v.getDriver().getId())).findFirst().orElse(null);
    }

    private Schedule findNextInQueueSchedule(Schedule current) {
        if (current == null || current.getVan() == null) {
            return null;
        }
        List<Van> q = driverQueue.getQueue(current.getDestination());
        int idx = -1;
        for (int i = 0; i < q.size(); i++) {
            if (q.get(i).getId().equalsIgnoreCase(current.getVan().getId())) {
                idx = i;
                break;
            }
        }
        if (idx < 0) {
            return null;
        }
        for (int i = idx + 1; i < q.size(); i++) {
            String nextVanId = q.get(i).getId();
            for (Schedule s : schedules) {
                if (!s.isDispatched() && s.getDestination().equalsIgnoreCase(current.getDestination())
                        && s.getVan() != null && nextVanId.equalsIgnoreCase(s.getVan().getId())) {
                    return s;
                }
            }
        }
        return null;
    }

    private static String nextId(String prefix, List<String> existing) {
        int max = 0;
        for (String id : existing) {
            if (id != null && id.toUpperCase(Locale.ROOT).startsWith(prefix)) {
                String digits = id.substring(prefix.length()).replaceAll("\\D+", "");
                if (!digits.isEmpty()) {
                    max = Math.max(max, Integer.parseInt(digits));
                }
            }
        }
        return String.format(Locale.ROOT, "%s%0" + ("SCH".equals(prefix) ? 3 : 2) + "d", prefix, max + 1);
    }

    private static String vanText(Van v) {
        return v == null ? "Unassigned" : v.getModel() + " (" + v.getPlateNumber() + ")";
    }

    private static String driverText(Van v) {
        return (v != null && v.getDriver() != null) ? v.getDriver().getName() : "Unassigned";
    }

    private static void addMiniRow(JPanel parent, String key, String val) {
        JPanel r = new JPanel(new GridLayout(1, 2, 12, 0));
        r.setOpaque(false);

        JLabel k = new JLabel(key);
        k.setFont(VanGoTheme.font(12, Font.PLAIN));
        k.setForeground(VanGoTheme.TEXT_SECOND);

        String safeVal = (val != null && !val.isBlank()) ? val : "N/A";
        JLabel v = new JLabel(safeVal);
        v.setFont(VanGoTheme.font(12, Font.BOLD));
        v.setForeground(VanGoTheme.TEXT);
        v.setHorizontalAlignment(SwingConstants.RIGHT);
        v.setToolTipText(safeVal);

        r.add(k);
        r.add(v);
        r.setAlignmentX(Component.LEFT_ALIGNMENT);
        r.setMaximumSize(new Dimension(Integer.MAX_VALUE, 22));
        parent.add(r);
        parent.add(Box.createRigidArea(new Dimension(0, 3)));
    }

    private static JPanel statCard(String title, JLabel valLabel, String sub, Color accent) {
        JPanel card = VanGoModernUI.createRoundedCard(12, 14);
        card.setLayout(new BorderLayout(10, 0));
        JPanel bar = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setColor(accent);
                g2.fillRoundRect(0, 4, 5, getHeight() - 8, 5, 5);
                g2.dispose();
            }
        };
        bar.setOpaque(false);
        bar.setPreferredSize(new Dimension(8, 0));
        valLabel.setFont(VanGoTheme.font(20, Font.BOLD));
        valLabel.setForeground(VanGoTheme.NAVY);
        JPanel col = new JPanel();
        col.setLayout(new BoxLayout(col, BoxLayout.Y_AXIS));
        col.setOpaque(false);
        JLabel t = new JLabel(title.toUpperCase(Locale.ROOT));
        t.setFont(VanGoTheme.font(10, Font.BOLD));
        t.setForeground(VanGoTheme.TEXT_SECOND);
        JLabel s = new JLabel(sub);
        s.setFont(VanGoTheme.font(10, Font.PLAIN));
        s.setForeground(VanGoTheme.TEXT_TERT);
        col.add(t);
        col.add(valLabel);
        col.add(s);
        card.add(bar, BorderLayout.WEST);
        card.add(col, BorderLayout.CENTER);
        return card;
    }

    private static DefaultTableModel tableModel(String... cols) {
        return new DefaultTableModel(cols, 0) {
            @Override
            public boolean isCellEditable(int r, int c) {
                return false;
            }
        };
    }

    private JTable styledTable(DefaultTableModel m) {
        JTable t = new JTable(m);
        VanGoModernUI.styleTable(t);
        t.setSelectionBackground(new Color(0xE2E8F0));
        t.setSelectionForeground(VanGoTheme.NAVY);
        t.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                int row = t.rowAtPoint(e.getPoint());
                if (row >= 0 && row < t.getRowCount()) {
                    t.setRowSelectionInterval(row, row);
                }
            }
        });
        if (m == modelSchedules) {
            tableSchedules = t;
        } else if (m == modelVans) {
            tableVans = t;
        } else if (m == modelDrivers) {
            tableDrivers = t;
        } else if (m == modelQueue) {
            tableQueue = t;
        } else if (m == modelDispatch) {
            tableDispatch = t;
        } else if (m == modelDispatchLog) {
            tableDispatchLog = t;
        } else if (m == modelStopFares) {
            tableStopFares = t;
        } else if (m == modelCounter) {
            tableCounter = t;
        } else if (m == modelReports) {
            tableReports = t;
        }
        return t;
    }

    private static void restoreSelection(JTable table, int previousRow) {
        if (table == null) {
            return;
        }
        int count = table.getRowCount();
        if (count == 0) {
            return;
        }
        if (previousRow >= 0 && previousRow < count) {
            table.setRowSelectionInterval(previousRow, previousRow);
        }
    }

    // ==================== RECEIPT & DIALOG HELPER ====================
    private static final class KioskDialogs {

        static void info(Component parent, String title, String message) {
            VanGoModernUI.info(parent, title, message);
        }

        static void warn(Component parent, String title, String message) {
            VanGoModernUI.warn(parent, title, message);
        }

        static void error(Component parent, String title, String message) {
            VanGoModernUI.error(parent, title, message);
        }

        static boolean confirm(Component parent, String title, String message, String confirmLabel, String cancelLabel) {
            return VanGoModernUI.confirm(parent, title, message, confirmLabel, cancelLabel);
        }

        static String input(Component parent, String title, String prompt, String defaultValue) {
            return VanGoModernUI.promptInput(parent, title, prompt, defaultValue);
        }

        static boolean panelDialog(Component parent, String title, String badge, JComponent formPanel, String confirmLabel) {
            return VanGoModernUI.promptCustomPanel(parent, title, badge, formPanel, confirmLabel);
        }

        static void showBoardingPassReceipt(
                Component parent,
                String refNo,
                String routeDest,
                String dropOffStop,
                String vanInfo,
                String driverInfo,
                List<Integer> seats,
                double unitFare,
                double totalDue
        ) {
            Window owner = parent instanceof Window w ? w : SwingUtilities.getWindowAncestor(parent);
            JDialog dialog = new JDialog(owner, "VANGO OFFICIAL BOARDING RECEIPT", Dialog.ModalityType.APPLICATION_MODAL);
            dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
            dialog.setSize(470, 540);
            dialog.setLocationRelativeTo(owner);

            JPanel root = new JPanel(new BorderLayout(0, 14));
            root.setBackground(VanGoTheme.BG);
            root.setBorder(new EmptyBorder(18, 20, 18, 20));

            JPanel receiptCard = VanGoModernUI.createRoundedCard(18, 20);
            receiptCard.setLayout(new BoxLayout(receiptCard, BoxLayout.Y_AXIS));

            JLabel lblBadge = new JLabel("BOOKING CONFIRMED · PRESENT AT COUNTER");
            lblBadge.setFont(VanGoTheme.font(10, Font.BOLD));
            lblBadge.setForeground(VanGoTheme.GO);
            lblBadge.setAlignmentX(Component.LEFT_ALIGNMENT);

            JLabel lblHeader = new JLabel("VANGO EXPRESS BOARDING RECEIPT");
            lblHeader.setFont(VanGoTheme.font(18, Font.BOLD));
            lblHeader.setForeground(VanGoTheme.NAVY);
            lblHeader.setAlignmentX(Component.LEFT_ALIGNMENT);

            JLabel lblIssued = new JLabel("Issued: " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("MMM dd, yyyy hh:mm a")));
            lblIssued.setFont(VanGoTheme.font(11, Font.PLAIN));
            lblIssued.setForeground(VanGoTheme.TEXT_SECOND);
            lblIssued.setAlignmentX(Component.LEFT_ALIGNMENT);

            JTextArea receiptArea = new JTextArea();
            receiptArea.setEditable(false);
            receiptArea.setOpaque(false);
            receiptArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
            receiptArea.setForeground(VanGoTheme.TEXT);
            receiptArea.setBorder(new EmptyBorder(10, 0, 8, 0));
            receiptArea.setText(
                    "----------------------------------------\n"
                    + "Booking Ref No : " + refNo + "\n"
                    + "Status         : PENDING PAYMENT AT COUNTER\n"
                    + "Route Line     : Ormoc City to " + routeDest + "\n"
                    + "Drop-Off Stop  : " + dropOffStop + "\n"
                    + "Vehicle        : " + vanInfo + "\n"
                    + "Driver         : " + driverInfo + "\n"
                    + "Seats (" + seats.size() + ")      : " + seats + "\n"
                    + "Fare / Seat    : ₱" + String.format("%.2f", unitFare) + "\n"
                    + "----------------------------------------\n"
                    + "TOTAL DUE      : ₱" + String.format("%.2f", totalDue) + "\n"
                    + "----------------------------------------"
            );
            receiptArea.setAlignmentX(Component.LEFT_ALIGNMENT);

            receiptCard.add(lblBadge);
            receiptCard.add(Box.createRigidArea(new Dimension(0, 3)));
            receiptCard.add(lblHeader);
            receiptCard.add(Box.createRigidArea(new Dimension(0, 2)));
            receiptCard.add(lblIssued);
            receiptCard.add(Box.createRigidArea(new Dimension(0, 8)));
            receiptCard.add(receiptArea);

            ClarityButton btnDone = new ClarityButton("Done & Return to Kiosk", VanGoTheme.ORANGE, Color.WHITE, VanGoTheme.ORANGE, 14);
            btnDone.setPreferredSize(new Dimension(230, 44));
            btnDone.addActionListener(e -> dialog.dispose());

            JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
            footer.setOpaque(false);
            footer.add(btnDone);

            root.add(receiptCard, BorderLayout.CENTER);
            root.add(footer, BorderLayout.SOUTH);

            dialog.setContentPane(root);
            dialog.setVisible(true);
        }
    }

    // ==================== DOMAIN MODELS ====================
    public static class Driver {

        private final String id;
        private String name, licenseNo, phone;

        public Driver(String id, String name, String licenseNo, String phone) {
            this.id = id;
            this.name = name;
            this.licenseNo = licenseNo;
            this.phone = phone;
        }

        public String getId() {
            return id;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public String getLicenseNo() {
            return licenseNo;
        }

        public void setLicenseNo(String licenseNo) {
            this.licenseNo = licenseNo;
        }

        public String getPhone() {
            return phone;
        }

        public void setPhone(String phone) {
            this.phone = phone;
        }

        @Override
        public String toString() {
            return name + " (" + id + ")";
        }
    }

    public static class Van {

        private final String id;
        private String model, plateNumber, layoutImagePath;
        private int capacity, tripsCompleted;
        private Driver driver;

        public Van(String id, String model, String plateNumber, int capacity, Driver driver, String layoutImagePath) {
            this.id = id;
            this.model = model;
            this.plateNumber = plateNumber;
            this.capacity = capacity;
            this.driver = driver;
            this.layoutImagePath = layoutImagePath;
        }

        public String getId() {
            return id;
        }

        public String getModel() {
            return model;
        }

        public void setModel(String model) {
            this.model = model;
        }

        public String getPlateNumber() {
            return plateNumber;
        }

        public void setPlateNumber(String plateNumber) {
            this.plateNumber = plateNumber;
        }

        public int getCapacity() {
            return capacity;
        }

        public void setCapacity(int capacity) {
            this.capacity = capacity;
        }

        public Driver getDriver() {
            return driver;
        }

        public void setDriver(Driver driver) {
            this.driver = driver;
        }

        public String getLayoutImagePath() {
            return layoutImagePath;
        }

        public void setLayoutImagePath(String layoutImagePath) {
            this.layoutImagePath = layoutImagePath;
        }

        public int getTripsCompleted() {
            return tripsCompleted;
        }

        public void incrementTripsCompleted() {
            this.tripsCompleted++;
        }

        @Override
        public String toString() {
            return model + " (" + plateNumber + ")";
        }
    }

    public static class Schedule {

        public enum DispatchState {
            SCHEDULED, PENDING_APPROVAL, DISPATCHED
        }
        private final String id, destination, departureTime;
        private double fare;
        private final Van van;
        private final Set<Integer> bookedSeats = new HashSet<>();
        private List<String> chosenRoute;
        private boolean dispatched = false, driverDepartureRequested = false;
        private DispatchState state = DispatchState.SCHEDULED;
        private String rejectionReason = "", dispatchedAt = "";

        public Schedule(String id, String destination, String departureTime, double fare, Van van) {
            this.id = id;
            this.destination = destination;
            this.departureTime = departureTime;
            this.fare = fare;
            this.van = van;
            this.chosenRoute = RouteCorridor.getCanonicalRoute(destination);
        }

        public String getId() {
            return id;
        }

        public String getDestination() {
            return destination;
        }

        public String getDepartureTime() {
            return departureTime;
        }

        public double getFare() {
            return fare;
        }

        public void setFare(double fare) {
            this.fare = fare;
        }

        public Van getVan() {
            return van;
        }

        public int getCapacity() {
            return van != null ? van.getCapacity() : 0;
        }

        public int getBookedCount() {
            return bookedSeats.size();
        }

        public boolean isFull() {
            return van != null && bookedSeats.size() >= van.getCapacity();
        }

        public boolean isSeatBooked(int seat) {
            return bookedSeats.contains(seat);
        }

        public void bookSeat(int seat) {
            bookedSeats.add(seat);
        }

        public void releaseSeat(int seat) {
            bookedSeats.remove(seat);
        }

        public List<String> getChosenRoute() {
            return chosenRoute;
        }

        public void setChosenRoute(List<String> chosenRoute) {
            this.chosenRoute = chosenRoute;
        }

        public boolean isDispatched() {
            return dispatched;
        }

        public void setDispatched(boolean dispatched) {
            this.dispatched = dispatched;
            if (dispatched) {
                this.state = DispatchState.DISPATCHED;
            }
        }

        public boolean getDriverDepartureRequested() {
            return driverDepartureRequested;
        }

        public void setDriverDepartureRequested(boolean req) {
            this.driverDepartureRequested = req;
            if (req && !dispatched) {
                this.state = DispatchState.PENDING_APPROVAL;
            }
        }

        public DispatchState getState() {
            return state;
        }

        public void setState(DispatchState state) {
            this.state = state;
        }

        public String getRejectionReason() {
            return rejectionReason;
        }

        public void setRejectionReason(String rejectionReason) {
            this.rejectionReason = rejectionReason;
        }

        public String getDispatchedAt() {
            return dispatchedAt;
        }

        public void setDispatchedAt(String dispatchedAt) {
            this.dispatchedAt = dispatchedAt;
        }
    }

    public static class Booking {

        private final String referenceNo, passengerName, passengerContact, dropOffStop;
        private final Schedule schedule;
        private final List<Integer> selectedSeats;
        private final double unitFare, totalAmount;
        private String status = "UNCONFIRMED";

        public Booking(String referenceNo, Schedule schedule, List<Integer> selectedSeats,
                String passengerName, String passengerContact, double totalAmount) {
            this(referenceNo, schedule, selectedSeats, passengerName, passengerContact,
                    schedule != null ? schedule.getDestination() : "",
                    (selectedSeats != null && !selectedSeats.isEmpty()) ? (totalAmount / selectedSeats.size()) : 0.0,
                    totalAmount);
        }

        public Booking(String referenceNo, Schedule schedule, List<Integer> selectedSeats,
                String passengerName, String passengerContact, String dropOffStop, double unitFare, double totalAmount) {
            this.referenceNo = referenceNo;
            this.schedule = schedule;
            this.selectedSeats = selectedSeats;
            this.passengerName = passengerName;
            this.passengerContact = passengerContact;
            this.dropOffStop = dropOffStop;
            this.unitFare = unitFare;
            this.totalAmount = totalAmount;
        }

        public String getReferenceNo() {
            return referenceNo;
        }

        public Schedule getSchedule() {
            return schedule;
        }

        public List<Integer> getSelectedSeats() {
            return selectedSeats;
        }

        public String getPassengerName() {
            return passengerName;
        }

        public String getPassengerContact() {
            return passengerContact;
        }

        public String getDropOffStop() {
            return dropOffStop;
        }

        public double getUnitFare() {
            return unitFare;
        }

        public double getTotalAmount() {
            return totalAmount;
        }

        public String getStatus() {
            return status;
        }

        public void setStatus(String status) {
            this.status = status;
        }
    }

    public static class DriverQueue {

        private final Map<String, Deque<Van>> queues = new LinkedHashMap<>();

        private String norm(String dest) {
            return dest == null ? "" : dest.trim().toUpperCase(Locale.ROOT);
        }

        public void enqueueIfAbsent(String dest, Van van) {
            if (dest == null || dest.isBlank() || van == null || van.getId() == null) {
                return;
            }
            Deque<Van> q = queues.computeIfAbsent(norm(dest), k -> new ArrayDeque<>());
            if (q.stream().noneMatch(v -> van.getId().equalsIgnoreCase(v.getId()))) {
                q.addLast(van);
            }
        }

        public Van peek(String dest) {
            Deque<Van> q = queues.get(norm(dest));
            return (q == null || q.isEmpty()) ? null : q.peekFirst();
        }

        public Van dequeue(String dest) {
            Deque<Van> q = queues.get(norm(dest));
            return (q == null || q.isEmpty()) ? null : q.pollFirst();
        }

        public void removeVan(String dest, Van van) {
            if (van == null || van.getId() == null) {
                return;
            }
            Deque<Van> q = queues.get(norm(dest));
            if (q != null) {
                q.removeIf(v -> van.getId().equalsIgnoreCase(v.getId()));
            }
        }

        public int positionOf(String dest, Van van) {
            if (van == null || van.getId() == null) {
                return -1;
            }
            Deque<Van> q = queues.get(norm(dest));
            if (q == null) {
                return -1;
            }
            int idx = 1;
            for (Van v : q) {
                if (van.getId().equalsIgnoreCase(v.getId())) {
                    return idx;
                }
                idx++;
            }
            return -1;
        }

        public int size(String dest) {
            Deque<Van> q = queues.get(norm(dest));
            return q == null ? 0 : q.size();
        }

        public List<Van> getQueue(String dest) {
            Deque<Van> q = queues.get(norm(dest));
            return q == null ? Collections.emptyList() : new ArrayList<>(q);
        }

        public Map<String, Deque<Van>> getAllQueues() {
            return queues;
        }
    }

    public static void main(String[] args) {
        new JFXPanel();
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception ignored) {
            }
            new VanGoKiosk(PortalMode.PASSENGER).setVisible(true);
        });
    }
}