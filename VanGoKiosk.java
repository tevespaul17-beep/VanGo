import javafx.application.Platform;
import javafx.concurrent.Worker;
import javafx.embed.swing.JFXPanel;
import javafx.scene.Scene;
import javafx.scene.web.WebEngine;
import javafx.scene.web.WebView;
import netscape.javascript.JSObject;

import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.io.File;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.table.DefaultTableModel;

public class VanGoKiosk extends JFrame {

    private static final Color BRAND_NAVY = VanGoTheme.NAVY;
    private static final Color BRAND_ORANGE = VanGoTheme.ORANGE;
    private static final Color BG_CANVAS = VanGoTheme.BG;
    private static final Color CARD_SURFACE = VanGoTheme.SURFACE;
    private static final Color BORDER_NEUTRAL = VanGoTheme.BORDER;
    private static final Color TEXT_PRIMARY = VanGoTheme.TEXT;
    private static final Color TEXT_MUTED = VanGoTheme.TEXT_SECOND;
    private static final Color SEMANTIC_GO = VanGoTheme.GO;
    private static final Color SEMANTIC_RED = VanGoTheme.DANGER;
    private static final Color SEMANTIC_AMBER = VanGoTheme.WARN;

    public static final String MODEL_HIACE_DELUXE = "TOYOTA COMMUTER DELUXE";
    public static final String MODEL_HIACE_COMMUTER = "TOYOTA HIACE COMMUTER";
    public static final String MODEL_NISSAN_NV350 = "NISSAN NV350";
    public static final String MODEL_NISSAN_URVAN = "NISSAN URVAN";

    public static final String FILL_AND_DEPART_MODE = "Fill-and-Depart (No Fixed Time)";
    private static final double MIN_EARLY_LOAD_RATIO = 0.70;

    private List<Driver> drivers;
    private List<Van> vans;
    private List<Schedule> schedules;
    private Schedule selectedSchedule;
    private String selectedPassengerStop = "";
    private double selectedStopFare = 0.0;
    private final List<Integer> currentSelectedSeats = new ArrayList<>();
    private final Map<String, Booking> bookingDatabase = new HashMap<>();

    // Per-stop fare table from Ormoc Terminal (Stop Name -> Fare in PHP)
    private final Map<String, Double> stopFares = new LinkedHashMap<>();

    private final DriverQueue driverQueue = new DriverQueue();
    private final Map<String, String> queueDates = new HashMap<>();

    private CardLayout cardLayout;
    private JPanel mainContainer;

    private JPanel scheduleListSidebar;
    private RegionalMapCanvas regionalMapCanvas;
    private VanBackgroundPanel vanBackgroundCanvas;
    private JLabel lblSelectedSeatsText, lblTotalFareText;
    private JLabel lblBreadcrumb;

    private JLabel lblWelcomeActiveRoutes, lblWelcomeBoardingCount, lblWelcomeSeatsOpen;

    private JLabel lblSumRef, lblSumDest, lblSumCorridor, lblSumTime, lblSumVan, lblSumDriver, lblSumSeats, lblSumTotal;
    private JTextField txtPassengerName, txtPassengerContact;

    private DefaultTableModel modelSchedules, modelVans, modelDrivers, modelQueue, modelDispatch, modelDispatchLog, modelStopFares;
    private JComboBox<String> cbAdminQueueRouteFilter;

    private DefaultTableModel modelDriverRouteQueue;
    private JComboBox<Driver> cbActiveDriverLogin;
    private JLabel lblDriverVanName, lblDriverPlate, lblDriverQueueStatus, lblRouteQueueHeader;
    private JComboBox<String> cbDriverQueueDest;
    private JPanel driverTripsContainer;
    private Driver loggedInDriver;

    private JPanel segmentedTabBar;
    private CardLayout tabContentLayout;
    private JPanel tabContentPanel;
    private final Map<String, ClarityButton> tabButtons = new LinkedHashMap<>();
    private JLabel kpiValueReady, kpiValuePending, kpiValueBoarding, kpiValueUtil, kpiValueTrips;

    private String activeMapDestination = "Maasin City";
    private String selectedWaypoint = "Baybay City";
    private String generatedReferenceNumber = "";

    public VanGoKiosk() {
        initStopFares();
        initData();
        initUI();
    }

    private void initStopFares() {
        stopFares.clear();
        // South Corridor (Ormoc -> Maasin)
        stopFares.put("Albuera", 80.00);
        stopFares.put("Baybay City", 180.00);
        stopFares.put("Inopacan", 220.00);
        stopFares.put("Hindang", 240.00);
        stopFares.put("Hilongos", 260.00);
        stopFares.put("Bato", 280.00);
        stopFares.put("Matalom", 300.00);
        stopFares.put("Maasin City", 350.00);

        // East / North-East Corridor (Ormoc -> Tacloban)
        stopFares.put("Kananga", 70.00);
        stopFares.put("Capoocan", 130.00);
        stopFares.put("Carigara", 150.00);
        stopFares.put("Tunga", 180.00);
        stopFares.put("Jaro", 200.00);
        stopFares.put("Alangalang", 210.00);
        stopFares.put("Santa Fe", 230.00);
        stopFares.put("Palo", 240.00);
        stopFares.put("Tanauan", 250.00);
        stopFares.put("Tacloban City", 250.00);

        // West / North-West & Biliran Corridors
        stopFares.put("Merida", 90.00);
        stopFares.put("Isabel", 120.00);
        stopFares.put("Palompon", 160.00);
        stopFares.put("Matag-ob", 90.00);
        stopFares.put("Villaba", 140.00);
        stopFares.put("Tabango", 180.00);
        stopFares.put("San Isidro", 220.00);
        stopFares.put("Calubian", 240.00);
        stopFares.put("Leyte", 220.00);
        stopFares.put("Biliran", 300.00);
        stopFares.put("Naval", 350.00);
    }

    public double getFareForStop(String stopName) {
        if (stopName == null || stopName.trim().isEmpty()) {
            return 250.00;
        }
        for (Map.Entry<String, Double> entry : stopFares.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(stopName.trim())) {
                return entry.getValue();
            }
        }
        return estimateFareForDestination(stopName);
    }

    private String qKey(String dest, Van v) {
        return dest + "|" + v.getId();
    }

    private String getQueueDate(String dest, Van v) {
        return queueDates.computeIfAbsent(qKey(dest, v),
                k -> LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE));
    }

    private void setQueueDate(String dest, Van v, String dateStr) {
        queueDates.put(qKey(dest, v), dateStr);
    }

    private void removeQueueDate(String dest, Van v) {
        queueDates.remove(qKey(dest, v));
    }

    private void initData() {
        drivers = new ArrayList<>();
        vans = new ArrayList<>();
        schedules = new ArrayList<>();

        Driver d1 = new Driver("DRV01", "Juan Dela Cruz", "D01-23-098765", "0917-123-4567");
        Driver d2 = new Driver("DRV02", "Ricardo Dalisay", "D02-19-112233", "0918-987-6543");
        Driver d3 = new Driver("DRV03", "Johanna Nicole Bacalso", "D05-21-445566", "0920-555-0199");
        Driver d4 = new Driver("DRV04", "Albert Xyron Cabillo", "D03-22-778899", "0921-777-8899");
        drivers.add(d1);
        drivers.add(d2);
        drivers.add(d3);
        drivers.add(d4);

        Van v1 = new Van("VAN01", MODEL_HIACE_COMMUTER, "HA-9821", 14, d1, VanLayout.IMG_COMMUTER);
        Van v2 = new Van("VAN02", MODEL_HIACE_DELUXE, "HD-5512", 14, d2, VanLayout.IMG_DELUXE);
        Van v3 = new Van("VAN03", MODEL_NISSAN_NV350, "NV-4410", 14, d3, VanLayout.IMG_NV350);
        Van v4 = new Van("VAN04", MODEL_NISSAN_URVAN, "NC-1092", 15, d4, VanLayout.IMG_CARGO);
        vans.add(v1);
        vans.add(v2);
        vans.add(v3);
        vans.add(v4);

        String today = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE);

        Schedule s1 = new Schedule("SCH001", "Tacloban City", FILL_AND_DEPART_MODE, getFareForStop("Tacloban City"), v1);
        Schedule s2 = new Schedule("SCH002", "Maasin City", FILL_AND_DEPART_MODE, getFareForStop("Maasin City"), v2);
        Schedule s3 = new Schedule("SCH003", "Baybay City", FILL_AND_DEPART_MODE, getFareForStop("Baybay City"), v3);
        Schedule s4 = new Schedule("SCH004", "Tacloban City", FILL_AND_DEPART_MODE, getFareForStop("Tacloban City"), v4);

        schedules.add(s1);
        schedules.add(s2);
        schedules.add(s3);
        schedules.add(s4);

        for (Schedule s : schedules) {
            driverQueue.enqueueIfAbsent(s.getDestination(), s.getVan());
            setQueueDate(s.getDestination(), s.getVan(), today);
        }

        s1.bookSeat(1);
        s1.bookSeat(2);
        s1.bookSeat(3);
        s2.bookSeat(4);
        s2.bookSeat(8);
        s3.bookSeat(3);
        s3.bookSeat(7);
        s3.bookSeat(12);
    }

    private void initUI() {
        setTitle("VanGO — Terminal Wayfinding & Dispatch Kiosk");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(1280, 900);
        setMinimumSize(new Dimension(1024, 768));
        setLocationRelativeTo(null);
        getContentPane().setBackground(BG_CANVAS);

        cardLayout = new CardLayout();
        mainContainer = new JPanel(cardLayout);
        mainContainer.setBackground(BG_CANVAS);

        mainContainer.add(buildWelcomeView(), "WELCOME");
        mainContainer.add(buildScheduleView(), "SCHEDULE");
        mainContainer.add(buildSeatSelectionView(), "SEATS");
        mainContainer.add(buildSummaryView(), "SUMMARY");
        mainContainer.add(buildStaffGatewayView(), "STAFF_GATEWAY");
        mainContainer.add(buildAdminDashboardView(), "ADMIN_DASHBOARD");
        mainContainer.add(buildDriverDashboardView(), "DRIVER_DASHBOARD");

        add(mainContainer);
        refreshWelcomeMetrics();
        cardLayout.show(mainContainer, "WELCOME");
    }

    private void openScheduleView() {
        renderScheduleCards();
        cardLayout.show(mainContainer, "SCHEDULE");
        if (regionalMapCanvas != null) {
            SwingUtilities.invokeLater(() -> {
                renderScheduleCards();
                regionalMapCanvas.refreshMapLayout();
            });
        }
    }

    private JPanel createStatusHeader(String stepText, String titleText, boolean showStaffAccess, boolean showHomeButton) {
        JPanel header = new JPanel(new BorderLayout(20, 0));
        header.setBackground(CARD_SURFACE);
        header.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER_NEUTRAL),
                new EmptyBorder(14, 28, 14, 28)
        ));

        VanGoLogoPanel headerLogo = new VanGoLogoPanel(true) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                double zoom = 1.25;
                int w = getWidth();
                int h = getHeight();
                g2.translate(w / 2.0, h / 2.0);
                g2.scale(zoom, zoom);
                g2.translate(-w / 2.0, -h / 2.0);
                super.paintComponent(g2);
                g2.dispose();
            }
        };
        headerLogo.setOpaque(false);
        headerLogo.setPreferredSize(new Dimension(170, 50));

        JPanel textGroup = new JPanel();
        textGroup.setLayout(new BoxLayout(textGroup, BoxLayout.Y_AXIS));
        textGroup.setOpaque(false);

        JLabel lblStep = new JLabel(stepText.toUpperCase());
        lblStep.setFont(VanGoTheme.font(11, Font.BOLD));
        lblStep.setForeground(BRAND_ORANGE);

        JLabel lblTitle = new JLabel(titleText);
        lblTitle.setFont(VanGoTheme.h2());
        lblTitle.setForeground(BRAND_NAVY);

        textGroup.add(lblStep);
        textGroup.add(Box.createRigidArea(new Dimension(0, 2)));
        textGroup.add(lblTitle);

        JPanel leftGroup = new JPanel(new FlowLayout(FlowLayout.LEFT, 18, 0));
        leftGroup.setOpaque(false);
        leftGroup.add(headerLogo);

        JPanel divider = new JPanel();
        divider.setBackground(BORDER_NEUTRAL);
        divider.setPreferredSize(new Dimension(1, 42));
        leftGroup.add(divider);
        leftGroup.add(textGroup);

        header.add(leftGroup, BorderLayout.WEST);

        JPanel navBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        navBtns.setOpaque(false);

        if (showHomeButton) {
            ClarityButton btnHome = new ClarityButton("← Start Over", CARD_SURFACE, BRAND_NAVY, BORDER_NEUTRAL, 13);
            btnHome.setPreferredSize(new Dimension(140, 40));
            btnHome.addActionListener(e -> {
                refreshWelcomeMetrics();
                cardLayout.show(mainContainer, "WELCOME");
            });
            navBtns.add(btnHome);
        }

        if (showStaffAccess) {
            ClarityButton btnStaff = new ClarityButton("Staff Portal", BRAND_NAVY, Color.WHITE, BRAND_NAVY, 13);
            btnStaff.setPreferredSize(new Dimension(130, 40));
            btnStaff.addActionListener(e -> cardLayout.show(mainContainer, "STAFF_GATEWAY"));
            navBtns.add(btnStaff);
        }

        header.add(navBtns, BorderLayout.EAST);
        return header;
    }

    private JPanel createClarityCard() {
        return VanGoModernUI.createRoundedCard(20, 22);
    }

    private JTextField createClarityTextField() {
        return VanGoModernUI.createStyledTextField("");
    }

    /**
     * Wraps modal form panels inside a JScrollPane so tall forms (Register Van, Edit Van,
     * Add Driver, Add Stop Fare, Customize Route Stops) can scroll smoothly on any screen height.
     */
    private JScrollPane wrapFormInScroll(JPanel form, int width, int maxHeight) {
        form.setBorder(new EmptyBorder(4, 4, 8, 10));
        JScrollPane scroll = new JScrollPane(form);
        scroll.setPreferredSize(new Dimension(width, maxHeight));
        scroll.setMaximumSize(new Dimension(width, maxHeight));
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        return scroll;
    }

    // ==================== PREMIUM WELCOME LANDING VIEW ====================

    private JPanel buildWelcomeView() {
        JPanel root = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth();
                int h = getHeight();

                GradientPaint gp = new GradientPaint(0, 0, new Color(0xF8FAFC), 0, h, new Color(0xEEF2F6));
                g2.setPaint(gp);
                g2.fillRect(0, 0, w, h);

                RadialGradientPaint glow = new RadialGradientPaint(
                        new Point(w / 2, (int) (h * 0.44)),
                        Math.max(w, h) * 0.45f,
                        new float[]{0.0f, 0.65f, 1.0f},
                        new Color[]{
                            new Color(234, 88, 12, 24),
                            new Color(234, 88, 12, 8),
                            new Color(248, 250, 252, 0)
                        }
                );
                g2.setPaint(glow);
                g2.fillRect(0, 0, w, h);

                g2.setColor(new Color(15, 23, 42, 10));
                g2.setStroke(new BasicStroke(1.2f));
                g2.drawOval((int) (w * 0.5 - 460), (int) (h * 0.46 - 460), 920, 920);
                g2.drawOval((int) (w * 0.5 - 620), (int) (h * 0.46 - 620), 1240, 1240);
                g2.dispose();
            }
        };

        JPanel topBar = new JPanel(new BorderLayout());
        topBar.setBackground(new Color(255, 255, 255, 235));
        topBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER_NEUTRAL),
                new EmptyBorder(14, 36, 14, 36)
        ));

        JPanel leftBrand = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        leftBrand.setOpaque(false);

        JLabel liveDot = new JLabel("●");
        liveDot.setFont(VanGoTheme.font(12, Font.BOLD));
        liveDot.setForeground(SEMANTIC_GO);

        JLabel brand = new JLabel("VANGO EXPRESS TERMINAL  •  ORMOC HUB");
        brand.setFont(VanGoTheme.font(12, Font.BOLD));
        brand.setForeground(BRAND_NAVY);

        leftBrand.add(liveDot);
        leftBrand.add(brand);

        JPanel rightActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 14, 0));
        rightActions.setOpaque(false);

        String todayLabel = LocalDate.now().format(DateTimeFormatter.ofPattern("EEE, MMM dd, yyyy"));
        JLabel dateBadge = createPillBadge(todayLabel.toUpperCase(), VanGoModernUI.SLATE_100, TEXT_MUTED);

        ClarityButton btnStaff = new ClarityButton("Staff & Driver Portal", CARD_SURFACE, BRAND_NAVY, BORDER_NEUTRAL, 13);
        btnStaff.setPreferredSize(new Dimension(186, 40));
        btnStaff.addActionListener(e -> cardLayout.show(mainContainer, "STAFF_GATEWAY"));

        rightActions.add(dateBadge);
        rightActions.add(btnStaff);

        topBar.add(leftBrand, BorderLayout.WEST);
        topBar.add(rightActions, BorderLayout.EAST);

        JPanel centerWrapper = new JPanel(new GridBagLayout());
        centerWrapper.setOpaque(false);
        centerWrapper.setBorder(new EmptyBorder(16, 32, 16, 32));

        JPanel heroColumn = new JPanel();
        heroColumn.setLayout(new BoxLayout(heroColumn, BoxLayout.Y_AXIS));
        heroColumn.setOpaque(false);

        JPanel heroCard = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth();
                int h = getHeight();
                int arc = 26;

                g2.setColor(new Color(15, 23, 42, 16));
                g2.fill(new RoundRectangle2D.Float(4, 8, w - 8, h - 8, arc, arc));
                g2.setColor(new Color(15, 23, 42, 10));
                g2.fill(new RoundRectangle2D.Float(2, 4, w - 4, h - 4, arc, arc));

                g2.setColor(CARD_SURFACE);
                g2.fill(new RoundRectangle2D.Float(0, 0, w - 2, h - 4, arc, arc));

                g2.setColor(BRAND_ORANGE);
                g2.fill(new RoundRectangle2D.Float(w / 2f - 48, 0, 96, 5, 5, 5));

                g2.setColor(BORDER_NEUTRAL);
                g2.setStroke(new BasicStroke(1.2f));
                g2.draw(new RoundRectangle2D.Float(0.6f, 0.6f, w - 3.2f, h - 5.2f, arc, arc));
                g2.dispose();
            }
        };
        heroCard.setOpaque(false);
        heroCard.setLayout(new BoxLayout(heroCard, BoxLayout.Y_AXIS));
        heroCard.setBorder(new EmptyBorder(32, 56, 34, 56));
        heroCard.setMaximumSize(new Dimension(820, 520));
        heroCard.setAlignmentX(Component.CENTER_ALIGNMENT);

        JPanel logoFrame = VanGoModernUI.createRoundedCard(14, 12, VanGoModernUI.SURFACE_ALT, BORDER_NEUTRAL, 1);
        logoFrame.setLayout(new GridBagLayout());
        logoFrame.setMaximumSize(new Dimension(340, 124));
        logoFrame.setPreferredSize(new Dimension(340, 124));
        logoFrame.setAlignmentX(Component.CENTER_ALIGNMENT);

        VanGoLogoPanel heroLogo = new VanGoLogoPanel(false) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                double zoom = 1.48;
                int w = getWidth();
                int h = getHeight();
                g2.translate(w / 2.0, h / 2.0);
                g2.scale(zoom, zoom);
                g2.translate(-w / 2.0, -h / 2.0);
                super.paintComponent(g2);
                g2.dispose();
            }
        };
        heroLogo.setOpaque(false);
        heroLogo.setPreferredSize(new Dimension(290, 96));
        logoFrame.add(heroLogo);

        JLabel eyebrow = createPillBadge("FILL-AND-DEPART EXPRESS BOARDING", VanGoModernUI.ORANGE_SOFT, BRAND_ORANGE);
        eyebrow.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel lblTitle = new JLabel("Self-Service Ticket Kiosk");
        lblTitle.setFont(VanGoTheme.font(40, Font.BOLD));
        lblTitle.setForeground(BRAND_NAVY);
        lblTitle.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel lblSubtitle = new JLabel(
                "<html><div style='text-align:center; width:560px; line-height:1.5;'>"
                + "Board the <b>#1 queued van</b> on your route with live GPS corridor previews. "
                + "No fixed waiting clock — vans depart the moment seats are filled."
                + "</div></html>");
        lblSubtitle.setFont(VanGoTheme.font(15, Font.PLAIN));
        lblSubtitle.setForeground(TEXT_MUTED);
        lblSubtitle.setAlignmentX(Component.CENTER_ALIGNMENT);

        JPanel stepsStrip = new JPanel(new FlowLayout(FlowLayout.CENTER, 12, 0));
        stepsStrip.setOpaque(false);
        stepsStrip.setAlignmentX(Component.CENTER_ALIGNMENT);
        stepsStrip.setMaximumSize(new Dimension(660, 40));

        stepsStrip.add(createStepChip("1", "Select Stop & Route"));
        stepsStrip.add(createArrowLabel());
        stepsStrip.add(createStepChip("2", "Pick Van Seat"));
        stepsStrip.add(createArrowLabel());
        stepsStrip.add(createStepChip("3", "Get Boarding Pass"));

        ClarityButton btnStart = new ClarityButton("START BOOKING  →", BRAND_ORANGE, Color.WHITE, BRAND_ORANGE, 18);
        btnStart.setPreferredSize(new Dimension(380, 62));
        btnStart.setMaximumSize(new Dimension(380, 62));
        btnStart.setAlignmentX(Component.CENTER_ALIGNMENT);
        btnStart.addActionListener(e -> openScheduleView());

        heroCard.add(logoFrame);
        heroCard.add(Box.createRigidArea(new Dimension(0, 16)));
        heroCard.add(eyebrow);
        heroCard.add(Box.createRigidArea(new Dimension(0, 10)));
        heroCard.add(lblTitle);
        heroCard.add(Box.createRigidArea(new Dimension(0, 10)));
        heroCard.add(lblSubtitle);
        heroCard.add(Box.createRigidArea(new Dimension(0, 20)));
        heroCard.add(stepsStrip);
        heroCard.add(Box.createRigidArea(new Dimension(0, 24)));
        heroCard.add(btnStart);

        JPanel liveStrip = new JPanel(new GridLayout(1, 3, 18, 0));
        liveStrip.setOpaque(false);
        liveStrip.setMaximumSize(new Dimension(820, 106));
        liveStrip.setPreferredSize(new Dimension(820, 106));
        liveStrip.setAlignmentX(Component.CENTER_ALIGNMENT);

        lblWelcomeActiveRoutes = new JLabel("3 Routes");
        lblWelcomeBoardingCount = new JLabel("3 Vans");
        lblWelcomeSeatsOpen = new JLabel("34 Seats");

        liveStrip.add(createWelcomeMetricCard("ACTIVE CORRIDORS", lblWelcomeActiveRoutes, "Ormoc → Leyte & Biliran", BRAND_NAVY));
        liveStrip.add(createWelcomeMetricCard("BOARDING NOW (#1)", lblWelcomeBoardingCount, "Immediate queue loading", SEMANTIC_GO));
        liveStrip.add(createWelcomeMetricCard("AVAILABLE SEATS", lblWelcomeSeatsOpen, "Real-time seat inventory", BRAND_ORANGE));

        heroColumn.add(heroCard);
        heroColumn.add(Box.createRigidArea(new Dimension(0, 18)));
        heroColumn.add(liveStrip);

        centerWrapper.add(heroColumn);

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.CENTER, 16, 0));
        footer.setOpaque(false);
        footer.setBorder(new EmptyBorder(0, 0, 18, 0));

        JLabel lblStatus = new JLabel("● KIOSK TERMINAL 01 ONLINE   •   FCFS QUEUE ENGINE ACTIVE   •   PER-STOP FARE PRICING ENABLED");
        lblStatus.setFont(VanGoTheme.font(11, Font.BOLD));
        lblStatus.setForeground(TEXT_MUTED);
        footer.add(lblStatus);

        root.add(topBar, BorderLayout.NORTH);
        root.add(centerWrapper, BorderLayout.CENTER);
        root.add(footer, BorderLayout.SOUTH);

        return root;
    }

    private JLabel createPillBadge(String text, Color bg, Color fg) {
        JLabel badge = new JLabel(text) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(bg);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 999, 999);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        badge.setOpaque(false);
        badge.setFont(VanGoTheme.font(11, Font.BOLD));
        badge.setForeground(fg);
        badge.setBorder(new EmptyBorder(6, 14, 6, 14));
        return badge;
    }

    private JPanel createStepChip(String num, String label) {
        JPanel chip = new JPanel(new FlowLayout(FlowLayout.CENTER, 7, 4)) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(VanGoModernUI.SURFACE_ALT);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
                g2.setColor(BORDER_NEUTRAL);
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
                g2.dispose();
            }
        };
        chip.setOpaque(false);
        chip.setBorder(new EmptyBorder(2, 8, 2, 10));

        JLabel badgeNum = new JLabel(num, SwingConstants.CENTER) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(BRAND_NAVY);
                g2.fillOval(0, 0, getWidth(), getHeight());
                g2.dispose();
                super.paintComponent(g);
            }
        };
        badgeNum.setPreferredSize(new Dimension(20, 20));
        badgeNum.setFont(VanGoTheme.font(11, Font.BOLD));
        badgeNum.setForeground(Color.WHITE);

        JLabel lbl = new JLabel(label);
        lbl.setFont(VanGoTheme.font(12, Font.BOLD));
        lbl.setForeground(BRAND_NAVY);

        chip.add(badgeNum);
        chip.add(lbl);
        return chip;
    }

    private JLabel createArrowLabel() {
        JLabel arrow = new JLabel("›");
        arrow.setFont(VanGoTheme.font(18, Font.BOLD));
        arrow.setForeground(TEXT_MUTED);
        return arrow;
    }

    private JPanel createWelcomeMetricCard(String title, JLabel valueLabel, String sub, Color accent) {
        JPanel card = VanGoModernUI.createRoundedCard(14, 16);
        card.setLayout(new BorderLayout(12, 0));
        card.setPreferredSize(new Dimension(0, 106));
        card.setMinimumSize(new Dimension(0, 106));

        JPanel bar = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(accent);
                g2.fillRoundRect(0, 4, 5, getHeight() - 8, 5, 5);
                g2.dispose();
            }
        };
        bar.setOpaque(false);
        bar.setPreferredSize(new Dimension(8, 0));

        JPanel stack = new JPanel();
        stack.setLayout(new BoxLayout(stack, BoxLayout.Y_AXIS));
        stack.setOpaque(false);

        JLabel lblTop = new JLabel(title);
        lblTop.setFont(VanGoTheme.font(10, Font.BOLD));
        lblTop.setForeground(TEXT_MUTED);

        valueLabel.setFont(VanGoTheme.font(20, Font.BOLD));
        valueLabel.setForeground(BRAND_NAVY);

        JLabel lblBot = new JLabel(sub);
        lblBot.setFont(VanGoTheme.font(11, Font.PLAIN));
        lblBot.setForeground(VanGoTheme.TEXT_TERT);

        stack.add(lblTop);
        stack.add(Box.createRigidArea(new Dimension(0, 4)));
        stack.add(valueLabel);
        stack.add(Box.createRigidArea(new Dimension(0, 3)));
        stack.add(lblBot);

        card.add(bar, BorderLayout.WEST);
        card.add(stack, BorderLayout.CENTER);
        return card;
    }

    private void refreshWelcomeMetrics() {
        Set<String> activeDests = new HashSet<>();
        int boardingVans = 0;
        int openSeats = 0;

        for (Schedule s : schedules) {
            if (!s.isDispatched()) {
                activeDests.add(s.getDestination());
                if (driverQueue.positionOf(s.getDestination(), s.getVan()) == 1) {
                    boardingVans++;
                    openSeats += Math.max(0, s.getCapacity() - s.getBookedCount());
                }
            }
        }

        if (lblWelcomeActiveRoutes != null) {
            lblWelcomeActiveRoutes.setText(activeDests.size() + (activeDests.size() == 1 ? " Route" : " Routes"));
        }
        if (lblWelcomeBoardingCount != null) {
            lblWelcomeBoardingCount.setText(boardingVans + (boardingVans == 1 ? " Van" : " Vans"));
        }
        if (lblWelcomeSeatsOpen != null) {
            lblWelcomeSeatsOpen.setText(openSeats + (openSeats == 1 ? " Seat" : " Seats"));
        }
    }

    // ==================== STEP 1: DESTINATION & MAP VIEW ====================

    private JPanel buildScheduleView() {
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(BG_CANVAS);

        root.add(createStatusHeader("Step 1 of 3", "Select Destination & Live GPS Route Map", false, true), BorderLayout.NORTH);

        JPanel mainContent = new JPanel(new BorderLayout(20, 0));
        mainContent.setBorder(new EmptyBorder(20, 24, 20, 24));
        mainContent.setOpaque(false);

        scheduleListSidebar = new JPanel();
        scheduleListSidebar.setLayout(new BoxLayout(scheduleListSidebar, BoxLayout.Y_AXIS));
        scheduleListSidebar.setOpaque(false);
        scheduleListSidebar.setBorder(new EmptyBorder(0, 0, 0, 8));

        JScrollPane sidebarScroll = new JScrollPane(scheduleListSidebar);
        sidebarScroll.setPreferredSize(new Dimension(555, 0));
        sidebarScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        sidebarScroll.setBorder(null);
        sidebarScroll.getViewport().setBackground(BG_CANVAS);
        sidebarScroll.getVerticalScrollBar().setUnitIncrement(14);

        JPanel mapWrapper = createClarityCard();
        mapWrapper.setLayout(new BorderLayout(0, 10));

        JPanel mapHeader = new JPanel();
        mapHeader.setLayout(new BoxLayout(mapHeader, BoxLayout.Y_AXIS));
        mapHeader.setOpaque(false);

        JLabel lblMapTitle = new JLabel("Live GPS Route Map — Leyte Region");
        lblMapTitle.setFont(VanGoTheme.h3());
        lblMapTitle.setForeground(BRAND_NAVY);
        lblMapTitle.setAlignmentX(Component.LEFT_ALIGNMENT);

        lblBreadcrumb = new JLabel(" ");
        lblBreadcrumb.setFont(VanGoTheme.font(12, Font.BOLD));
        lblBreadcrumb.setForeground(BRAND_ORANGE);
        lblBreadcrumb.setAlignmentX(Component.LEFT_ALIGNMENT);

        mapHeader.add(lblMapTitle);
        mapHeader.add(Box.createRigidArea(new Dimension(0, 4)));
        mapHeader.add(lblBreadcrumb);

        regionalMapCanvas = new RegionalMapCanvas();

        mapWrapper.add(mapHeader, BorderLayout.NORTH);
        mapWrapper.add(regionalMapCanvas, BorderLayout.CENTER);

        mainContent.add(sidebarScroll, BorderLayout.WEST);
        mainContent.add(mapWrapper, BorderLayout.CENTER);

        root.add(mainContent, BorderLayout.CENTER);

        SwingUtilities.invokeLater(() -> {
            if (lblBreadcrumb != null) {
                lblBreadcrumb.setText(RouteCorridor.breadcrumb(activeMapDestination));
            }
            if (regionalMapCanvas != null) {
                regionalMapCanvas.setTargetRoute(activeMapDestination, selectedWaypoint);
            }
        });
        return root;
    }

    private List<String> getSelectableStopsForCorridor(List<String> corridor, String finalDest) {
        List<String> stops = new ArrayList<>();
        if (corridor != null) {
            for (String stop : corridor) {
                if (stop != null
                        && !stop.equalsIgnoreCase("Ormoc City")
                        && !stop.equalsIgnoreCase("Ormoc")) {
                    stops.add(stop);
                }
            }
        }
        if (stops.isEmpty() && finalDest != null && !finalDest.equalsIgnoreCase("Ormoc City")) {
            stops.add(finalDest);
        }
        return stops;
    }

    private void renderScheduleCards() {
        scheduleListSidebar.removeAll();

        List<Schedule> visible = new ArrayList<>();
        for (Schedule s : schedules) {
            if (!s.isDispatched()) {
                visible.add(s);
            }
        }

        visible.sort((a, b) -> {
            int destCmp = a.getDestination().compareToIgnoreCase(b.getDestination());
            if (destCmp != 0) {
                return destCmp;
            }
            int posA = driverQueue.positionOf(a.getDestination(), a.getVan());
            int posB = driverQueue.positionOf(b.getDestination(), b.getVan());
            if (posA <= 0) {
                posA = 999;
            }
            if (posB <= 0) {
                posB = 999;
            }
            return Integer.compare(posA, posB);
        });

        if (visible.isEmpty()) {
            JLabel empty = new JLabel("No vans queued for boarding right now. Please check back shortly.");
            empty.setFont(VanGoTheme.body());
            empty.setForeground(TEXT_MUTED);
            empty.setAlignmentX(Component.LEFT_ALIGNMENT);
            scheduleListSidebar.add(Box.createRigidArea(new Dimension(0, 20)));
            scheduleListSidebar.add(empty);
            scheduleListSidebar.revalidate();
            scheduleListSidebar.repaint();
            return;
        }

        int availW = scheduleListSidebar.getWidth() > 60 ? scheduleListSidebar.getWidth() - 12 : 520;
        int innerW = Math.max(260, availW - 44);

        for (Schedule s : visible) {
            int queuePos = driverQueue.positionOf(s.getDestination(), s.getVan());
            if (queuePos <= 0) {
                driverQueue.enqueueIfAbsent(s.getDestination(), s.getVan());
                queuePos = driverQueue.positionOf(s.getDestination(), s.getVan());
            }
            int queueTotal = driverQueue.size(s.getDestination());
            boolean isQueueLeader = (queuePos == 1);

            boolean isHighlighted = activeMapDestination.equals(s.getDestination()) && isQueueLeader;
            JPanel card = VanGoModernUI.createRoundedCard(
                    16, 18,
                    isQueueLeader ? CARD_SURFACE : VanGoTheme.SURFACE_ALT,
                    isHighlighted ? BRAND_ORANGE : BORDER_NEUTRAL,
                    isHighlighted ? 2 : 1
            );
            card.setLayout(new BorderLayout(0, 10));
            card.setAlignmentX(Component.LEFT_ALIGNMENT);

            List<String> validStops = getSelectableStopsForCorridor(s.getChosenRoute(), s.getDestination());
            String defaultStop = validStops.contains(s.getDestination())
                    ? s.getDestination()
                    : validStops.get(validStops.size() - 1);

            JPanel head = new JPanel(new BorderLayout(8, 0));
            head.setOpaque(false);
            head.setAlignmentX(Component.LEFT_ALIGNMENT);

            String queueTag = isQueueLeader
                    ? " · #1 BOARDING"
                    : " · #" + queuePos + "/" + queueTotal + " STANDBY";
            JLabel lblDest = new JLabel(s.getDestination() + queueTag);
            lblDest.setFont(VanGoTheme.font(13, Font.BOLD));
            lblDest.setForeground(isQueueLeader ? BRAND_NAVY : TEXT_MUTED);

            JLabel lblFare = new JLabel("₱" + String.format("%.2f", getFareForStop(defaultStop)), SwingConstants.RIGHT);
            lblFare.setFont(VanGoTheme.font(16, Font.BOLD));
            lblFare.setForeground(isQueueLeader ? BRAND_ORANGE : TEXT_MUTED);

            head.add(lblDest, BorderLayout.CENTER);
            head.add(lblFare, BorderLayout.EAST);

            JPanel body = new JPanel();
            body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
            body.setOpaque(false);
            body.setAlignmentX(Component.LEFT_ALIGNMENT);

            createClarityDetailRow(body, "Queue Date", getQueueDate(s.getDestination(), s.getVan()));
            createClarityDetailRow(body, "Dispatch Rule", s.getDepartureTime());
            createClarityDetailRow(body, "Vehicle", s.getVan().getModel() + " (" + s.getVan().getPlateNumber() + ")");
            createClarityDetailRow(body, "Driver", s.getVan().getDriver().getName());
            createClarityDetailRow(body, "Passenger Load", s.getBookedCount() + " / " + s.getCapacity() + " seats");

            String bc = RouteCorridor.breadcrumb(s.getChosenRoute());
            JLabel lblRoute = new JLabel("<html><div style='width:" + innerW + "px; color:#EA580C; font-size:11px; line-height:1.35;'>"
                    + "Corridor: " + bc + "</div></html>");
            lblRoute.setAlignmentX(Component.LEFT_ALIGNMENT);
            body.add(Box.createRigidArea(new Dimension(0, 4)));
            body.add(lblRoute);
            body.add(Box.createRigidArea(new Dimension(0, 10)));

            JPanel waypointPanel = new JPanel(new BorderLayout(10, 0));
            waypointPanel.setOpaque(false);
            waypointPanel.setAlignmentX(Component.LEFT_ALIGNMENT);
            waypointPanel.setPreferredSize(new Dimension(innerW, 38));
            waypointPanel.setMaximumSize(new Dimension(innerW, 38));

            JLabel lblWp = new JLabel("Your Drop-Off Stop:");
            lblWp.setFont(VanGoTheme.font(12, Font.BOLD));
            lblWp.setForeground(BRAND_NAVY);

            JComboBox<String> cbWaypoints = new JComboBox<>(validStops.toArray(new String[0]));
            VanGoModernUI.styleComboBox(cbWaypoints);
            cbWaypoints.setSelectedItem(defaultStop);
            cbWaypoints.addActionListener(e -> {
                String pickedStop = (String) cbWaypoints.getSelectedItem();
                if (pickedStop != null) {
                    selectedWaypoint = pickedStop;
                    double stopPrice = getFareForStop(pickedStop);
                    lblFare.setText("₱" + String.format("%.2f", stopPrice));
                    activeMapDestination = s.getDestination();
                    regionalMapCanvas.setTargetRoute(activeMapDestination, pickedStop);
                }
            });

            waypointPanel.add(lblWp, BorderLayout.WEST);
            waypointPanel.add(cbWaypoints, BorderLayout.CENTER);
            body.add(waypointPanel);
            body.add(Box.createRigidArea(new Dimension(0, 8)));

            ClarityButton btn;
            if (!isQueueLeader) {
                btn = new ClarityButton("STANDBY (#" + queuePos + ") — WAITING FOR #1 TO FILL", TEXT_MUTED, Color.WHITE, BORDER_NEUTRAL, 11);
                btn.setEnabled(false);
            } else if (s.isFull()) {
                btn = new ClarityButton("FULL (100%) — READY FOR IMMEDIATE DISPATCH", SEMANTIC_AMBER, Color.WHITE, SEMANTIC_AMBER, 11);
                btn.setEnabled(false);
            } else {
                btn = new ClarityButton("Select This Trip (Boarding #1)  →", BRAND_ORANGE, Color.WHITE, BRAND_ORANGE, 13);
                btn.addActionListener(e -> {
                    String chosenDropOff = (String) cbWaypoints.getSelectedItem();
                    if (chosenDropOff == null || chosenDropOff.isEmpty()) {
                        chosenDropOff = defaultStop;
                    }
                    double computedStopFare = getFareForStop(chosenDropOff);

                    activeMapDestination = s.getDestination();
                    selectedWaypoint = chosenDropOff;
                    regionalMapCanvas.setTargetRoute(activeMapDestination, chosenDropOff);
                    if (lblBreadcrumb != null) {
                        lblBreadcrumb.setText(RouteCorridor.breadcrumb(s.getChosenRoute()));
                    }
                    renderScheduleCards();

                    boolean proceed = VanGoModernUI.confirm(
                            this,
                            "Confirm Trip & Drop-Off Stop",
                            "Route Van: Ormoc City → " + s.getDestination() + " (Queue #1)\n"
                            + "Your Drop-Off Stop: " + chosenDropOff + "\n"
                            + "Fare per Seat: ₱" + String.format("%.2f", computedStopFare) + "\n"
                            + "Vehicle: " + s.getVan().getModel() + " (" + s.getVan().getPlateNumber() + ")\n\n"
                            + "Proceed to seat selection?",
                            "Proceed to Seats",
                            "Cancel"
                    );
                    if (proceed) {
                        selectedSchedule = s;
                        selectedPassengerStop = chosenDropOff;
                        selectedStopFare = computedStopFare;
                        renderSeatGrid();
                        cardLayout.show(mainContainer, "SEATS");
                    }
                });
            }
            btn.setPreferredSize(new Dimension(innerW, 40));

            card.add(head, BorderLayout.NORTH);
            card.add(body, BorderLayout.CENTER);
            card.add(btn, BorderLayout.SOUTH);

            int prefH = card.getPreferredSize().height;
            card.setPreferredSize(new Dimension(availW, prefH));
            card.setMaximumSize(new Dimension(availW, prefH));

            card.addMouseListener(new java.awt.event.MouseAdapter() {
                @Override
                public void mouseClicked(java.awt.event.MouseEvent e) {
                    activeMapDestination = s.getDestination();
                    regionalMapCanvas.setTargetRoute(activeMapDestination, s.getChosenRoute());
                    if (lblBreadcrumb != null) {
                        lblBreadcrumb.setText(RouteCorridor.breadcrumb(s.getChosenRoute()));
                    }
                    renderScheduleCards();
                }
            });

            scheduleListSidebar.add(card);
            scheduleListSidebar.add(Box.createRigidArea(new Dimension(0, 12)));
        }

        scheduleListSidebar.revalidate();
        scheduleListSidebar.repaint();
    }

    private class RegionalMapCanvas extends JFXPanel {

        private WebEngine webEngine;
        private JSObject bridge;
        private final JavaBridge javaBridge = new JavaBridge();
        private boolean isInitialized = false;
        private String pendingDest = "Maasin City";
        private String pendingWaypoint = "Baybay City";
        private List<String> pendingCustomRoute = null;

        public RegionalMapCanvas() {
            super();
            addComponentListener(new java.awt.event.ComponentAdapter() {
                @Override
                public void componentResized(java.awt.event.ComponentEvent e) {
                    refreshMapLayout();
                }

                @Override
                public void componentShown(java.awt.event.ComponentEvent e) {
                    refreshMapLayout();
                }
            });

            Platform.runLater(() -> {
                WebView webView = new WebView();
                webEngine = webView.getEngine();
                setScene(new Scene(webView));

                webEngine.setJavaScriptEnabled(true);
                webEngine.setOnError(event -> System.err.println("WebEngine error: " + event.getMessage()));
                webEngine.getLoadWorker().exceptionProperty().addListener((obs, oldEx, newEx) -> {
                    if (newEx != null) {
                        newEx.printStackTrace();
                    }
                });

                webEngine.getLoadWorker().stateProperty().addListener((obs, oldState, newState) -> {
                    if (newState == Worker.State.FAILED) {
                        Throwable err = webEngine.getLoadWorker().getException();
                        if (err != null) {
                            err.printStackTrace();
                        }
                    } else if (newState == Worker.State.SUCCEEDED) {
                        try {
                            bridge = (JSObject) webEngine.executeScript("window");
                            if (bridge != null) {
                                bridge.setMember("javaBridge", javaBridge);
                            }
                        } catch (Exception ex) {
                            System.err.println("Failed to bind JavaBridge: " + ex.getMessage());
                        }
                        isInitialized = true;
                        flushPendingRoute();
                        runJs("if (window.syncMapSize) { window.syncMapSize(); } else if (typeof map !== 'undefined' && map.invalidateSize) { map.invalidateSize(); }");
                    }
                });

                java.net.URL url = VanGoKiosk.class.getResource("/map2.html");
                if (url != null) {
                    webEngine.load(url.toExternalForm());
                    return;
                }

                File[] candidateFiles = new File[]{
                    new File("map2.html"),
                    new File("VanGo", "map2.html"),
                    new File("out", "map2.html"),
                    new File("C:/Users/paul/Documents/ACTIVITIES IN 3RD YEAR/VANGO git/VanGo/map2.html")
                };

                for (File candidate : candidateFiles) {
                    if (candidate.exists() && candidate.isFile()) {
                        webEngine.load(candidate.toURI().toString());
                        return;
                    }
                }

                webEngine.loadContent("<html><body style='font-family:sans-serif;padding:20px;color:red;'><h2>Unable to locate map2.html</h2></body></html>");
            });
        }

        public class JavaBridge {

            public void onDestinationPicked(String name) {
                if (name == null || name.trim().isEmpty()
                        || name.equalsIgnoreCase("Ormoc City")
                        || name.equalsIgnoreCase("Ormoc")) {
                    return;
                }
                SwingUtilities.invokeLater(() -> {
                    activeMapDestination = name;
                    selectedWaypoint = name;
                    if (lblBreadcrumb != null) {
                        lblBreadcrumb.setText(RouteCorridor.breadcrumb(name));
                    }
                    renderScheduleCards();
                    setTargetRoute(name, name);
                });
            }
        }

        public void setTargetRoute(String dest, String waypoint) {
            pendingCustomRoute = null;
            pendingDest = dest;
            pendingWaypoint = (waypoint != null && !waypoint.equalsIgnoreCase("Ormoc City")) ? waypoint : "";
            if (isInitialized) {
                applyRoute(dest, pendingWaypoint);
            }
        }

        public void setTargetRoute(String dest, List<String> customRoute) {
            pendingDest = dest;
            if (customRoute != null && !customRoute.isEmpty()) {
                pendingCustomRoute = new ArrayList<>(customRoute);
                if (isInitialized) {
                    applyCustomRoute(pendingCustomRoute);
                }
            } else {
                pendingCustomRoute = null;
                if (isInitialized) {
                    applyRoute(dest, pendingWaypoint);
                }
            }
        }

        public void refreshMapLayout() {
            if (!isInitialized) {
                return;
            }
            runJs("if (window.syncMapSize) { window.syncMapSize(); } else if (typeof map !== 'undefined' && map.invalidateSize) { map.invalidateSize(); }");
            flushPendingRoute();
        }

        private void flushPendingRoute() {
            if (pendingCustomRoute != null && !pendingCustomRoute.isEmpty()) {
                applyCustomRoute(pendingCustomRoute);
            } else if (pendingDest != null) {
                applyRoute(pendingDest, pendingWaypoint);
            }
        }

        private void applyRoute(String dest, String waypoint) {
            if (dest == null || dest.trim().isEmpty()) {
                return;
            }
            String wp = (waypoint == null || waypoint.equalsIgnoreCase("Ormoc City")) ? "" : waypoint;
            runJs("if (window.updateRoute) window.updateRoute('" + js(dest) + "','" + js(wp) + "', null);");
        }

        private void applyCustomRoute(List<String> route) {
            if (route == null || route.isEmpty()) {
                return;
            }
            StringBuilder sb = new StringBuilder("if (window.previewCustomRoute) window.previewCustomRoute([");
            for (int i = 0; i < route.size(); i++) {
                if (i > 0) {
                    sb.append(",");
                }
                sb.append("'").append(js(route.get(i))).append("'");
            }
            sb.append("]);");
            runJs(sb.toString());
        }

        private void runJs(String script) {
            Platform.runLater(() -> {
                if (webEngine == null || webEngine.getLoadWorker().getState() != Worker.State.SUCCEEDED) {
                    return;
                }
                try {
                    webEngine.executeScript(script);
                } catch (Exception ex) {
                    System.err.println("JS Execution error: " + ex.getMessage());
                }
            });
        }

        private String js(String s) {
            return (s == null) ? "" : s.replace("\\", "\\\\").replace("'", "\\'");
        }
    }

    private JLabel createClarityDetailRow(JPanel parent, String label, String value) {
        JPanel row = new JPanel(new GridLayout(1, 2, 10, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 24));

        JLabel lblKey = new JLabel(label);
        lblKey.setFont(VanGoTheme.font(12, Font.PLAIN));
        lblKey.setForeground(TEXT_MUTED);
        lblKey.setHorizontalAlignment(SwingConstants.LEFT);

        JLabel lblVal = new JLabel(value != null ? value : "");
        lblVal.setFont(VanGoTheme.font(12, Font.BOLD));
        lblVal.setForeground(TEXT_PRIMARY);
        lblVal.setHorizontalAlignment(SwingConstants.RIGHT);
        lblVal.setToolTipText(value);

        row.add(lblKey);
        row.add(lblVal);

        parent.add(row);
        parent.add(Box.createRigidArea(new Dimension(0, 4)));
        return lblVal;
    }

    // ==================== STEP 2: INTERACTIVE SEAT SELECTION ====================

    private JPanel buildSeatSelectionView() {
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(BG_CANVAS);
        root.add(createStatusHeader("Step 2 of 3", "Interactive Seat Map", false, true), BorderLayout.NORTH);

        JPanel mainBody = new JPanel(new BorderLayout(0, 15));
        mainBody.setBorder(new EmptyBorder(15, 30, 15, 30));
        mainBody.setOpaque(false);

        JPanel layoutWrapper = createClarityCard();
        layoutWrapper.setLayout(new BorderLayout(0, 15));

        JPanel legendBar = new JPanel(new FlowLayout(FlowLayout.CENTER, 18, 0));
        legendBar.setOpaque(false);
        legendBar.add(createLegendChip("Available", VanGoTheme.SEAT_AVAILABLE, VanGoTheme.NAVY));
        legendBar.add(createLegendChip("Selected", VanGoTheme.ORANGE, Color.WHITE));
        legendBar.add(createLegendChip("Booked", VanGoTheme.DANGER, Color.WHITE));
        legendBar.add(createLegendChip("Jump Seat", VanGoTheme.SEAT_JUMP, VanGoTheme.NAVY));

        layoutWrapper.add(legendBar, BorderLayout.NORTH);

        vanBackgroundCanvas = new VanBackgroundPanel();

        JPanel centerWrapper = new JPanel(new GridBagLayout());
        centerWrapper.setOpaque(false);
        centerWrapper.add(vanBackgroundCanvas);

        JScrollPane seatScroll = new JScrollPane(centerWrapper);
        seatScroll.setBorder(null);
        seatScroll.getViewport().setBackground(CARD_SURFACE);
        layoutWrapper.add(seatScroll, BorderLayout.CENTER);

        JPanel bottomBar = createClarityCard();
        bottomBar.setLayout(new BorderLayout());

        JPanel infoText = new JPanel();
        infoText.setLayout(new BoxLayout(infoText, BoxLayout.Y_AXIS));
        infoText.setOpaque(false);

        lblSelectedSeatsText = new JLabel("Selected Seats: None");
        lblSelectedSeatsText.setFont(VanGoTheme.font(13, Font.BOLD));
        lblSelectedSeatsText.setForeground(TEXT_MUTED);

        lblTotalFareText = new JLabel("Total Price: ₱0.00");
        lblTotalFareText.setFont(VanGoTheme.h2());
        lblTotalFareText.setForeground(BRAND_NAVY);

        infoText.add(lblSelectedSeatsText);
        infoText.add(Box.createRigidArea(new Dimension(0, 4)));
        infoText.add(lblTotalFareText);

        JPanel actionBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 0));
        actionBtns.setOpaque(false);

        ClarityButton btnBack = new ClarityButton("← Change Trip", CARD_SURFACE, BRAND_NAVY, BORDER_NEUTRAL, 14);
        btnBack.setPreferredSize(new Dimension(140, 48));
        btnBack.addActionListener(e -> openScheduleView());

        ClarityButton btnProceed = new ClarityButton("Proceed to Booking  →", BRAND_ORANGE, Color.WHITE, BRAND_ORANGE, 14);
        btnProceed.setPreferredSize(new Dimension(200, 48));
        btnProceed.addActionListener(e -> {
            if (currentSelectedSeats.isEmpty()) {
                VanGoModernUI.warn(this, "Seat Selection Required", "Please select at least one seat on the van diagram before continuing.");
                return;
            }
            populateSummaryDetails();
            cardLayout.show(mainContainer, "SUMMARY");
        });

        actionBtns.add(btnBack);
        actionBtns.add(btnProceed);

        bottomBar.add(infoText, BorderLayout.WEST);
        bottomBar.add(actionBtns, BorderLayout.EAST);

        mainBody.add(layoutWrapper, BorderLayout.CENTER);
        mainBody.add(bottomBar, BorderLayout.SOUTH);

        root.add(mainBody, BorderLayout.CENTER);
        return root;
    }

    private JPanel createLegendChip(String text, Color bg, Color fg) {
        JPanel chip = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(bg);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 10, 10);
                g2.setColor(fg);
                g2.setStroke(new BasicStroke(1.2f));
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 10, 10);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        chip.setOpaque(false);
        chip.setLayout(new FlowLayout(FlowLayout.CENTER, 14, 6));
        JLabel l = new JLabel(text);
        l.setFont(VanGoTheme.font(12, Font.BOLD));
        l.setForeground(fg);
        chip.add(l);
        return chip;
    }

    private static class DriverSeatOverlay extends JComponent {
        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();

            Color fill = new Color(0x93C5FD);
            Color stroke = VanGoTheme.NAVY;

            int backW = Math.max(14, (int) (w * 0.36));
            int gap = 2;
            int cushX = backW + gap;
            int cushW = w - cushX - 1;

            g2.setColor(fill);
            g2.fillRoundRect(1, 1, backW, h - 2, 16, 16);
            g2.setColor(stroke);
            g2.setStroke(new BasicStroke(2.0f));
            g2.drawRoundRect(1, 1, backW, h - 2, 16, 16);

            int hrW = Math.max(8, backW / 2);
            int hrH = Math.max(14, h / 3);
            g2.drawRoundRect(1 + (backW - hrW) / 2, (h - hrH) / 2, hrW, hrH, 10, 10);

            g2.setColor(fill);
            g2.fillRoundRect(cushX, 1, cushW, h - 2, 18, 18);
            g2.setColor(stroke);
            g2.drawRoundRect(cushX, 1, cushW, h - 2, 18, 18);

            g2.setFont(VanGoTheme.font(10, Font.BOLD));
            FontMetrics fm = g2.getFontMetrics();
            String label = "DRIVER";
            int tx = cushX + (cushW - fm.stringWidth(label)) / 2;
            int ty = (h - fm.getHeight()) / 2 + fm.getAscent();
            g2.drawString(label, tx, ty);

            g2.dispose();
        }
    }

    private void renderSeatGrid() {
        vanBackgroundCanvas.removeAll();
        currentSelectedSeats.clear();
        updateSeatSummaryDisplay();

        if (selectedSchedule == null || selectedSchedule.getVan() == null) {
            vanBackgroundCanvas.revalidate();
            vanBackgroundCanvas.repaint();
            return;
        }

        Van van = selectedSchedule.getVan();
        String modelName = van.getModel().toUpperCase();
        vanBackgroundCanvas.setVanModel(modelName);

        DriverSeatOverlay driverSeat = new DriverSeatOverlay();
        vanBackgroundCanvas.setChildRelativeBounds(driverSeat, 0.793, 0.285, 0.130, 0.198);
        vanBackgroundCanvas.add(driverSeat);

        for (VanBackgroundPanel.SeatSlot slot :
                VanBackgroundPanel.getSeatSlotsForModel(modelName, van.getCapacity())) {
            addAnimatedSeatToCanvas(
                    slot.seatNumber,
                    slot.cx,
                    slot.cy,
                    slot.w,
                    slot.h,
                    slot.isJump,
                    slot.isFrontSeat
            );
        }

        vanBackgroundCanvas.repositionChildren();
        vanBackgroundCanvas.revalidate();
        vanBackgroundCanvas.repaint();
    }

    private void addAnimatedSeatToCanvas(int seatNum, double centerX, double centerY,
                                         double width, double height, boolean isJump, boolean isFrontSeat) {
        if (seatNum < 1 || seatNum > selectedSchedule.getVan().getCapacity()) {
            return;
        }

        boolean isOccupied = selectedSchedule.isSeatBooked(seatNum);

        AnimatedSeatButton seatBtn = new AnimatedSeatButton(seatNum, isJump, isFrontSeat, isOccupied, () -> {
            if (currentSelectedSeats.contains(seatNum)) {
                currentSelectedSeats.remove(Integer.valueOf(seatNum));
            } else {
                currentSelectedSeats.add(seatNum);
            }
            updateSeatSummaryDisplay();
        });

        vanBackgroundCanvas.setChildRelativeBounds(seatBtn, centerX, centerY, width, height);
        vanBackgroundCanvas.add(seatBtn);
    }

    private void updateSeatSummaryDisplay() {
        if (currentSelectedSeats.isEmpty()) {
            lblSelectedSeatsText.setText("Selected Seats: None");
            lblTotalFareText.setText("Total Price: ₱0.00");
        } else {
            Collections.sort(currentSelectedSeats);
            double unitFare = (selectedStopFare > 0) ? selectedStopFare : selectedSchedule.getFare();
            lblSelectedSeatsText.setText("Selected Seats: " + currentSelectedSeats.toString()
                    + "  •  Stop: " + selectedPassengerStop + " (₱" + String.format("%.2f", unitFare) + "/seat)");
            double total = currentSelectedSeats.size() * unitFare;
            lblTotalFareText.setText("Total Price: ₱" + String.format("%.2f", total));
        }
    }

    // ==================== STEP 3: SUMMARY & CONFIRMATION ====================

    private JPanel buildSummaryView() {
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(BG_CANVAS);
        root.add(createStatusHeader("Step 3 of 3", "Passenger Information & Pass Confirmation", false, true), BorderLayout.NORTH);

        JPanel centerStage = new JPanel(new GridBagLayout());
        centerStage.setOpaque(false);
        centerStage.setBorder(new EmptyBorder(24, 32, 24, 32));

        JPanel content = new JPanel(new GridLayout(1, 2, 24, 0));
        content.setOpaque(false);
        content.setPreferredSize(new Dimension(1060, 530));

        JPanel summaryCard = VanGoModernUI.createRoundedCard(26, 28);
        summaryCard.setLayout(new BorderLayout(0, 16));

        JPanel sumHeader = new JPanel();
        sumHeader.setLayout(new BoxLayout(sumHeader, BoxLayout.Y_AXIS));
        sumHeader.setOpaque(false);

        JLabel lblSumBadge = new JLabel("PASS PREVIEW");
        lblSumBadge.setFont(VanGoTheme.font(11, Font.BOLD));
        lblSumBadge.setForeground(BRAND_ORANGE);

        JLabel lblTitle = new JLabel("Trip Summary Breakdown");
        lblTitle.setFont(VanGoTheme.h2());
        lblTitle.setForeground(BRAND_NAVY);

        sumHeader.add(lblSumBadge);
        sumHeader.add(Box.createRigidArea(new Dimension(0, 4)));
        sumHeader.add(lblTitle);
        summaryCard.add(sumHeader, BorderLayout.NORTH);

        JPanel summaryBody = new JPanel();
        summaryBody.setLayout(new BoxLayout(summaryBody, BoxLayout.Y_AXIS));
        summaryBody.setOpaque(false);

        lblSumRef = VanGoModernUI.addDetailRow(summaryBody, "Booking Ref No", "-", false);
        lblSumDest = VanGoModernUI.addDetailRow(summaryBody, "Drop-Off Stop", "-", false);
        lblSumCorridor = VanGoModernUI.addDetailRow(summaryBody, "Van Corridor", "-", false);
        lblSumTime = VanGoModernUI.addDetailRow(summaryBody, "Dispatch Rule", "-", false);
        lblSumVan = VanGoModernUI.addDetailRow(summaryBody, "Vehicle Model", "-", false);
        lblSumDriver = VanGoModernUI.addDetailRow(summaryBody, "Driver", "-", false);
        lblSumSeats = VanGoModernUI.addDetailRow(summaryBody, "Selected Seats", "-", false);

        summaryBody.add(Box.createVerticalGlue());

        JPanel totalBox = VanGoModernUI.createRoundedCard(14, 18, VanGoModernUI.ORANGE_SOFT, new Color(0xFED7AA), 1);
        totalBox.setLayout(new BorderLayout());
        totalBox.setMaximumSize(new Dimension(Integer.MAX_VALUE, 58));

        JLabel lblTotalCaption = new JLabel("Total Fare Due at Counter");
        lblTotalCaption.setFont(VanGoTheme.font(13, Font.BOLD));
        lblTotalCaption.setForeground(BRAND_NAVY);

        lblSumTotal = new JLabel("₱0.00");
        lblSumTotal.setFont(VanGoTheme.font(22, Font.BOLD));
        lblSumTotal.setForeground(BRAND_ORANGE);

        totalBox.add(lblTotalCaption, BorderLayout.WEST);
        totalBox.add(lblSumTotal, BorderLayout.EAST);

        summaryCard.add(summaryBody, BorderLayout.CENTER);
        summaryCard.add(totalBox, BorderLayout.SOUTH);

        JPanel formCard = VanGoModernUI.createRoundedCard(26, 28);
        formCard.setLayout(new BorderLayout(0, 16));

        JPanel formHeader = new JPanel();
        formHeader.setLayout(new BoxLayout(formHeader, BoxLayout.Y_AXIS));
        formHeader.setOpaque(false);

        JLabel lblFormBadge = new JLabel("PASSENGER DETAILS");
        lblFormBadge.setFont(VanGoTheme.font(11, Font.BOLD));
        lblFormBadge.setForeground(BRAND_ORANGE);

        JLabel lblFormTitle = new JLabel("Passenger Information");
        lblFormTitle.setFont(VanGoTheme.h2());
        lblFormTitle.setForeground(BRAND_NAVY);

        formHeader.add(lblFormBadge);
        formHeader.add(Box.createRigidArea(new Dimension(0, 4)));
        formHeader.add(lblFormTitle);
        formCard.add(formHeader, BorderLayout.NORTH);

        JPanel formFields = new JPanel();
        formFields.setLayout(new BoxLayout(formFields, BoxLayout.Y_AXIS));
        formFields.setOpaque(false);

        JLabel lbl1 = new JLabel("Full Legal Name *");
        lbl1.setFont(VanGoTheme.font(12, Font.BOLD));
        lbl1.setForeground(BRAND_NAVY);
        lbl1.setAlignmentX(Component.LEFT_ALIGNMENT);

        txtPassengerName = VanGoModernUI.createStyledTextField("e.g., Juan Dela Cruz");
        txtPassengerName.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        txtPassengerName.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel lbl2 = new JLabel("Mobile Contact Number *");
        lbl2.setFont(VanGoTheme.font(12, Font.BOLD));
        lbl2.setForeground(BRAND_NAVY);
        lbl2.setAlignmentX(Component.LEFT_ALIGNMENT);

        txtPassengerContact = VanGoModernUI.createStyledTextField("e.g., 0917-123-4567");
        txtPassengerContact.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        txtPassengerContact.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel noticeBox = VanGoModernUI.createRoundedCard(14, 16, VanGoModernUI.SURFACE_ALT, BORDER_NEUTRAL, 1);
        noticeBox.setLayout(new BorderLayout());
        noticeBox.setAlignmentX(Component.LEFT_ALIGNMENT);
        noticeBox.setMaximumSize(new Dimension(Integer.MAX_VALUE, 84));

        JLabel lblNotice = new JLabel("<html><div style='width:390px; color:#475569; line-height:1.45;'>"
                + "<b>Per-Stop Fare Applied:</b> Your fare is calculated from Ormoc Terminal directly to your selected drop-off stop. "
                + "Present your booking code at the counter.</div></html>");
        lblNotice.setFont(VanGoTheme.font(12, Font.PLAIN));
        noticeBox.add(lblNotice, BorderLayout.CENTER);

        formFields.add(lbl1);
        formFields.add(Box.createRigidArea(new Dimension(0, 6)));
        formFields.add(txtPassengerName);
        formFields.add(Box.createRigidArea(new Dimension(0, 18)));
        formFields.add(lbl2);
        formFields.add(Box.createRigidArea(new Dimension(0, 6)));
        formFields.add(txtPassengerContact);
        formFields.add(Box.createRigidArea(new Dimension(0, 22)));
        formFields.add(noticeBox);

        formCard.add(formFields, BorderLayout.CENTER);

        JPanel actionPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 0));
        actionPanel.setOpaque(false);

        ClarityButton btnBack = new ClarityButton("← Change Seats", CARD_SURFACE, BRAND_NAVY, BORDER_NEUTRAL, 14);
        btnBack.setPreferredSize(new Dimension(150, 48));
        btnBack.addActionListener(e -> cardLayout.show(mainContainer, "SEATS"));

        ClarityButton btnSubmit = new ClarityButton("Submit Booking  →", BRAND_ORANGE, Color.WHITE, BRAND_ORANGE, 14);
        btnSubmit.setPreferredSize(new Dimension(210, 48));
        btnSubmit.addActionListener(e -> handleBookingSubmission());

        actionPanel.add(btnBack);
        actionPanel.add(btnSubmit);

        formCard.add(actionPanel, BorderLayout.SOUTH);

        content.add(summaryCard);
        content.add(formCard);
        centerStage.add(content);
        root.add(centerStage, BorderLayout.CENTER);

        return root;
    }

    private void populateSummaryDetails() {
        generatedReferenceNumber = "VG-" + (100000 + new Random().nextInt(900000));
        String stopName = (selectedPassengerStop != null && !selectedPassengerStop.isEmpty())
                ? selectedPassengerStop
                : selectedSchedule.getDestination();
        double unitFare = (selectedStopFare > 0) ? selectedStopFare : getFareForStop(stopName);

        lblSumRef.setText(generatedReferenceNumber);
        lblSumDest.setText("Ormoc City → " + stopName + " (₱" + String.format("%.2f", unitFare) + "/seat)");
        lblSumCorridor.setText("<html><div style='width:250px; text-align:right;'>"
                + RouteCorridor.breadcrumb(selectedSchedule.getChosenRoute()) + "</div></html>");
        lblSumTime.setText(selectedSchedule.getDepartureTime());
        lblSumVan.setText(selectedSchedule.getVan().getModel() + " (" + selectedSchedule.getVan().getPlateNumber() + ")");
        lblSumDriver.setText(selectedSchedule.getVan().getDriver().getName());
        lblSumSeats.setText(currentSelectedSeats.toString());

        double total = currentSelectedSeats.size() * unitFare;
        lblSumTotal.setText("₱" + String.format("%.2f", total));
    }

    private void handleBookingSubmission() {
        String name = txtPassengerName.getText().trim();
        String phone = txtPassengerContact.getText().trim();

        if (name.isEmpty() || phone.isEmpty()) {
            VanGoModernUI.warn(this, "Missing Passenger Details", "Please enter both your full legal name and mobile contact number.");
            return;
        }

        for (int seat : currentSelectedSeats) {
            if (selectedSchedule.isSeatBooked(seat)) {
                VanGoModernUI.error(this, "Seat Unavailable", "Seat #" + seat + " was just reserved by another passenger. Please choose another seat.");
                cardLayout.show(mainContainer, "SEATS");
                return;
            }
        }

        for (int seat : currentSelectedSeats) {
            selectedSchedule.bookSeat(seat);
        }

        String stopName = (selectedPassengerStop != null && !selectedPassengerStop.isEmpty())
                ? selectedPassengerStop
                : selectedSchedule.getDestination();
        double unitFare = (selectedStopFare > 0) ? selectedStopFare : getFareForStop(stopName);
        double total = currentSelectedSeats.size() * unitFare;

        Booking booking = new Booking(generatedReferenceNumber, selectedSchedule, new ArrayList<>(currentSelectedSeats), name, phone, total);
        bookingDatabase.put(generatedReferenceNumber, booking);

        boolean justFilled = selectedSchedule.isFull();
        String fullNotice = justFilled
                ? "\n\nThis van is now FULL (" + selectedSchedule.getBookedCount() + "/" + selectedSchedule.getCapacity()
                + ") and cleared for immediate dispatch."
                : "";

        VanGoModernUI.info(this,
                "Boarding Pass Generated",
                "Reference Number: " + generatedReferenceNumber + "\n"
                + "Passenger: " + name + "\n"
                + "Drop-Off Stop: Ormoc City → " + stopName + "\n"
                + "Seats: " + currentSelectedSeats + "\n"
                + "Total Due: ₱" + String.format("%.2f", total) + fullNotice);

        txtPassengerName.setText("");
        txtPassengerContact.setText("");
        selectedSchedule = null;
        selectedPassengerStop = "";
        selectedStopFare = 0.0;
        currentSelectedSeats.clear();
        refreshAdminTables();
        renderScheduleCards();
        refreshWelcomeMetrics();
        cardLayout.show(mainContainer, "WELCOME");
    }

    // ==================== STAFF & DRIVER PORTAL GATEWAY ====================

    private JPanel buildStaffGatewayView() {
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(BG_CANVAS);
        root.add(createStatusHeader("Operations Portal", "Choose Admin or Driver Workspace", false, true), BorderLayout.NORTH);

        JPanel centerWrapper = new JPanel(new GridBagLayout());
        centerWrapper.setOpaque(false);

        JPanel contentBox = new JPanel(new FlowLayout(FlowLayout.CENTER, 24, 0));
        contentBox.setOpaque(false);

        JPanel cardAdmin = createClarityCard();
        cardAdmin.setPreferredSize(new Dimension(410, 350));
        cardAdmin.setLayout(new BorderLayout(0, 16));

        JPanel adminHeader = new JPanel();
        adminHeader.setLayout(new BoxLayout(adminHeader, BoxLayout.Y_AXIS));
        adminHeader.setOpaque(false);

        JLabel lblAdminBadge = new JLabel("TERMINAL ADMIN");
        lblAdminBadge.setFont(VanGoTheme.font(11, Font.BOLD));
        lblAdminBadge.setForeground(BRAND_ORANGE);
        lblAdminBadge.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel lblAdminTitle = new JLabel("Administrator Dashboard");
        lblAdminTitle.setFont(VanGoTheme.h2());
        lblAdminTitle.setForeground(BRAND_NAVY);
        lblAdminTitle.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel lblAdminDesc = new JLabel("<html><div style='width:340px; color:#475569; line-height:1.45;'>"
                + "Dispatch ready vans, manage route queues, configure stop fares, and add/edit drivers or vans."
                + "</div></html>");
        lblAdminDesc.setFont(VanGoTheme.font(13, Font.PLAIN));
        lblAdminDesc.setAlignmentX(Component.LEFT_ALIGNMENT);

        adminHeader.add(lblAdminBadge);
        adminHeader.add(Box.createRigidArea(new Dimension(0, 6)));
        adminHeader.add(lblAdminTitle);
        adminHeader.add(Box.createRigidArea(new Dimension(0, 8)));
        adminHeader.add(lblAdminDesc);

        JPanel adminBody = new JPanel();
        adminBody.setLayout(new BoxLayout(adminBody, BoxLayout.Y_AXIS));
        adminBody.setOpaque(false);

        JLabel lblPassAdmin = new JLabel("Passcode (optional for quick demo):");
        lblPassAdmin.setFont(VanGoTheme.font(12, Font.BOLD));
        lblPassAdmin.setForeground(TEXT_MUTED);
        lblPassAdmin.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPasswordField txtAdminPass = new JPasswordField();
        txtAdminPass.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        txtAdminPass.setFont(VanGoTheme.body());
        txtAdminPass.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(BORDER_NEUTRAL, 1, true),
                new EmptyBorder(6, 12, 6, 12)
        ));
        txtAdminPass.setAlignmentX(Component.LEFT_ALIGNMENT);

        adminBody.add(lblPassAdmin);
        adminBody.add(Box.createRigidArea(new Dimension(0, 6)));
        adminBody.add(txtAdminPass);

        ClarityButton btnLoginAdmin = new ClarityButton("Open Admin Dashboard  →", BRAND_NAVY, Color.WHITE, BRAND_NAVY, 14);
        btnLoginAdmin.setPreferredSize(new Dimension(0, 48));
        btnLoginAdmin.addActionListener(e -> {
            String pass = new String(txtAdminPass.getPassword()).trim();
            if (pass.isEmpty() || "admin123".equals(pass)) {
                txtAdminPass.setText("");
                refreshAdminTables();
                cardLayout.show(mainContainer, "ADMIN_DASHBOARD");
            } else {
                VanGoModernUI.warn(this, "Invalid Passcode", "Enter 'admin123' or leave the field blank for demo access.");
            }
        });

        cardAdmin.add(adminHeader, BorderLayout.NORTH);
        cardAdmin.add(adminBody, BorderLayout.CENTER);
        cardAdmin.add(btnLoginAdmin, BorderLayout.SOUTH);

        JPanel cardDriver = createClarityCard();
        cardDriver.setPreferredSize(new Dimension(410, 350));
        cardDriver.setLayout(new BorderLayout(0, 16));

        JPanel driverHeader = new JPanel();
        driverHeader.setLayout(new BoxLayout(driverHeader, BoxLayout.Y_AXIS));
        driverHeader.setOpaque(false);

        JLabel lblDriverBadge = new JLabel("DRIVER CONSOLE");
        lblDriverBadge.setFont(VanGoTheme.font(11, Font.BOLD));
        lblDriverBadge.setForeground(BRAND_ORANGE);
        lblDriverBadge.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel lblDriverTitle = new JLabel("Quick Driver Sign-In");
        lblDriverTitle.setFont(VanGoTheme.h2());
        lblDriverTitle.setForeground(BRAND_NAVY);
        lblDriverTitle.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel lblDriverDesc = new JLabel("<html><div style='width:340px; color:#475569; line-height:1.45;'>"
                + "Pick your name below to check your queue position, join a route lineup, or request early dispatch."
                + "</div></html>");
        lblDriverDesc.setFont(VanGoTheme.font(13, Font.PLAIN));
        lblDriverDesc.setAlignmentX(Component.LEFT_ALIGNMENT);

        driverHeader.add(lblDriverBadge);
        driverHeader.add(Box.createRigidArea(new Dimension(0, 6)));
        driverHeader.add(lblDriverTitle);
        driverHeader.add(Box.createRigidArea(new Dimension(0, 8)));
        driverHeader.add(lblDriverDesc);

        JPanel driverBody = new JPanel();
        driverBody.setLayout(new BoxLayout(driverBody, BoxLayout.Y_AXIS));
        driverBody.setOpaque(false);

        JLabel lblSelectDriver = new JLabel("Select Driver Profile:");
        lblSelectDriver.setFont(VanGoTheme.font(12, Font.BOLD));
        lblSelectDriver.setForeground(TEXT_MUTED);
        lblSelectDriver.setAlignmentX(Component.LEFT_ALIGNMENT);

        cbActiveDriverLogin = new JComboBox<>(drivers.toArray(new Driver[0]));
        VanGoModernUI.styleComboBox(cbActiveDriverLogin);
        cbActiveDriverLogin.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        cbActiveDriverLogin.setAlignmentX(Component.LEFT_ALIGNMENT);

        driverBody.add(lblSelectDriver);
        driverBody.add(Box.createRigidArea(new Dimension(0, 6)));
        driverBody.add(cbActiveDriverLogin);

        ClarityButton btnLoginDriver = new ClarityButton("Open Driver Console  →", BRAND_ORANGE, Color.WHITE, BRAND_ORANGE, 14);
        btnLoginDriver.setPreferredSize(new Dimension(0, 48));
        btnLoginDriver.addActionListener(e -> {
            loggedInDriver = (Driver) cbActiveDriverLogin.getSelectedItem();
            if (loggedInDriver != null) {
                renderDriverDashboard();
                cardLayout.show(mainContainer, "DRIVER_DASHBOARD");
            }
        });

        cardDriver.add(driverHeader, BorderLayout.NORTH);
        cardDriver.add(driverBody, BorderLayout.CENTER);
        cardDriver.add(btnLoginDriver, BorderLayout.SOUTH);

        contentBox.add(cardAdmin);
        contentBox.add(cardDriver);

        centerWrapper.add(contentBox);
        root.add(centerWrapper, BorderLayout.CENTER);
        return root;
    }

    private void refreshDriverLoginDropdown() {
        if (cbActiveDriverLogin == null) {
            return;
        }
        Driver previouslySelected = (Driver) cbActiveDriverLogin.getSelectedItem();
        cbActiveDriverLogin.setModel(new DefaultComboBoxModel<>(drivers.toArray(new Driver[0])));
        if (previouslySelected != null) {
            for (Driver d : drivers) {
                if (d.getId().equals(previouslySelected.getId())) {
                    cbActiveDriverLogin.setSelectedItem(d);
                    return;
                }
            }
        }
        if (!drivers.isEmpty()) {
            cbActiveDriverLogin.setSelectedIndex(0);
        }
    }

    // ==================== ADMINISTRATOR DASHBOARD ====================

    private JPanel buildAdminDashboardView() {
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(BG_CANVAS);
        root.add(createStatusHeader("Administrator Workspace", "Terminal Counter & Operations Control", false, false), BorderLayout.NORTH);

        JPanel body = new JPanel(new BorderLayout(0, 14));
        body.setBorder(new EmptyBorder(16, 28, 16, 28));
        body.setOpaque(false);

        JPanel kpiStrip = new JPanel(new GridLayout(1, 5, 14, 0));
        kpiStrip.setOpaque(false);
        kpiStrip.setPreferredSize(new Dimension(0, 96));
        kpiStrip.add(createStatCard("Trips Today", "0", "queued & active", BRAND_NAVY));
        kpiStrip.add(createStatCard("Ready to Dispatch", "0", "full or approved", SEMANTIC_AMBER));
        kpiStrip.add(createStatCard("Pending Approval", "0", "early-departure requests", SEMANTIC_RED));
        kpiStrip.add(createStatCard("Boarding", "0", "#1 vans accepting load", SEMANTIC_GO));
        kpiStrip.add(createStatCard("Fleet Utilization", "0%", "seats booked today", BRAND_ORANGE));
        body.add(kpiStrip, BorderLayout.NORTH);

        segmentedTabBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        segmentedTabBar.setOpaque(false);
        segmentedTabBar.setBorder(new EmptyBorder(4, 0, 4, 0));

        tabContentLayout = new CardLayout();
        tabContentPanel = new JPanel(tabContentLayout);
        tabContentPanel.setOpaque(false);

        tabContentPanel.add(buildDispatchAdminTab(), "DISPATCH");
        tabContentPanel.add(buildDriverQueueAdminTab(), "QUEUE");
        tabContentPanel.add(buildCounterTab(), "COUNTER");
        tabContentPanel.add(buildDispatchLogTab(), "LOG");
        tabContentPanel.add(buildSchedulesAdminTab(), "SCHEDULES");
        tabContentPanel.add(buildStopFaresAdminTab(), "STOP_FARES");
        tabContentPanel.add(buildVansAdminTab(), "VANS");
        tabContentPanel.add(buildDriversAdminTab(), "DRIVERS");

        addSegmentedTab("DISPATCH", "Dispatch Hub");
        addSegmentedTab("QUEUE", "Route Queue");
        addSegmentedTab("COUNTER", "Payment Counter");
        addSegmentedTab("LOG", "Dispatched Log");
        addSegmentedTab("SCHEDULES", "Schedules");
        addSegmentedTab("STOP_FARES", "Stop Fares");
        addSegmentedTab("VANS", "Fleet");
        addSegmentedTab("DRIVERS", "Drivers");

        JPanel center = new JPanel(new BorderLayout(0, 10));
        center.setOpaque(false);
        center.add(segmentedTabBar, BorderLayout.NORTH);

        JPanel tabFrame = VanGoModernUI.createRoundedCard(0, 0);
        tabFrame.setLayout(new BorderLayout());
        tabFrame.add(tabContentPanel, BorderLayout.CENTER);
        center.add(tabFrame, BorderLayout.CENTER);
        body.add(center, BorderLayout.CENTER);

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        footer.setOpaque(false);
        ClarityButton btnExitAdmin = new ClarityButton("← Back to Kiosk", CARD_SURFACE, BRAND_NAVY, BORDER_NEUTRAL, 13);
        btnExitAdmin.setPreferredSize(new Dimension(180, 40));
        btnExitAdmin.addActionListener(e -> {
            renderScheduleCards();
            refreshWelcomeMetrics();
            cardLayout.show(mainContainer, "WELCOME");
        });
        footer.add(btnExitAdmin);
        body.add(footer, BorderLayout.SOUTH);

        root.add(body, BorderLayout.CENTER);

        showTab("DISPATCH");
        refreshKpiCards();
        return root;
    }

    private JPanel createStatCard(String title, String initialValue, String sub, Color accent) {
        JPanel card = VanGoModernUI.createRoundedCard(12, 14);
        card.setLayout(new BorderLayout(12, 0));

        JPanel stripe = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(accent);
                g2.fillRoundRect(0, 4, 5, getHeight() - 8, 5, 5);
                g2.dispose();
            }
        };
        stripe.setOpaque(false);
        stripe.setPreferredSize(new Dimension(10, 0));

        JLabel lblTitle = new JLabel(title.toUpperCase());
        lblTitle.setFont(VanGoTheme.font(10, Font.BOLD));
        lblTitle.setForeground(TEXT_MUTED);

        JLabel lblValue = new JLabel(initialValue);
        lblValue.setFont(VanGoTheme.font(24, Font.BOLD));
        lblValue.setForeground(BRAND_NAVY);

        JLabel lblSub = new JLabel(sub);
        lblSub.setFont(VanGoTheme.font(10, Font.PLAIN));
        lblSub.setForeground(VanGoTheme.TEXT_TERT);

        JPanel textCol = new JPanel();
        textCol.setLayout(new BoxLayout(textCol, BoxLayout.Y_AXIS));
        textCol.setOpaque(false);
        textCol.add(lblTitle);
        textCol.add(Box.createRigidArea(new Dimension(0, 2)));
        textCol.add(lblValue);
        textCol.add(Box.createRigidArea(new Dimension(0, 2)));
        textCol.add(lblSub);

        switch (title) {
            case "Trips Today":
                kpiValueTrips = lblValue;
                break;
            case "Ready to Dispatch":
                kpiValueReady = lblValue;
                break;
            case "Pending Approval":
                kpiValuePending = lblValue;
                break;
            case "Boarding":
                kpiValueBoarding = lblValue;
                break;
            case "Fleet Utilization":
                kpiValueUtil = lblValue;
                break;
        }

        card.add(stripe, BorderLayout.WEST);
        card.add(textCol, BorderLayout.CENTER);
        return card;
    }

    private void refreshKpiCards() {
        if (kpiValueTrips != null) {
            kpiValueTrips.setText(String.valueOf(schedules.size()));
        }
        if (kpiValueReady != null) {
            kpiValueReady.setText(String.valueOf(countReady()));
        }
        if (kpiValuePending != null) {
            kpiValuePending.setText(String.valueOf(countPendingApproval()));
        }
        if (kpiValueBoarding != null) {
            kpiValueBoarding.setText(String.valueOf(countBoarding()));
        }
        if (kpiValueUtil != null) {
            kpiValueUtil.setText(fleetUtilizationPct() + "%");
        }
    }

    private int countReady() {
        int n = 0;
        for (Schedule s : schedules) {
            if (!s.isDispatched() && (s.isFull() || s.getDriverDepartureRequested())) {
                n++;
            }
        }
        return n;
    }

    private int countPendingApproval() {
        int n = 0;
        for (Schedule s : schedules) {
            if (s.getDriverDepartureRequested() && !s.isDispatched()) {
                n++;
            }
        }
        return n;
    }

    private int countBoarding() {
        int n = 0;
        for (Schedule s : schedules) {
            if (!s.isDispatched() && !s.isFull() && !s.getDriverDepartureRequested()
                    && driverQueue.positionOf(s.getDestination(), s.getVan()) == 1) {
                n++;
            }
        }
        return n;
    }

    private int fleetUtilizationPct() {
        int booked = 0, cap = 0;
        for (Schedule s : schedules) {
            booked += s.getBookedCount();
            cap += s.getCapacity();
        }
        return cap == 0 ? 0 : Math.round(booked * 100f / cap);
    }

    private void addSegmentedTab(String key, String label) {
        ClarityButton btn = new ClarityButton(label, CARD_SURFACE, TEXT_MUTED, BORDER_NEUTRAL, 12);
        btn.setPreferredSize(new Dimension(136, 38));
        btn.setBorder(new EmptyBorder(0, 0, 0, 0));
        btn.addActionListener(e -> {
            refreshAdminTables();
            showTab(key);
        });
        tabButtons.put(key, btn);
        segmentedTabBar.add(btn);
    }

    private void showTab(String key) {
        if (tabContentLayout == null) {
            return;
        }
        tabContentLayout.show(tabContentPanel, key);
        for (Map.Entry<String, ClarityButton> e : tabButtons.entrySet()) {
            boolean active = e.getKey().equals(key);
            e.getValue().setBaseBackground(active ? BRAND_NAVY : CARD_SURFACE);
            e.getValue().setForeground(active ? Color.WHITE : TEXT_MUTED);
            e.getValue().repaint();
        }
    }

    private class StatusPillRenderer extends javax.swing.table.DefaultTableCellRenderer {

        @Override
        public Component getTableCellRendererComponent(
                JTable t, Object v, boolean sel, boolean focus, int row, int col) {
            String s = String.valueOf(v);
            Color bg, fg;
            if (s.contains("READY") || s.contains("FULL")) {
                bg = VanGoTheme.WARN_BG;
                fg = SEMANTIC_AMBER;
            } else if (s.contains("APPROVAL")) {
                bg = VanGoTheme.DANGER_BG;
                fg = SEMANTIC_RED;
            } else if (s.contains("STANDBY")) {
                bg = VanGoTheme.SURFACE_ALT;
                fg = TEXT_MUTED;
            } else if (s.contains("DISPATCHED")) {
                bg = VanGoTheme.SURFACE_ALT;
                fg = VanGoTheme.TEXT_TERT;
            } else {
                bg = VanGoTheme.GO_BG;
                fg = SEMANTIC_GO;
            }
            return makeStatusPill(shortStatus(s), bg, fg);
        }

        private String shortStatus(String s) {
            if (s.contains("FULL")) {
                return "● FULL · READY TO DISPATCH";
            }
            if (s.contains("APPROVAL")) {
                return "● AWAITING APPROVAL";
            }
            if (s.contains("STANDBY")) {
                return s;
            }
            if (s.contains("DISPATCHED")) {
                return "● DISPATCHED";
            }
            if (s.contains("BOARDING")) {
                return "● #1 BOARDING NOW";
            }
            return s;
        }
    }

    private JLabel makeStatusPill(String text, Color bg, Color fg) {
        JLabel pill = new JLabel(text, SwingConstants.CENTER) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(bg);
                g2.fillRoundRect(4, 6, getWidth() - 8, getHeight() - 12, 20, 20);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        pill.setOpaque(false);
        pill.setFont(VanGoTheme.font(10, Font.BOLD));
        pill.setForeground(fg);
        pill.setBorder(new EmptyBorder(4, 10, 4, 10));
        return pill;
    }

    private JPanel buildDispatchAdminTab() {
        JPanel panel = new JPanel(new BorderLayout(16, 0));
        panel.setBorder(new EmptyBorder(16, 16, 16, 16));
        panel.setOpaque(false);

        String[] cols = {"Trip ID", "Destination", "Queue #", "Queue Date", "Occupancy", "Vehicle", "Driver", "Status"};
        modelDispatch = new DefaultTableModel(cols, 0) {
            @Override
            public boolean isCellEditable(int r, int c) {
                return false;
            }
        };
        JTable table = createClarityTable(modelDispatch);
        table.setRowHeight(46);
        table.getColumnModel().getColumn(7).setCellRenderer(new StatusPillRenderer());

        JScrollPane scroll = VanGoModernUI.wrapTable(table);

        JPanel actionCard = createClarityCard();
        actionCard.setLayout(new BoxLayout(actionCard, BoxLayout.Y_AXIS));
        actionCard.setPreferredSize(new Dimension(280, 0));

        JLabel actTitle = new JLabel("Quick Dispatch");
        actTitle.setFont(VanGoTheme.h3());
        actTitle.setForeground(BRAND_NAVY);
        actTitle.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel actHint = new JLabel("<html><div style='width:230px; color:#475569; line-height:1.45;'>"
                + "Select a trip row on the left to dispatch a full van or approve early departure."
                + "</div></html>");
        actHint.setFont(VanGoTheme.font(12, Font.PLAIN));
        actHint.setAlignmentX(Component.LEFT_ALIGNMENT);

        ClarityButton btnApproveDispatch = new ClarityButton("Approve & Dispatch", BRAND_ORANGE, Color.WHITE, BRAND_ORANGE, 13);
        btnApproveDispatch.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        btnApproveDispatch.setAlignmentX(Component.LEFT_ALIGNMENT);

        ClarityButton btnRejectEarly = new ClarityButton("Reject Early Request", SEMANTIC_RED, Color.WHITE, SEMANTIC_RED, 13);
        btnRejectEarly.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        btnRejectEarly.setAlignmentX(Component.LEFT_ALIGNMENT);

        actionCard.add(actTitle);
        actionCard.add(Box.createRigidArea(new Dimension(0, 6)));
        actionCard.add(actHint);
        actionCard.add(Box.createRigidArea(new Dimension(0, 20)));
        actionCard.add(btnApproveDispatch);
        actionCard.add(Box.createRigidArea(new Dimension(0, 10)));
        actionCard.add(btnRejectEarly);

        btnApproveDispatch.addActionListener(e -> {
            int selectedRow = table.getSelectedRow();
            if (selectedRow < 0) {
                VanGoModernUI.warn(this, "Select a Trip", "Please click a trip row in the dispatch queue first.");
                return;
            }
            String tripId = (String) modelDispatch.getValueAt(selectedRow, 0);
            Schedule sch = findScheduleById(tripId);
            if (sch != null) {
                executeDispatchFlow(sch);
            }
        });

        btnRejectEarly.addActionListener(e -> {
            int selectedRow = table.getSelectedRow();
            if (selectedRow < 0) {
                VanGoModernUI.warn(this, "Select a Trip", "Please select a trip with an early departure request first.");
                return;
            }
            String tripId = (String) modelDispatch.getValueAt(selectedRow, 0);
            Schedule sch = findScheduleById(tripId);
            if (sch != null && sch.getDriverDepartureRequested()) {
                String reason = VanGoModernUI.promptInput(
                        this,
                        "Reject Early Departure",
                        "Provide a brief reason for the driver:",
                        "Insufficient passengers — wait until van fills up"
                );
                if (reason == null) {
                    return;
                }
                if (reason.trim().isEmpty()) {
                    reason = "Insufficient passengers — wait until van fills up";
                }

                sch.setDriverDepartureRequested(false);
                sch.setState(Schedule.DispatchState.SCHEDULED);
                sch.setRejectionReason(reason);

                VanGoModernUI.info(this, "Request Rejected", "Early departure rejected. The van remains open for boarding.");
                refreshAdminTables();
            } else {
                VanGoModernUI.warn(this, "No Pending Request", "The selected trip does not have an active early departure request.");
            }
        });

        panel.add(scroll, BorderLayout.CENTER);
        panel.add(actionCard, BorderLayout.EAST);
        return panel;
    }

    private JPanel buildDispatchLogTab() {
        JPanel panel = new JPanel(new BorderLayout(16, 0));
        panel.setBorder(new EmptyBorder(16, 16, 16, 16));
        panel.setOpaque(false);

        String[] cols = {"Trip ID", "Destination", "Dispatch Rule", "Vehicle", "Driver", "Dispatched At", "Corridor"};
        modelDispatchLog = new DefaultTableModel(cols, 0) {
            @Override
            public boolean isCellEditable(int r, int c) {
                return false;
            }
        };
        JTable table = createClarityTable(modelDispatchLog);
        panel.add(VanGoModernUI.wrapTable(table), BorderLayout.CENTER);
        return panel;
    }

    private void executeDispatchFlow(Schedule schedule) {
        String dest = schedule.getDestination();
        Van frontVan = driverQueue.peek(dest);

        if (frontVan == null) {
            driverQueue.enqueueIfAbsent(dest, schedule.getVan());
            frontVan = driverQueue.peek(dest);
        }

        if (!frontVan.getId().equals(schedule.getVan().getId())) {
            String message = String.format(
                    "Route: %s\n"
                    + "Selected Van: %s (%s) — Queue #%d\n"
                    + "Queue #1 Leader: %s (%s) driven by %s\n\n"
                    + "Queue #1 must depart before later vans in line.",
                    dest,
                    schedule.getVan().getModel(), schedule.getVan().getPlateNumber(), driverQueue.positionOf(dest, schedule.getVan()),
                    frontVan.getModel(), frontVan.getPlateNumber(), frontVan.getDriver().getName()
            );
            VanGoModernUI.warn(this, "FCFS Queue Order Lock", message);
            return;
        }

        int booked = schedule.getBookedCount();
        int cap = schedule.getCapacity();
        int minRequired = (int) Math.ceil(cap * MIN_EARLY_LOAD_RATIO);

        if (!schedule.isFull() && !schedule.getDriverDepartureRequested()) {
            VanGoModernUI.warn(this,
                    "Van Not Full Yet",
                    "Current Load: " + booked + " / " + cap + " passengers.\n"
                    + "A van must reach 100% capacity, or have an early departure request with at least "
                    + minRequired + " passengers (70% load).");
            return;
        }

        if (!schedule.isFull() && booked < minRequired) {
            VanGoModernUI.warn(this,
                    "Minimum Load Not Met",
                    "Current Load: " + booked + " / " + cap + " passengers.\n"
                    + "At least " + minRequired + " passengers (70%) are required for early departure.");
            return;
        }

        driverQueue.dequeue(dest);
        removeQueueDate(dest, schedule.getVan());
        schedule.setDispatched(true);
        schedule.setDriverDepartureRequested(false);
        schedule.getVan().incrementTripsCompleted();
        schedule.setDispatchedAt(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")));

        Van nextInLine = driverQueue.peek(dest);
        String nextMsg = (nextInLine != null)
                ? ("Next Boarding (#1 Now): " + nextInLine.getModel() + " [" + nextInLine.getPlateNumber() + "] — " + nextInLine.getDriver().getName())
                : ("No standby vans waiting in the " + dest + " queue.");

        VanGoModernUI.info(this,
                "Trip Dispatched",
                "Trip ID: " + schedule.getId() + " (" + dest + ")\n"
                + "Passenger Load: " + booked + " / " + cap + "\n"
                + "Vehicle: " + schedule.getVan().getModel() + " (" + schedule.getVan().getPlateNumber() + ")\n"
                + "Driver: " + schedule.getVan().getDriver().getName() + "\n\n"
                + nextMsg);

        refreshAdminTables();
        renderScheduleCards();
        refreshWelcomeMetrics();
    }

    private JPanel buildDriverQueueAdminTab() {
        JPanel panel = new JPanel(new BorderLayout(16, 12));
        panel.setBorder(new EmptyBorder(16, 16, 16, 16));
        panel.setOpaque(false);

        JPanel topFilter = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        topFilter.setOpaque(false);

        JLabel lblFilter = new JLabel("Filter Route:");
        lblFilter.setFont(VanGoTheme.font(13, Font.BOLD));
        lblFilter.setForeground(BRAND_NAVY);

        List<String> filterItems = new ArrayList<>();
        filterItems.add("All Routes (Masterlist)");
        filterItems.addAll(RouteCorridor.getKnownDestinations());
        cbAdminQueueRouteFilter = new JComboBox<>(filterItems.toArray(new String[0]));
        VanGoModernUI.styleComboBox(cbAdminQueueRouteFilter);
        cbAdminQueueRouteFilter.setPreferredSize(new Dimension(240, 38));
        cbAdminQueueRouteFilter.addActionListener(e -> refreshAdminTables());

        topFilter.add(lblFilter);
        topFilter.add(cbAdminQueueRouteFilter);

        String[] cols = {"Route", "Queue #", "Queue Date", "Van Model", "Plate No", "Driver Name", "Occupancy", "Status"};
        modelQueue = new DefaultTableModel(cols, 0) {
            @Override
            public boolean isCellEditable(int r, int c) {
                return false;
            }
        };
        JTable table = createClarityTable(modelQueue);
        JScrollPane scroll = VanGoModernUI.wrapTable(table);

        JPanel ctrlCard = createClarityCard();
        ctrlCard.setLayout(new BoxLayout(ctrlCard, BoxLayout.Y_AXIS));
        ctrlCard.setPreferredSize(new Dimension(280, 0));

        JLabel ctrlTitle = new JLabel("Queue Actions");
        ctrlTitle.setFont(VanGoTheme.h3());
        ctrlTitle.setForeground(BRAND_NAVY);
        ctrlTitle.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel ctrlDesc = new JLabel("<html><div style='width:230px; color:#475569; line-height:1.45;'>"
                + "Select a queued row to change its Queue Date or remove an absent driver."
                + "</div></html>");
        ctrlDesc.setFont(VanGoTheme.font(12, Font.PLAIN));
        ctrlDesc.setAlignmentX(Component.LEFT_ALIGNMENT);

        ClarityButton btnEditDate = new ClarityButton("Edit Queue Date", BRAND_NAVY, Color.WHITE, BRAND_NAVY, 13);
        btnEditDate.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        btnEditDate.setAlignmentX(Component.LEFT_ALIGNMENT);

        ClarityButton btnForfeit = new ClarityButton("Forfeit Absent Driver", SEMANTIC_RED, Color.WHITE, SEMANTIC_RED, 13);
        btnForfeit.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        btnForfeit.setAlignmentX(Component.LEFT_ALIGNMENT);

        ctrlCard.add(ctrlTitle);
        ctrlCard.add(Box.createRigidArea(new Dimension(0, 6)));
        ctrlCard.add(ctrlDesc);
        ctrlCard.add(Box.createRigidArea(new Dimension(0, 20)));
        ctrlCard.add(btnEditDate);
        ctrlCard.add(Box.createRigidArea(new Dimension(0, 10)));
        ctrlCard.add(btnForfeit);

        btnEditDate.addActionListener(e -> {
            int row = table.getSelectedRow();
            if (row < 0) {
                VanGoModernUI.warn(this, "Select a Row", "Please select a queued van row first.");
                return;
            }
            String route = (String) modelQueue.getValueAt(row, 0);
            String currentDate = (String) modelQueue.getValueAt(row, 2);
            String plate = (String) modelQueue.getValueAt(row, 4);
            Van targetVan = findVanByPlate(plate);
            if (targetVan == null) {
                return;
            }

            String newDate = VanGoModernUI.promptInput(
                    this,
                    "Edit Queue Date",
                    "Enter new Queue Date (YYYY-MM-DD) for " + targetVan.getModel() + " (" + plate + "):",
                    currentDate
            );
            if (newDate != null && !newDate.trim().isEmpty()) {
                setQueueDate(route, targetVan, newDate.trim());
                refreshAdminTables();
                renderScheduleCards();
                VanGoModernUI.info(this, "Queue Date Updated", "Updated queue date to " + newDate.trim() + ".");
            }
        });

        btnForfeit.addActionListener(e -> {
            int row = table.getSelectedRow();
            if (row < 0) {
                VanGoModernUI.warn(this, "Select a Row", "Please select a queued driver row to forfeit.");
                return;
            }
            String route = (String) modelQueue.getValueAt(row, 0);
            String qPosStr = (String) modelQueue.getValueAt(row, 1);
            String plate = (String) modelQueue.getValueAt(row, 4);
            String driverName = (String) modelQueue.getValueAt(row, 5);
            Van targetVan = findVanByPlate(plate);
            if (targetVan == null) {
                return;
            }

            boolean confirmed = VanGoModernUI.confirm(
                    this,
                    "Forfeit Queue Slot",
                    "Remove " + driverName + " (" + plate + ") at " + qPosStr + " on the " + route + " route?\n"
                    + "The next van in line will move up immediately.",
                    "Forfeit Slot",
                    "Cancel"
            );
            if (confirmed) {
                forfeitDriverFromRoute(route, targetVan);
            }
        });

        panel.add(topFilter, BorderLayout.NORTH);
        panel.add(scroll, BorderLayout.CENTER);
        panel.add(ctrlCard, BorderLayout.EAST);
        return panel;
    }

    private void forfeitDriverFromRoute(String route, Van van) {
        driverQueue.removeVan(route, van);
        removeQueueDate(route, van);

        schedules.removeIf(s -> !s.isDispatched()
                && s.getDestination().equalsIgnoreCase(route)
                && s.getVan().getId().equals(van.getId()));

        Van nextUp = driverQueue.peek(route);
        String promoMsg = (nextUp != null)
                ? ("Promoted to #1 Boarding: " + nextUp.getModel() + " (" + nextUp.getPlateNumber() + ") — " + nextUp.getDriver().getName())
                : ("No other vans waiting in the " + route + " queue.");

        refreshAdminTables();
        renderScheduleCards();
        refreshWelcomeMetrics();
        if (loggedInDriver != null) {
            renderDriverDashboard();
        }

        VanGoModernUI.info(this,
                "Queue Slot Forfeited",
                "Removed: " + van.getDriver().getName() + " (" + van.getPlateNumber() + ") from " + route + "\n\n"
                + promoMsg);
    }

    private Van findVanByPlate(String plate) {
        if (plate == null) {
            return null;
        }
        for (Van v : vans) {
            if (v.getPlateNumber().equalsIgnoreCase(plate.trim())) {
                return v;
            }
        }
        return null;
    }

    private Van findVanById(String id) {
        if (id == null) {
            return null;
        }
        for (Van v : vans) {
            if (v.getId().equalsIgnoreCase(id.trim())) {
                return v;
            }
        }
        return null;
    }

    private Driver findDriverById(String id) {
        if (id == null) {
            return null;
        }
        for (Driver d : drivers) {
            if (d.getId().equalsIgnoreCase(id.trim())) {
                return d;
            }
        }
        return null;
    }

    private JPanel buildCounterTab() {
        JPanel panel = new JPanel(new BorderLayout(16, 0));
        panel.setBorder(new EmptyBorder(16, 16, 16, 16));
        panel.setOpaque(false);

        JPanel left = createClarityCard();
        left.setLayout(new BoxLayout(left, BoxLayout.Y_AXIS));
        left.setPreferredSize(new Dimension(320, 0));

        JLabel title = new JLabel("Lookup Booking");
        title.setFont(VanGoTheme.h3());
        title.setForeground(BRAND_NAVY);
        title.setAlignmentX(Component.LEFT_ALIGNMENT);

        JTextField txtSearch = VanGoModernUI.createStyledTextField("Enter Booking Ref (e.g. VG-123456)");
        txtSearch.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        txtSearch.setAlignmentX(Component.LEFT_ALIGNMENT);

        ClarityButton btnSearch = new ClarityButton("Find Pass", BRAND_NAVY, Color.WHITE, BRAND_NAVY, 13);
        btnSearch.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        btnSearch.setAlignmentX(Component.LEFT_ALIGNMENT);

        ClarityButton btnConfirmPay = new ClarityButton("Confirm Payment & Issue Ticket", BRAND_ORANGE, Color.WHITE, BRAND_ORANGE, 13);
        btnConfirmPay.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        btnConfirmPay.setAlignmentX(Component.LEFT_ALIGNMENT);
        btnConfirmPay.setEnabled(false);

        left.add(title);
        left.add(Box.createRigidArea(new Dimension(0, 16)));
        left.add(txtSearch);
        left.add(Box.createRigidArea(new Dimension(0, 10)));
        left.add(btnSearch);
        left.add(Box.createVerticalGlue());
        left.add(btnConfirmPay);

        JTextArea txtReceipt = new JTextArea();
        txtReceipt.setEditable(false);
        txtReceipt.setFont(VanGoTheme.body());
        txtReceipt.setBorder(new EmptyBorder(18, 20, 18, 20));
        JScrollPane scroll = new JScrollPane(txtReceipt);
        scroll.setBorder(new LineBorder(BORDER_NEUTRAL, 1, true));

        btnSearch.addActionListener(e -> {
            String ref = txtSearch.getText().trim();
            if (bookingDatabase.containsKey(ref)) {
                Booking b = bookingDatabase.get(ref);
                txtReceipt.setText(
                        "BOOKING REFERENCE: " + b.getReferenceNo() + "\n"
                        + "Passenger: " + b.getPassengerName() + " (" + b.getPassengerContact() + ")\n"
                        + "Route Van: " + b.getSchedule().getDestination() + "\n"
                        + "Dispatch Rule: " + b.getSchedule().getDepartureTime() + "\n"
                        + "Seats: " + b.getSelectedSeats() + "\n"
                        + "Total Due: ₱" + String.format("%.2f", b.getTotalAmount()) + "\n"
                        + "Status: " + b.getStatus()
                );
                btnConfirmPay.setEnabled(true);
            } else {
                txtReceipt.setText("No booking found for reference: " + ref);
                btnConfirmPay.setEnabled(false);
            }
        });

        btnConfirmPay.addActionListener(e -> {
            String ref = txtSearch.getText().trim();
            Booking b = bookingDatabase.get(ref);
            if (b != null) {
                b.setStatus("PAID — BOARDING PASS ISSUED");
                txtReceipt.append("\n\n>>> PAYMENT CONFIRMED AT "
                        + LocalDateTime.now().format(DateTimeFormatter.ofPattern("HH:mm")) + " <<<");
                btnConfirmPay.setEnabled(false);
                VanGoModernUI.info(this, "Payment Confirmed", "Boarding pass issued for " + b.getPassengerName() + ".");
            }
        });

        panel.add(left, BorderLayout.WEST);
        panel.add(scroll, BorderLayout.CENTER);
        return panel;
    }

    private JPanel buildSchedulesAdminTab() {
        JPanel panel = new JPanel(new BorderLayout(15, 0));
        panel.setBorder(new EmptyBorder(16, 16, 16, 16));
        panel.setOpaque(false);

        String[] cols = {"ID", "Destination", "Queue #", "Queue Date", "Dispatch Rule", "End Fare", "Assigned Van", "Driver"};
        modelSchedules = new DefaultTableModel(cols, 0) {
            @Override
            public boolean isCellEditable(int r, int c) {
                return false;
            }
        };
        JTable table = createClarityTable(modelSchedules);
        panel.add(VanGoModernUI.wrapTable(table), BorderLayout.CENTER);
        return panel;
    }

    // ==================== STOP FARES TAB (PER-STOP FARE PRICING) ====================

    private JPanel buildStopFaresAdminTab() {
        JPanel panel = new JPanel(new BorderLayout(16, 0));
        panel.setBorder(new EmptyBorder(16, 16, 16, 16));
        panel.setOpaque(false);

        String[] cols = {"Origin Terminal", "Drop-Off Stop", "Fare per Seat (PHP)"};
        modelStopFares = new DefaultTableModel(cols, 0) {
            @Override
            public boolean isCellEditable(int r, int c) {
                return false;
            }
        };
        JTable table = createClarityTable(modelStopFares);
        JScrollPane scroll = VanGoModernUI.wrapTable(table);

        JPanel actionCard = createClarityCard();
        actionCard.setLayout(new BoxLayout(actionCard, BoxLayout.Y_AXIS));
        actionCard.setPreferredSize(new Dimension(290, 0));

        JLabel title = new JLabel("Stop Fare Tariff");
        title.setFont(VanGoTheme.h3());
        title.setForeground(BRAND_NAVY);
        title.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel hint = new JLabel("<html><div style='width:240px; color:#475569; line-height:1.45;'>"
                + "All trips originate from <b>Ormoc City Terminal</b>. Set or update the fare price for each individual drop-off stop."
                + "</div></html>");
        hint.setFont(VanGoTheme.font(12, Font.PLAIN));
        hint.setAlignmentX(Component.LEFT_ALIGNMENT);

        ClarityButton btnAddStopFare = new ClarityButton("+ Add Stop Fare", BRAND_ORANGE, Color.WHITE, BRAND_ORANGE, 13);
        btnAddStopFare.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        btnAddStopFare.setAlignmentX(Component.LEFT_ALIGNMENT);
        btnAddStopFare.addActionListener(e -> showAddOrEditStopFareDialog(null));

        ClarityButton btnEditStopFare = new ClarityButton("Edit Selected Stop Fare", BRAND_NAVY, Color.WHITE, BRAND_NAVY, 13);
        btnEditStopFare.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        btnEditStopFare.setAlignmentX(Component.LEFT_ALIGNMENT);
        btnEditStopFare.addActionListener(e -> {
            int row = table.getSelectedRow();
            if (row < 0) {
                VanGoModernUI.warn(this, "Select a Stop", "Please click a stop row in the table first to edit its fare.");
                return;
            }
            String stopName = (String) modelStopFares.getValueAt(row, 1);
            showAddOrEditStopFareDialog(stopName);
        });

        actionCard.add(title);
        actionCard.add(Box.createRigidArea(new Dimension(0, 6)));
        actionCard.add(hint);
        actionCard.add(Box.createRigidArea(new Dimension(0, 20)));
        actionCard.add(btnAddStopFare);
        actionCard.add(Box.createRigidArea(new Dimension(0, 10)));
        actionCard.add(btnEditStopFare);

        panel.add(scroll, BorderLayout.CENTER);
        panel.add(actionCard, BorderLayout.EAST);
        return panel;
    }

    private void showAddOrEditStopFareDialog(String existingStopName) {
        boolean isEdit = (existingStopName != null);

        JPanel form = new JPanel();
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));

        JLabel lblOrigin = new JLabel("Origin Terminal: Ormoc City (Fixed)");
        lblOrigin.setFont(VanGoTheme.font(12, Font.BOLD));
        lblOrigin.setForeground(BRAND_ORANGE);
        lblOrigin.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel lblStop = new JLabel("Drop-Off Stop Name *");
        lblStop.setFont(VanGoTheme.font(12, Font.BOLD));
        lblStop.setForeground(BRAND_NAVY);
        lblStop.setAlignmentX(Component.LEFT_ALIGNMENT);

        JTextField txtStopName = createClarityTextField();
        txtStopName.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
        txtStopName.setAlignmentX(Component.LEFT_ALIGNMENT);
        if (isEdit) {
            txtStopName.setText(existingStopName);
            txtStopName.setEditable(false);
        }

        JLabel lblFare = new JLabel("Fare Price in PHP (₱) *");
        lblFare.setFont(VanGoTheme.font(12, Font.BOLD));
        lblFare.setForeground(BRAND_NAVY);
        lblFare.setAlignmentX(Component.LEFT_ALIGNMENT);

        JTextField txtFare = createClarityTextField();
        txtFare.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
        txtFare.setAlignmentX(Component.LEFT_ALIGNMENT);
        if (isEdit) {
            txtFare.setText(String.format("%.2f", getFareForStop(existingStopName)));
        }

        form.add(lblOrigin);
        form.add(Box.createRigidArea(new Dimension(0, 10)));
        form.add(lblStop);
        form.add(Box.createRigidArea(new Dimension(0, 4)));
        form.add(txtStopName);
        form.add(Box.createRigidArea(new Dimension(0, 10)));
        form.add(lblFare);
        form.add(Box.createRigidArea(new Dimension(0, 4)));
        form.add(txtFare);

        JScrollPane formScroll = wrapFormInScroll(form, 440, 220);

        while (true) {
            boolean saved = VanGoModernUI.promptCustomPanel(
                    this,
                    isEdit ? ("Edit Stop Fare — " + existingStopName) : "Add New Stop Fare",
                    "TARIFF",
                    formScroll,
                    "Save Fare"
            );
            if (!saved) {
                return;
            }

            String stopName = txtStopName.getText().trim();
            String fareStr = txtFare.getText().trim();

            if (stopName.isEmpty() || fareStr.isEmpty()) {
                VanGoModernUI.warn(this, "Missing Details", "Please enter both the stop name and fare amount.");
                continue;
            }

            if (stopName.equalsIgnoreCase("Ormoc City") || stopName.equalsIgnoreCase("Ormoc")) {
                VanGoModernUI.warn(this, "Invalid Stop", "Ormoc City is the starting terminal and cannot be added as a drop-off stop.");
                continue;
            }

            double fareVal;
            try {
                fareVal = Double.parseDouble(fareStr);
                if (fareVal <= 0) {
                    VanGoModernUI.warn(this, "Invalid Fare", "Fare amount must be greater than ₱0.00.");
                    continue;
                }
            } catch (NumberFormatException ex) {
                VanGoModernUI.warn(this, "Invalid Fare", "Please enter a valid numeric price (e.g., 180 or 180.00).");
                continue;
            }

            stopFares.put(stopName, fareVal);

            for (Schedule s : schedules) {
                if (s.getDestination().equalsIgnoreCase(stopName)) {
                    s.setFare(fareVal);
                }
            }

            refreshAdminTables();
            renderScheduleCards();

            VanGoModernUI.info(this,
                    "Stop Fare Saved",
                    "Route: Ormoc City → " + stopName + "\n"
                    + "Updated Fare: ₱" + String.format("%.2f", fareVal));
            return;
        }
    }

    // ==================== ADD & EDIT VAN (FLEET TAB) ====================

    private JPanel buildVansAdminTab() {
        JPanel panel = new JPanel(new BorderLayout(16, 0));
        panel.setBorder(new EmptyBorder(16, 16, 16, 16));
        panel.setOpaque(false);

        String[] cols = {"ID", "Model", "Plate Number", "Capacity", "Driver"};
        modelVans = new DefaultTableModel(cols, 0) {
            @Override
            public boolean isCellEditable(int r, int c) {
                return false;
            }
        };
        JTable table = createClarityTable(modelVans);
        JScrollPane scroll = VanGoModernUI.wrapTable(table);

        JPanel actionCard = createClarityCard();
        actionCard.setLayout(new BoxLayout(actionCard, BoxLayout.Y_AXIS));
        actionCard.setPreferredSize(new Dimension(280, 0));

        JLabel title = new JLabel("Fleet Management");
        title.setFont(VanGoTheme.h3());
        title.setForeground(BRAND_NAVY);
        title.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel hint = new JLabel("<html><div style='width:230px; color:#475569; line-height:1.45;'>"
                + "Register a new van or select an existing row in the table to edit its plate, capacity, or driver."
                + "</div></html>");
        hint.setFont(VanGoTheme.font(12, Font.PLAIN));
        hint.setAlignmentX(Component.LEFT_ALIGNMENT);

        ClarityButton btnAddVan = new ClarityButton("+ Add Van", BRAND_ORANGE, Color.WHITE, BRAND_ORANGE, 13);
        btnAddVan.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        btnAddVan.setAlignmentX(Component.LEFT_ALIGNMENT);
        btnAddVan.addActionListener(e -> showAddOrEditVanDialog(null));

        ClarityButton btnEditVan = new ClarityButton("Edit Selected Van", BRAND_NAVY, Color.WHITE, BRAND_NAVY, 13);
        btnEditVan.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        btnEditVan.setAlignmentX(Component.LEFT_ALIGNMENT);
        btnEditVan.addActionListener(e -> {
            int row = table.getSelectedRow();
            if (row < 0) {
                VanGoModernUI.warn(this, "Select a Van", "Please select a van row in the table first to edit its details.");
                return;
            }
            String vanId = (String) modelVans.getValueAt(row, 0);
            Van target = findVanById(vanId);
            if (target != null) {
                showAddOrEditVanDialog(target);
            }
        });

        actionCard.add(title);
        actionCard.add(Box.createRigidArea(new Dimension(0, 6)));
        actionCard.add(hint);
        actionCard.add(Box.createRigidArea(new Dimension(0, 20)));
        actionCard.add(btnAddVan);
        actionCard.add(Box.createRigidArea(new Dimension(0, 10)));
        actionCard.add(btnEditVan);

        panel.add(scroll, BorderLayout.CENTER);
        panel.add(actionCard, BorderLayout.EAST);
        return panel;
    }

    private void showAddOrEditVanDialog(Van existingVan) {
        if (drivers.isEmpty()) {
            VanGoModernUI.warn(this, "No Drivers Available", "Please add a driver first before registering or editing a van.");
            return;
        }

        boolean isEdit = (existingVan != null);
        String vanId = isEdit ? existingVan.getId() : String.format("VAN%02d", vans.size() + 1);

        JPanel form = new JPanel();
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));

        JLabel lblIdInfo = new JLabel((isEdit ? "Editing Van ID: " : "Assigned Van ID: ") + vanId);
        lblIdInfo.setFont(VanGoTheme.font(12, Font.BOLD));
        lblIdInfo.setForeground(BRAND_ORANGE);
        lblIdInfo.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel lblModel = new JLabel("Vehicle Model *");
        lblModel.setFont(VanGoTheme.font(12, Font.BOLD));
        lblModel.setForeground(BRAND_NAVY);
        lblModel.setAlignmentX(Component.LEFT_ALIGNMENT);

        String[] models = {
            MODEL_HIACE_COMMUTER,
            MODEL_HIACE_DELUXE,
            MODEL_NISSAN_NV350,
            MODEL_NISSAN_URVAN
        };
        JComboBox<String> cbModel = new JComboBox<>(models);
        VanGoModernUI.styleComboBox(cbModel);
        cbModel.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
        cbModel.setAlignmentX(Component.LEFT_ALIGNMENT);
        if (isEdit) {
            cbModel.setSelectedItem(existingVan.getModel());
        }

        JLabel lblPlate = new JLabel("Plate Number * (e.g., HAA-1234 or NC-1092)");
        lblPlate.setFont(VanGoTheme.font(12, Font.BOLD));
        lblPlate.setForeground(BRAND_NAVY);
        lblPlate.setAlignmentX(Component.LEFT_ALIGNMENT);

        JTextField txtPlate = createClarityTextField();
        txtPlate.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
        txtPlate.setAlignmentX(Component.LEFT_ALIGNMENT);
        if (isEdit) {
            txtPlate.setText(existingVan.getPlateNumber());
        }

        JLabel lblCap = new JLabel("Passenger Capacity * (e.g., 14 or 15)");
        lblCap.setFont(VanGoTheme.font(12, Font.BOLD));
        lblCap.setForeground(BRAND_NAVY);
        lblCap.setAlignmentX(Component.LEFT_ALIGNMENT);

        JTextField txtCap = createClarityTextField();
        txtCap.setText(isEdit ? String.valueOf(existingVan.getCapacity()) : "14");
        txtCap.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
        txtCap.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel lblDriver = new JLabel("Assigned Driver *");
        lblDriver.setFont(VanGoTheme.font(12, Font.BOLD));
        lblDriver.setForeground(BRAND_NAVY);
        lblDriver.setAlignmentX(Component.LEFT_ALIGNMENT);

        JComboBox<Driver> cbDriver = new JComboBox<>(drivers.toArray(new Driver[0]));
        VanGoModernUI.styleComboBox(cbDriver);
        cbDriver.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
        cbDriver.setAlignmentX(Component.LEFT_ALIGNMENT);
        if (isEdit && existingVan.getDriver() != null) {
            cbDriver.setSelectedItem(existingVan.getDriver());
        }

        form.add(lblIdInfo);
        form.add(Box.createRigidArea(new Dimension(0, 10)));
        form.add(lblModel);
        form.add(Box.createRigidArea(new Dimension(0, 4)));
        form.add(cbModel);
        form.add(Box.createRigidArea(new Dimension(0, 10)));
        form.add(lblPlate);
        form.add(Box.createRigidArea(new Dimension(0, 4)));
        form.add(txtPlate);
        form.add(Box.createRigidArea(new Dimension(0, 10)));
        form.add(lblCap);
        form.add(Box.createRigidArea(new Dimension(0, 4)));
        form.add(txtCap);
        form.add(Box.createRigidArea(new Dimension(0, 10)));
        form.add(lblDriver);
        form.add(Box.createRigidArea(new Dimension(0, 4)));
        form.add(cbDriver);

        // Wrap in a JScrollPane so Assigned Driver is always reachable by scrolling
        JScrollPane formScroll = wrapFormInScroll(form, 440, 270);

        while (true) {
            boolean saved = VanGoModernUI.promptCustomPanel(
                    this,
                    isEdit ? ("Edit Van — " + vanId) : "Register New Van",
                    "FLEET",
                    formScroll,
                    isEdit ? "Update Van" : "Save Van"
            );
            if (!saved) {
                return;
            }

            String model = (String) cbModel.getSelectedItem();
            String plate = txtPlate.getText().trim().toUpperCase();
            String capStr = txtCap.getText().trim();
            Driver selectedDriver = (Driver) cbDriver.getSelectedItem();

            if (model == null || plate.isEmpty() || capStr.isEmpty() || selectedDriver == null) {
                VanGoModernUI.warn(this, "Required Details Missing", "Please complete Model, Plate Number, Capacity, and Assigned Driver.");
                continue;
            }

            Van duplicatePlateVan = findVanByPlate(plate);
            if (duplicatePlateVan != null && (!isEdit || !duplicatePlateVan.getId().equals(existingVan.getId()))) {
                VanGoModernUI.warn(this, "Duplicate Plate Number", "A van with plate number '" + plate + "' is already registered.");
                continue;
            }

            int capacity;
            try {
                capacity = Integer.parseInt(capStr);
                if (capacity < 4 || capacity > 30) {
                    VanGoModernUI.warn(this, "Invalid Capacity", "Please enter a valid van seating capacity between 4 and 30.");
                    continue;
                }
            } catch (NumberFormatException ex) {
                VanGoModernUI.warn(this, "Invalid Capacity", "Capacity must be a whole number (e.g., 14 or 15).");
                continue;
            }

            String bgImage = resolveLayoutImageForModel(model);
            if (isEdit) {
                existingVan.setModel(model);
                existingVan.setPlateNumber(plate);
                existingVan.setCapacity(capacity);
                existingVan.setDriver(selectedDriver);
                existingVan.setLayoutImagePath(bgImage);
            } else {
                Van newVan = new Van(vanId, model, plate, capacity, selectedDriver, bgImage);
                vans.add(newVan);
            }

            refreshAdminTables();
            renderScheduleCards();
            if (loggedInDriver != null) {
                renderDriverDashboard();
            }

            VanGoModernUI.info(this,
                    isEdit ? "Van Updated" : "Van Registered",
                    "Van ID: " + vanId + "\n"
                    + "Model: " + model + "\n"
                    + "Plate Number: " + plate + "\n"
                    + "Capacity: " + capacity + " seats\n"
                    + "Assigned Driver: " + selectedDriver.getName());
            return;
        }
    }

    private String resolveLayoutImageForModel(String model) {
        if (MODEL_HIACE_DELUXE.equalsIgnoreCase(model)) {
            return VanLayout.IMG_DELUXE;
        }
        if (MODEL_NISSAN_NV350.equalsIgnoreCase(model)) {
            return VanLayout.IMG_NV350;
        }
        if (MODEL_NISSAN_URVAN.equalsIgnoreCase(model)) {
            return VanLayout.IMG_CARGO;
        }
        return VanLayout.IMG_COMMUTER;
    }

    // ==================== ADD & EDIT DRIVER (DRIVERS TAB) ====================

    private JPanel buildDriversAdminTab() {
        JPanel panel = new JPanel(new BorderLayout(16, 0));
        panel.setBorder(new EmptyBorder(16, 16, 16, 16));
        panel.setOpaque(false);

        String[] cols = {"ID", "Full Name", "License Number", "Phone"};
        modelDrivers = new DefaultTableModel(cols, 0) {
            @Override
            public boolean isCellEditable(int r, int c) {
                return false;
            }
        };
        JTable table = createClarityTable(modelDrivers);
        JScrollPane scroll = VanGoModernUI.wrapTable(table);

        JPanel actionCard = createClarityCard();
        actionCard.setLayout(new BoxLayout(actionCard, BoxLayout.Y_AXIS));
        actionCard.setPreferredSize(new Dimension(280, 0));

        JLabel title = new JLabel("Driver Registry");
        title.setFont(VanGoTheme.h3());
        title.setForeground(BRAND_NAVY);
        title.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel hint = new JLabel("<html><div style='width:230px; color:#475569; line-height:1.45;'>"
                + "Register a new driver or select an existing row in the table to edit their name, license, or phone."
                + "</div></html>");
        hint.setFont(VanGoTheme.font(12, Font.PLAIN));
        hint.setAlignmentX(Component.LEFT_ALIGNMENT);

        ClarityButton btnAddDriver = new ClarityButton("+ Add Driver", BRAND_ORANGE, Color.WHITE, BRAND_ORANGE, 13);
        btnAddDriver.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        btnAddDriver.setAlignmentX(Component.LEFT_ALIGNMENT);
        btnAddDriver.addActionListener(e -> showAddOrEditDriverDialog(null));

        ClarityButton btnEditDriver = new ClarityButton("Edit Selected Driver", BRAND_NAVY, Color.WHITE, BRAND_NAVY, 13);
        btnEditDriver.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        btnEditDriver.setAlignmentX(Component.LEFT_ALIGNMENT);
        btnEditDriver.addActionListener(e -> {
            int row = table.getSelectedRow();
            if (row < 0) {
                VanGoModernUI.warn(this, "Select a Driver", "Please select a driver row in the table first to edit their info.");
                return;
            }
            String drvId = (String) modelDrivers.getValueAt(row, 0);
            Driver target = findDriverById(drvId);
            if (target != null) {
                showAddOrEditDriverDialog(target);
            }
        });

        actionCard.add(title);
        actionCard.add(Box.createRigidArea(new Dimension(0, 6)));
        actionCard.add(hint);
        actionCard.add(Box.createRigidArea(new Dimension(0, 20)));
        actionCard.add(btnAddDriver);
        actionCard.add(Box.createRigidArea(new Dimension(0, 10)));
        actionCard.add(btnEditDriver);

        panel.add(scroll, BorderLayout.CENTER);
        panel.add(actionCard, BorderLayout.EAST);
        return panel;
    }

    private void showAddOrEditDriverDialog(Driver existingDriver) {
        boolean isEdit = (existingDriver != null);
        String drvId = isEdit ? existingDriver.getId() : String.format("DRV%02d", drivers.size() + 1);

        JPanel form = new JPanel();
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));

        JLabel lblIdInfo = new JLabel((isEdit ? "Editing Driver ID: " : "Assigned Driver ID: ") + drvId);
        lblIdInfo.setFont(VanGoTheme.font(12, Font.BOLD));
        lblIdInfo.setForeground(BRAND_ORANGE);
        lblIdInfo.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel lblName = new JLabel("Full Name *");
        lblName.setFont(VanGoTheme.font(12, Font.BOLD));
        lblName.setForeground(BRAND_NAVY);
        lblName.setAlignmentX(Component.LEFT_ALIGNMENT);

        JTextField txtName = createClarityTextField();
        txtName.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
        txtName.setAlignmentX(Component.LEFT_ALIGNMENT);
        if (isEdit) {
            txtName.setText(existingDriver.getName());
        }

        JLabel lblLicense = new JLabel("Driver's License Number * (e.g., D05-24-123456)");
        lblLicense.setFont(VanGoTheme.font(12, Font.BOLD));
        lblLicense.setForeground(BRAND_NAVY);
        lblLicense.setAlignmentX(Component.LEFT_ALIGNMENT);

        JTextField txtLicense = createClarityTextField();
        txtLicense.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
        txtLicense.setAlignmentX(Component.LEFT_ALIGNMENT);
        if (isEdit) {
            txtLicense.setText(existingDriver.getLicenseNo());
        }

        JLabel lblPhone = new JLabel("Mobile Contact Number * (e.g., 0917-555-1234)");
        lblPhone.setFont(VanGoTheme.font(12, Font.BOLD));
        lblPhone.setForeground(BRAND_NAVY);
        lblPhone.setAlignmentX(Component.LEFT_ALIGNMENT);

        JTextField txtPhone = createClarityTextField();
        txtPhone.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
        txtPhone.setAlignmentX(Component.LEFT_ALIGNMENT);
        if (isEdit) {
            txtPhone.setText(existingDriver.getPhone());
        }

        form.add(lblIdInfo);
        form.add(Box.createRigidArea(new Dimension(0, 10)));
        form.add(lblName);
        form.add(Box.createRigidArea(new Dimension(0, 4)));
        form.add(txtName);
        form.add(Box.createRigidArea(new Dimension(0, 10)));
        form.add(lblLicense);
        form.add(Box.createRigidArea(new Dimension(0, 4)));
        form.add(txtLicense);
        form.add(Box.createRigidArea(new Dimension(0, 10)));
        form.add(lblPhone);
        form.add(Box.createRigidArea(new Dimension(0, 4)));
        form.add(txtPhone);

        JScrollPane formScroll = wrapFormInScroll(form, 440, 260);

        while (true) {
            boolean saved = VanGoModernUI.promptCustomPanel(
                    this,
                    isEdit ? ("Edit Driver — " + drvId) : "Add New Driver",
                    "DRIVER",
                    formScroll,
                    isEdit ? "Update Driver" : "Save Driver"
            );
            if (!saved) {
                return;
            }

            String fullName = txtName.getText().trim();
            String licenseNo = txtLicense.getText().trim().toUpperCase();
            String phone = txtPhone.getText().trim();

            if (fullName.isEmpty() || licenseNo.isEmpty() || phone.isEmpty()) {
                VanGoModernUI.warn(this, "Required Details Missing", "Please fill in Full Name, License Number, and Mobile Contact Number.");
                continue;
            }

            boolean duplicateLicense = drivers.stream()
                    .anyMatch(d -> d.getLicenseNo().equalsIgnoreCase(licenseNo)
                            && (!isEdit || !d.getId().equals(existingDriver.getId())));
            if (duplicateLicense) {
                VanGoModernUI.warn(this, "Duplicate License", "A driver with license number '" + licenseNo + "' already exists.");
                continue;
            }

            if (isEdit) {
                existingDriver.setName(fullName);
                existingDriver.setLicenseNo(licenseNo);
                existingDriver.setPhone(phone);
            } else {
                Driver newDriver = new Driver(drvId, fullName, licenseNo, phone);
                drivers.add(newDriver);
            }

            refreshAdminTables();
            refreshDriverLoginDropdown();
            renderScheduleCards();
            if (loggedInDriver != null) {
                renderDriverDashboard();
            }

            VanGoModernUI.info(this,
                    isEdit ? "Driver Updated" : "Driver Added",
                    "Driver ID: " + drvId + "\n"
                    + "Full Name: " + fullName + "\n"
                    + "License Number: " + licenseNo + "\n"
                    + "Contact: " + phone);
            return;
        }
    }

    // ==================== DRIVER CONSOLE ====================

    private JPanel buildDriverDashboardView() {
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(BG_CANVAS);
        root.add(createStatusHeader("Driver Console", "Queue Lineup & Trip Status", false, false), BorderLayout.NORTH);

        JPanel content = new JPanel(new BorderLayout(20, 16));
        content.setBorder(new EmptyBorder(20, 30, 16, 30));
        content.setOpaque(false);

        JPanel driverCard = createClarityCard();
        driverCard.setLayout(new BorderLayout(15, 10));

        JPanel infoGroup = new JPanel();
        infoGroup.setLayout(new BoxLayout(infoGroup, BoxLayout.Y_AXIS));
        infoGroup.setOpaque(false);

        lblDriverVanName = new JLabel("Assigned Vehicle: Loading...");
        lblDriverVanName.setFont(VanGoTheme.h2());
        lblDriverVanName.setForeground(BRAND_NAVY);

        lblDriverPlate = new JLabel("Plate Number: - | License: -");
        lblDriverPlate.setFont(VanGoTheme.body());
        lblDriverPlate.setForeground(TEXT_MUTED);

        lblDriverQueueStatus = new JLabel("Queue Status: Not lined up yet");
        lblDriverQueueStatus.setFont(VanGoTheme.font(12, Font.BOLD));
        lblDriverQueueStatus.setForeground(SEMANTIC_GO);

        infoGroup.add(lblDriverVanName);
        infoGroup.add(Box.createRigidArea(new Dimension(0, 4)));
        infoGroup.add(lblDriverPlate);
        infoGroup.add(Box.createRigidArea(new Dimension(0, 6)));
        infoGroup.add(lblDriverQueueStatus);

        JPanel queueActionBar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 8));
        queueActionBar.setOpaque(false);

        JLabel lblDestPick = new JLabel("Destination:");
        lblDestPick.setFont(VanGoTheme.font(13, Font.BOLD));
        lblDestPick.setForeground(BRAND_NAVY);

        List<String> availableDestinations = new ArrayList<>(RouteCorridor.getKnownDestinations());
        cbDriverQueueDest = new JComboBox<>(availableDestinations.toArray(new String[0]));
        VanGoModernUI.styleComboBox(cbDriverQueueDest);
        cbDriverQueueDest.setPreferredSize(new Dimension(210, 40));
        cbDriverQueueDest.addActionListener(e -> refreshDriverRouteQueueTable());

        ClarityButton btnJoinQueue = new ClarityButton("+ Join Route Queue", BRAND_ORANGE, Color.WHITE, BRAND_ORANGE, 13);
        btnJoinQueue.setPreferredSize(new Dimension(190, 40));
        btnJoinQueue.addActionListener(e -> handleDriverJoinQueue());

        queueActionBar.add(lblDestPick);
        queueActionBar.add(cbDriverQueueDest);
        queueActionBar.add(btnJoinQueue);

        driverCard.add(infoGroup, BorderLayout.WEST);
        driverCard.add(queueActionBar, BorderLayout.EAST);

        JPanel splitCenter = new JPanel(new GridLayout(1, 2, 18, 0));
        splitCenter.setOpaque(false);

        driverTripsContainer = new JPanel();
        driverTripsContainer.setLayout(new BoxLayout(driverTripsContainer, BoxLayout.Y_AXIS));
        driverTripsContainer.setOpaque(false);

        JScrollPane scrollTrips = new JScrollPane(driverTripsContainer);
        scrollTrips.setBorder(null);
        scrollTrips.getViewport().setBackground(BG_CANVAS);
        scrollTrips.getVerticalScrollBar().setUnitIncrement(14);

        JPanel routeQueueCard = createClarityCard();
        routeQueueCard.setLayout(new BorderLayout(0, 10));

        lblRouteQueueHeader = new JLabel("Route Queue — Tacloban City");
        lblRouteQueueHeader.setFont(VanGoTheme.h3());
        lblRouteQueueHeader.setForeground(BRAND_NAVY);

        JLabel lblQueueNote = new JLabel("<html><div style='color:#475569; font-size:12px;'>"
                + "Queue #1 boards passengers until full; #2+ board automatically after #1 departs.</div></html>");

        JPanel rqHead = new JPanel();
        rqHead.setLayout(new BoxLayout(rqHead, BoxLayout.Y_AXIS));
        rqHead.setOpaque(false);
        rqHead.add(lblRouteQueueHeader);
        rqHead.add(Box.createRigidArea(new Dimension(0, 4)));
        rqHead.add(lblQueueNote);

        String[] rqCols = {"Queue #", "Queue Date", "Van Model", "Plate No.", "Driver", "Load", "Status"};
        modelDriverRouteQueue = new DefaultTableModel(rqCols, 0) {
            @Override
            public boolean isCellEditable(int r, int c) {
                return false;
            }
        };
        JTable rqTable = createClarityTable(modelDriverRouteQueue);
        JScrollPane rqScroll = VanGoModernUI.wrapTable(rqTable);

        routeQueueCard.add(rqHead, BorderLayout.NORTH);
        routeQueueCard.add(rqScroll, BorderLayout.CENTER);

        splitCenter.add(scrollTrips);
        splitCenter.add(routeQueueCard);

        content.add(driverCard, BorderLayout.NORTH);
        content.add(splitCenter, BorderLayout.CENTER);

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        footer.setOpaque(false);
        ClarityButton btnLogout = new ClarityButton("← Switch Driver / Back", CARD_SURFACE, BRAND_NAVY, BORDER_NEUTRAL, 13);
        btnLogout.setPreferredSize(new Dimension(200, 40));
        btnLogout.addActionListener(e -> {
            renderScheduleCards();
            refreshWelcomeMetrics();
            cardLayout.show(mainContainer, "STAFF_GATEWAY");
        });
        footer.add(btnLogout);

        root.add(content, BorderLayout.CENTER);
        root.add(footer, BorderLayout.SOUTH);

        return root;
    }

    private void refreshDriverRouteQueueTable() {
        if (modelDriverRouteQueue == null || cbDriverQueueDest == null) {
            return;
        }
        String dest = (String) cbDriverQueueDest.getSelectedItem();
        if (dest == null) {
            return;
        }

        if (lblRouteQueueHeader != null) {
            lblRouteQueueHeader.setText("Route Queue — " + dest);
        }

        modelDriverRouteQueue.setRowCount(0);
        List<Van> q = driverQueue.getQueue(dest);
        int pos = 1;
        for (Van v : q) {
            String loadText = "0 / " + v.getCapacity();
            boolean isFull = false;
            for (Schedule s : schedules) {
                if (!s.isDispatched()
                        && s.getDestination().equalsIgnoreCase(dest)
                        && s.getVan().getId().equals(v.getId())) {
                    loadText = s.getBookedCount() + " / " + s.getCapacity();
                    isFull = s.isFull();
                    break;
                }
            }
            String statusText = (pos == 1)
                    ? (isFull ? "FULL · READY" : "#1 BOARDING")
                    : ("STANDBY (#" + pos + ")");

            modelDriverRouteQueue.addRow(new Object[]{
                "#" + pos,
                getQueueDate(dest, v),
                v.getModel(),
                v.getPlateNumber(),
                v.getDriver().getName(),
                loadText,
                statusText
            });
            pos++;
        }

        if (q.isEmpty()) {
            modelDriverRouteQueue.addRow(new Object[]{"-", "-", "No vans queued yet", "-", "-", "-", "OPEN"});
        }
    }

    private void handleDriverJoinQueue() {
        if (loggedInDriver == null) {
            return;
        }
        Van assignedVan = getVanForDriver(loggedInDriver);
        if (assignedVan == null) {
            VanGoModernUI.warn(this, "No Vehicle Assigned", "No van is currently linked to your driver profile. Ask Admin to assign a van in Fleet.");
            return;
        }

        String dest = (String) cbDriverQueueDest.getSelectedItem();
        if (dest == null) {
            return;
        }

        String today = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE);
        driverQueue.enqueueIfAbsent(dest, assignedVan);
        if (!queueDates.containsKey(qKey(dest, assignedVan))) {
            setQueueDate(dest, assignedVan, today);
        }

        int pos = driverQueue.positionOf(dest, assignedVan);
        int totalInQueue = driverQueue.size(dest);

        Schedule existing = null;
        for (Schedule s : schedules) {
            if (!s.isDispatched()
                    && s.getVan().getId().equals(assignedVan.getId())
                    && s.getDestination().equalsIgnoreCase(dest)) {
                existing = s;
                break;
            }
        }

        if (existing == null) {
            String newId = String.format("SCH%03d", schedules.size() + 1);
            double fare = getFareForStop(dest);
            Schedule newTrip = new Schedule(newId, dest, FILL_AND_DEPART_MODE, fare, assignedVan);
            schedules.add(newTrip);

            String boardingNote = (pos == 1)
                    ? "You are #1 in line — your van is now boarding passengers."
                    : "You are #" + pos + " in line — boarding starts automatically once vans ahead depart.";

            VanGoModernUI.info(this,
                    "Added to " + dest + " Queue",
                    "Queue Position: #" + pos + " of " + totalInQueue + "\n"
                    + "Queue Date: " + getQueueDate(dest, assignedVan) + "\n"
                    + "Trip ID: " + newId + "\n\n"
                    + boardingNote);
        } else {
            VanGoModernUI.info(this,
                    "Already in Queue",
                    "You are already lined up on the " + dest + " route.\n"
                    + "Queue Position: #" + pos + " of " + totalInQueue + "\n"
                    + "Trip ID: " + existing.getId());
        }

        refreshAdminTables();
        renderScheduleCards();
        refreshWelcomeMetrics();
        renderDriverDashboard();
    }

    private double estimateFareForDestination(String dest) {
        if (dest == null) {
            return 250.00;
        }
        switch (dest) {
            case "Albuera":
                return 80.00;
            case "Kananga":
                return 70.00;
            case "Merida":
                return 90.00;
            case "Isabel":
                return 120.00;
            case "Palompon":
                return 160.00;
            case "Baybay City":
                return 180.00;
            case "Inopacan":
                return 220.00;
            case "Hindang":
                return 240.00;
            case "Hilongos":
                return 260.00;
            case "Bato":
                return 280.00;
            case "Matalom":
                return 300.00;
            case "Maasin City":
                return 350.00;
            case "Capoocan":
            case "Carigara":
                return 150.00;
            case "Tunga":
            case "Jaro":
            case "Alangalang":
            case "Santa Fe":
                return 200.00;
            case "Palo":
            case "Tanauan":
            case "Tacloban City":
                return 250.00;
            case "Leyte":
            case "Biliran":
            case "Naval":
                return 350.00;
            default:
                return 380.00;
        }
    }

    private Van getVanForDriver(Driver driver) {
        if (driver == null) {
            return null;
        }
        for (Van v : vans) {
            if (v.getDriver() != null && v.getDriver().getId().equals(driver.getId())) {
                return v;
            }
        }
        return null;
    }

    private void renderDriverDashboard() {
        if (loggedInDriver == null) {
            return;
        }
        Van assignedVan = getVanForDriver(loggedInDriver);

        if (assignedVan != null) {
            lblDriverVanName.setText(loggedInDriver.getName() + " — " + assignedVan.getModel());
            lblDriverPlate.setText("Plate: " + assignedVan.getPlateNumber() + "  |  License: " + loggedInDriver.getLicenseNo());

            List<String> activeQueues = new ArrayList<>();
            for (Map.Entry<String, Deque<Van>> entry : driverQueue.getAllQueues().entrySet()) {
                int pos = driverQueue.positionOf(entry.getKey(), assignedVan);
                if (pos > 0) {
                    activeQueues.add(entry.getKey() + " (#" + pos + " of " + entry.getValue().size() + ")");
                }
            }
            if (activeQueues.isEmpty()) {
                lblDriverQueueStatus.setText("Status: Not lined up yet — pick a destination on the right to join");
                lblDriverQueueStatus.setForeground(SEMANTIC_AMBER);
            } else {
                lblDriverQueueStatus.setText("Active Queue: " + String.join("  •  ", activeQueues));
                lblDriverQueueStatus.setForeground(SEMANTIC_GO);
            }
        } else {
            lblDriverVanName.setText(loggedInDriver.getName() + " — No Van Assigned Yet");
            lblDriverPlate.setText("License: " + loggedInDriver.getLicenseNo() + "  |  Contact: " + loggedInDriver.getPhone());
            lblDriverQueueStatus.setText("Status: Ask Admin to assign a vehicle in the Fleet tab");
            lblDriverQueueStatus.setForeground(SEMANTIC_AMBER);
        }

        driverTripsContainer.removeAll();

        int tripCount = 0;
        for (Schedule s : schedules) {
            if (assignedVan != null && s.getVan().getId().equals(assignedVan.getId())) {
                tripCount++;
                int qPos = driverQueue.positionOf(s.getDestination(), assignedVan);
                boolean isLeader = (qPos == 1);
                int booked = s.getBookedCount();
                int cap = s.getCapacity();
                int minEarlySeats = (int) Math.ceil(cap * MIN_EARLY_LOAD_RATIO);

                JPanel card = VanGoModernUI.createRoundedCard(
                        16, 18,
                        CARD_SURFACE,
                        isLeader && !s.isDispatched() ? BRAND_ORANGE : BORDER_NEUTRAL,
                        isLeader && !s.isDispatched() ? 2 : 1
                );
                card.setLayout(new BorderLayout(15, 10));
                card.setAlignmentX(Component.LEFT_ALIGNMENT);

                JPanel topRow = new JPanel(new BorderLayout(0, 8));
                topRow.setOpaque(false);

                String posBadge = (qPos > 0) ? ("  |  Queue #" + qPos) : "";
                String stateBadge = s.isDispatched() ? "  [DISPATCHED]"
                        : (s.isFull() ? "  [FULL · READY]"
                        : (isLeader ? "  [#1 BOARDING]" : "  [STANDBY]"));

                JLabel lblTripId = new JLabel(s.getDestination() + " (" + s.getId() + ")" + posBadge + stateBadge);
                lblTripId.setFont(VanGoTheme.font(14, Font.BOLD));
                lblTripId.setForeground(s.isDispatched() ? TEXT_MUTED : BRAND_NAVY);

                JLabel lblLoadInfo = new JLabel("Date: " + getQueueDate(s.getDestination(), assignedVan)
                        + "  |  Seats Filled: " + booked + " / " + cap + " (Min early depart: " + minEarlySeats + ")");
                lblLoadInfo.setFont(VanGoTheme.font(12, Font.PLAIN));
                lblLoadInfo.setForeground(TEXT_MUTED);

                JPanel routePanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
                routePanel.setOpaque(false);
                JLabel lblRoad = new JLabel("Route:");
                lblRoad.setFont(VanGoTheme.font(12, Font.BOLD));
                lblRoad.setForeground(TEXT_MUTED);

                List<String> routeOptions = RouteCorridor.getRouteOptionsForDriver(s.getDestination());
                JComboBox<String> cbRoads = new JComboBox<>(routeOptions.toArray(new String[0]));
                VanGoModernUI.styleComboBox(cbRoads);
                cbRoads.setSelectedItem(routeOptions.get(0));
                cbRoads.setEnabled(!s.isDispatched());

                JLabel lblSaved = new JLabel("Corridor: " + RouteCorridor.breadcrumb(s.getChosenRoute()));
                lblSaved.setFont(VanGoTheme.font(11, Font.BOLD));
                lblSaved.setForeground(SEMANTIC_GO);

                cbRoads.addActionListener(e -> {
                    String opt = (String) cbRoads.getSelectedItem();
                    List<String> chosen = RouteCorridor.getCanonicalRoute(s.getDestination());
                    if ("Custom".equals(opt)) {
                        List<String> customStops = promptCustomWaypoints(s.getDestination(), s.getChosenRoute());
                        if (customStops != null && customStops.size() >= 2) {
                            chosen = customStops;
                        } else {
                            cbRoads.setSelectedIndex(0);
                            return;
                        }
                    } else if (opt != null && !opt.startsWith("Suggested")) {
                        List<String> alt = RouteCorridor.getAlternativeRoute(s.getDestination(), opt);
                        if (alt != null) {
                            chosen = alt;
                        }
                    }
                    s.setChosenRoute(chosen);
                    lblSaved.setText("Corridor: " + RouteCorridor.breadcrumb(chosen));
                    renderScheduleCards();
                });

                ClarityButton btnViewQueue = new ClarityButton("Queue", BRAND_NAVY, Color.WHITE, BRAND_NAVY, 11);
                btnViewQueue.setPreferredSize(new Dimension(78, 34));
                btnViewQueue.addActionListener(e -> {
                    cbDriverQueueDest.setSelectedItem(s.getDestination());
                    refreshDriverRouteQueueTable();
                });

                ClarityButton btnPreview = new ClarityButton("Map", CARD_SURFACE, BRAND_NAVY, BORDER_NEUTRAL, 11);
                btnPreview.setPreferredSize(new Dimension(64, 34));
                btnPreview.addActionListener(e -> {
                    activeMapDestination = s.getDestination();
                    if (lblBreadcrumb != null) {
                        lblBreadcrumb.setText(RouteCorridor.breadcrumb(s.getChosenRoute()));
                    }
                    regionalMapCanvas.setTargetRoute(s.getDestination(), s.getChosenRoute());
                    openScheduleView();
                });

                ClarityButton btnEarlyDepart = new ClarityButton(
                        s.isDispatched() ? "Dispatched" : (s.getDriverDepartureRequested() ? "Requested" : "Early Depart"),
                        SEMANTIC_AMBER, Color.WHITE, SEMANTIC_AMBER, 11);
                btnEarlyDepart.setPreferredSize(new Dimension(115, 34));
                btnEarlyDepart.setEnabled(!s.isDispatched() && !s.getDriverDepartureRequested() && isLeader);
                btnEarlyDepart.addActionListener(e -> {
                    if (s.getBookedCount() < minEarlySeats) {
                        VanGoModernUI.warn(this,
                                "Minimum Load Not Reached",
                                "Current Load: " + s.getBookedCount() + " / " + cap + " passengers.\n"
                                + "At least " + minEarlySeats + " passengers (70% load) are required before requesting early departure.");
                        return;
                    }
                    s.setDriverDepartureRequested(true);
                    refreshAdminTables();
                    renderDriverDashboard();
                    VanGoModernUI.info(this,
                            "Early Departure Requested",
                            "Request sent to Admin (" + s.getBookedCount() + "/" + cap + " passengers onboard).");
                });

                routePanel.add(lblRoad);
                routePanel.add(cbRoads);
                routePanel.add(btnViewQueue);
                routePanel.add(btnPreview);
                routePanel.add(btnEarlyDepart);

                JPanel headerStack = new JPanel();
                headerStack.setLayout(new BoxLayout(headerStack, BoxLayout.Y_AXIS));
                headerStack.setOpaque(false);
                headerStack.add(lblTripId);
                headerStack.add(Box.createRigidArea(new Dimension(0, 3)));
                headerStack.add(lblLoadInfo);

                topRow.add(headerStack, BorderLayout.NORTH);
                topRow.add(routePanel, BorderLayout.CENTER);

                card.add(topRow, BorderLayout.NORTH);
                card.add(lblSaved, BorderLayout.SOUTH);
                card.setMaximumSize(new Dimension(Integer.MAX_VALUE, card.getPreferredSize().height));

                driverTripsContainer.add(card);
                driverTripsContainer.add(Box.createRigidArea(new Dimension(0, 10)));
            }
        }

        if (tripCount == 0) {
            JPanel emptyCard = createClarityCard();
            emptyCard.setLayout(new BorderLayout());
            JLabel lblEmpty = new JLabel("No active trips yet. Pick a destination at the top right and click '+ Join Route Queue'.");
            lblEmpty.setFont(VanGoTheme.body());
            lblEmpty.setForeground(TEXT_MUTED);
            emptyCard.add(lblEmpty, BorderLayout.CENTER);
            driverTripsContainer.add(emptyCard);
        }

        refreshDriverRouteQueueTable();
        driverTripsContainer.revalidate();
        driverTripsContainer.repaint();
    }

    private List<String> promptCustomWaypoints(String destination, List<String> currentRoute) {
        List<String> canonical = RouteCorridor.getCanonicalRoute(destination);
        if (canonical.size() <= 2) {
            VanGoModernUI.info(this,
                    "Direct Route",
                    "This route is a direct corridor (" + RouteCorridor.breadcrumb(canonical) + ") with no intermediate stops.");
            return canonical;
        }

        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        JLabel intro = new JLabel("Select intermediate stops between Ormoc City and " + destination + ":");
        intro.setFont(VanGoTheme.font(13, Font.PLAIN));
        intro.setForeground(TEXT_MUTED);
        panel.add(intro);
        panel.add(Box.createRigidArea(new Dimension(0, 10)));

        List<JCheckBox> boxes = new ArrayList<>();
        for (int i = 1; i < canonical.size() - 1; i++) {
            String stop = canonical.get(i);
            JCheckBox cb = new JCheckBox(stop, currentRoute.contains(stop));
            cb.setOpaque(false);
            cb.setFont(VanGoTheme.font(13, Font.BOLD));
            cb.setForeground(BRAND_NAVY);
            boxes.add(cb);
            panel.add(cb);
            panel.add(Box.createRigidArea(new Dimension(0, 4)));
        }

        JScrollPane panelScroll = wrapFormInScroll(panel, 440, 260);
        boolean ok = VanGoModernUI.promptCustomPanel(this, "Customize Route Stops", "ROUTE", panelScroll, "Apply Route");
        if (!ok) {
            return null;
        }

        List<String> custom = new ArrayList<>();
        custom.add(canonical.get(0));
        for (JCheckBox cb : boxes) {
            if (cb.isSelected()) {
                custom.add(cb.getText());
            }
        }
        custom.add(canonical.get(canonical.size() - 1));
        return custom;
    }

    private JTable createClarityTable(DefaultTableModel model) {
        JTable table = new JTable(model) {
            @Override
            public boolean isCellEditable(int r, int c) {
                return false;
            }
        };
        VanGoModernUI.styleTable(table);
        return table;
    }

    private Schedule findScheduleById(String id) {
        if (id == null) {
            return null;
        }
        for (Schedule s : schedules) {
            if (s.getId().equalsIgnoreCase(id)) {
                return s;
            }
        }
        return null;
    }

    private void refreshAdminTables() {
        if (modelSchedules != null) {
            modelSchedules.setRowCount(0);
            for (Schedule s : schedules) {
                int qPos = driverQueue.positionOf(s.getDestination(), s.getVan());
                modelSchedules.addRow(new Object[]{
                    s.getId(), s.getDestination(),
                    qPos > 0 ? ("#" + qPos) : "Dispatched",
                    getQueueDate(s.getDestination(), s.getVan()),
                    s.getDepartureTime(), "₱" + String.format("%.2f", getFareForStop(s.getDestination())),
                    s.getVan().getModel() + " [" + s.getVan().getPlateNumber() + "]", s.getVan().getDriver().getName()
                });
            }
        }

        if (modelStopFares != null) {
            modelStopFares.setRowCount(0);
            for (Map.Entry<String, Double> entry : stopFares.entrySet()) {
                modelStopFares.addRow(new Object[]{
                    "Ormoc City",
                    entry.getKey(),
                    "₱" + String.format("%.2f", entry.getValue())
                });
            }
        }

        if (modelVans != null) {
            modelVans.setRowCount(0);
            for (Van v : vans) {
                modelVans.addRow(new Object[]{v.getId(), v.getModel(), v.getPlateNumber(), v.getCapacity(), v.getDriver().getName()});
            }
        }

        if (modelDrivers != null) {
            modelDrivers.setRowCount(0);
            for (Driver d : drivers) {
                modelDrivers.addRow(new Object[]{d.getId(), d.getName(), d.getLicenseNo(), d.getPhone()});
            }
        }

        if (modelQueue != null) {
            modelQueue.setRowCount(0);
            String selectedRouteFilter = (cbAdminQueueRouteFilter != null)
                    ? (String) cbAdminQueueRouteFilter.getSelectedItem()
                    : "All Routes (Masterlist)";

            for (Map.Entry<String, Deque<Van>> entry : driverQueue.getAllQueues().entrySet()) {
                String dest = entry.getKey();
                if (selectedRouteFilter != null
                        && !selectedRouteFilter.startsWith("All Routes")
                        && !selectedRouteFilter.equalsIgnoreCase(dest)) {
                    continue;
                }
                int pos = 1;
                for (Van v : entry.getValue()) {
                    String loadStr = "0 / " + v.getCapacity();
                    boolean isFull = false;
                    for (Schedule s : schedules) {
                        if (!s.isDispatched()
                                && s.getDestination().equals(dest)
                                && s.getVan().getId().equals(v.getId())) {
                            loadStr = s.getBookedCount() + " / " + s.getCapacity();
                            isFull = s.isFull();
                            break;
                        }
                    }
                    String qStatus = (pos == 1)
                            ? (isFull ? "FULL · READY FOR DISPATCH" : "#1 BOARDING NOW")
                            : ("STANDBY (#" + pos + " IN LINE)");
                    modelQueue.addRow(new Object[]{
                        dest,
                        "#" + pos++,
                        getQueueDate(dest, v),
                        v.getModel(),
                        v.getPlateNumber(),
                        v.getDriver().getName(),
                        loadStr,
                        qStatus
                    });
                }
            }
        }

        if (modelDispatch != null) {
            modelDispatch.setRowCount(0);
            for (Schedule s : schedules) {
                if (s.isDispatched()) {
                    continue;
                }
                int qPos = driverQueue.positionOf(s.getDestination(), s.getVan());
                String status;
                if (s.isFull()) {
                    status = "FULL · READY";
                } else if (s.getDriverDepartureRequested()) {
                    status = "AWAITING APPROVAL";
                } else if (qPos > 1) {
                    status = "STANDBY (#" + qPos + ")";
                } else {
                    status = "BOARDING";
                }
                modelDispatch.addRow(new Object[]{
                    s.getId(), s.getDestination(),
                    qPos > 0 ? ("#" + qPos) : "-",
                    getQueueDate(s.getDestination(), s.getVan()),
                    s.getBookedCount() + " / " + s.getCapacity(),
                    s.getVan().getModel() + " (" + s.getVan().getPlateNumber() + ")",
                    s.getVan().getDriver().getName(), status
                });
            }
        }

        if (modelDispatchLog != null) {
            modelDispatchLog.setRowCount(0);
            for (Schedule s : schedules) {
                if (!s.isDispatched()) {
                    continue;
                }
                modelDispatchLog.addRow(new Object[]{
                    s.getId(), s.getDestination(), s.getDepartureTime(),
                    s.getVan().getModel() + " (" + s.getVan().getPlateNumber() + ")",
                    s.getVan().getDriver().getName(),
                    s.getDispatchedAt(),
                    RouteCorridor.breadcrumb(s.getChosenRoute())
                });
            }
        }

        refreshKpiCards();
        refreshWelcomeMetrics();
    }

    // ==================== DOMAIN MODEL CLASSES ====================

    public static class Driver {
        private final String id;
        private String name;
        private String licenseNo;
        private String phone;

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
        private String model;
        private String plateNumber;
        private int capacity;
        private Driver driver;
        private String layoutImagePath;
        private int tripsCompleted;

        public Van(String id, String model, String plateNumber, int capacity, Driver driver, String layoutImagePath) {
            this.id = id;
            this.model = model;
            this.plateNumber = plateNumber;
            this.capacity = capacity;
            this.driver = driver;
            this.layoutImagePath = layoutImagePath;
            this.tripsCompleted = 0;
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
    }

    public static class Schedule {
        public enum DispatchState {
            SCHEDULED, PENDING_APPROVAL, DISPATCHED
        }

        private final String id;
        private final String destination;
        private final String departureTime;
        private double fare;
        private final Van van;
        private final Set<Integer> bookedSeats = new HashSet<>();
        private List<String> chosenRoute;
        private boolean dispatched = false;
        private boolean driverDepartureRequested = false;
        private DispatchState state = DispatchState.SCHEDULED;
        private String rejectionReason = "";
        private String dispatchedAt = "";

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
            return van.getCapacity();
        }

        public int getBookedCount() {
            return bookedSeats.size();
        }

        public boolean isFull() {
            return bookedSeats.size() >= van.getCapacity();
        }

        public boolean isSeatBooked(int seatNum) {
            return bookedSeats.contains(seatNum);
        }

        public void bookSeat(int seatNum) {
            bookedSeats.add(seatNum);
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
        private final String referenceNo;
        private final Schedule schedule;
        private final List<Integer> selectedSeats;
        private final String passengerName;
        private final String passengerContact;
        private final double totalAmount;
        private String status = "UNPAID — COUNTER PAYMENT REQUIRED";

        public Booking(String referenceNo, Schedule schedule, List<Integer> selectedSeats,
                       String passengerName, String passengerContact, double totalAmount) {
            this.referenceNo = referenceNo;
            this.schedule = schedule;
            this.selectedSeats = selectedSeats;
            this.passengerName = passengerName;
            this.passengerContact = passengerContact;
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

        public void enqueueIfAbsent(String destination, Van van) {
            if (destination == null || van == null) {
                return;
            }
            Deque<Van> q = queues.computeIfAbsent(destination, k -> new ArrayDeque<>());
            for (Van existing : q) {
                if (existing.getId().equals(van.getId())) {
                    return;
                }
            }
            q.addLast(van);
        }

        public Van peek(String destination) {
            Deque<Van> q = queues.get(destination);
            return (q == null || q.isEmpty()) ? null : q.peekFirst();
        }

        public Van dequeue(String destination) {
            Deque<Van> q = queues.get(destination);
            return (q == null || q.isEmpty()) ? null : q.pollFirst();
        }

        public void removeVan(String destination, Van van) {
            Deque<Van> q = queues.get(destination);
            if (q == null || van == null) {
                return;
            }
            q.removeIf(v -> v.getId().equals(van.getId()));
        }

        public int positionOf(String destination, Van van) {
            Deque<Van> q = queues.get(destination);
            if (q == null || van == null) {
                return -1;
            }
            int idx = 1;
            for (Van v : q) {
                if (v.getId().equals(van.getId())) {
                    return idx;
                }
                idx++;
            }
            return -1;
        }

        public int size(String destination) {
            Deque<Van> q = queues.get(destination);
            return (q == null) ? 0 : q.size();
        }

        public List<Van> getQueue(String destination) {
            Deque<Van> q = queues.get(destination);
            return (q == null) ? Collections.emptyList() : new ArrayList<>(q);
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
            new VanGoKiosk().setVisible(true);
        });
    }
}