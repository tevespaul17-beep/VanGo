import javafx.application.Platform;
import javafx.concurrent.Worker;
import javafx.embed.swing.JFXPanel;
import javafx.scene.Scene;
import javafx.scene.web.WebEngine;
import javafx.scene.web.WebView;
import netscape.javascript.JSObject;

import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.geom.RoundRectangle2D;
import java.awt.print.Printable;
import java.awt.print.PrinterException;
import java.awt.print.PrinterJob;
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

    public enum PortalMode {
        PASSENGER,
        ADMIN,
        DRIVER
    }

    private static final String ADMIN_PORTAL_PASSWORD = "admin123";
    private static final boolean BYPASS_ADMIN_PASSWORD = true;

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
    private static final int AUTO_SYNC_INTERVAL_MS = 3000;

    private final PortalMode portalMode;
    private PortalMode activeLoginRole = PortalMode.ADMIN;

    private final List<Driver> drivers = new ArrayList<>();
    private final List<Van> vans = new ArrayList<>();
    private final List<Schedule> schedules = new ArrayList<>();
    private Schedule selectedSchedule;
    private String selectedPassengerRoute = "";
    private String selectedPassengerStop = "";
    private double selectedStopFare = 0.0;
    private final List<Integer> currentSelectedSeats = new ArrayList<>();
    private final Map<String, Booking> bookingDatabase = new LinkedHashMap<>();
    private final Map<String, Double> stopFares = new LinkedHashMap<>();

    private final DriverQueue driverQueue = new DriverQueue();
    private final Map<String, String> queueDates = new HashMap<>();

    private CardLayout cardLayout;
    private JPanel mainContainer;
    private javax.swing.Timer autoSyncTimer;

    private JComboBox<String> cbPassengerRouteFilter;
    private JPanel scheduleListSidebar;
    private RegionalMapCanvas regionalMapCanvas;
    private VanBackgroundPanel vanBackgroundCanvas;
    private JLabel lblSelectedSeatsText, lblTotalFareText;
    private ClarityButton btnNextInQueueVan;
    private JLabel lblBreadcrumb;

    private JLabel lblWelcomeActiveRoutes, lblWelcomeBoardingCount, lblWelcomeSeatsOpen;

    private JLabel lblSumRef, lblSumDest, lblSumCorridor, lblSumTime, lblSumVan, lblSumDriver, lblSumSeats, lblSumTotal;

    private DefaultTableModel modelSchedules, modelVans, modelDrivers, modelQueue, modelDispatch, modelDispatchLog, modelStopFares;
    private DefaultTableModel modelCounterBookings;
    private JTable tableCounterBookings;
    private JTextArea txtCounterReceipt;
    private JTextField txtCounterFilter;
    private JComboBox<String> cbAdminQueueRouteFilter;

    private JLabel lblLoginRoleBadge;
    private JLabel lblLoginTitle;
    private JLabel lblLoginSub;
    private JLabel lblLoginDriverLabel;
    private JLabel lblLoginPasswordLabel;
    private JPasswordField txtPortalPassword;
    private ClarityButton btnSignIn;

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

    private String activeMapDestination = "";
    private String selectedWaypoint = "";
    private String generatedReferenceNumber = "";

    public VanGoKiosk() {
        this(PortalMode.PASSENGER);
    }

    public VanGoKiosk(PortalMode initialMode) {
        this.portalMode = (initialMode != null) ? initialMode : PortalMode.PASSENGER;
        syncFromDatabaseQuietly();
        initUI();
        startAutoSyncTimer();
        applyInitialPortalMode(this.portalMode);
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

    private boolean hasOpenModalDialog() {
        for (Window w : Window.getWindows()) {
            if (w instanceof JDialog && w.isShowing() && ((JDialog) w).isModal()) {
                return true;
            }
        }
        return false;
    }

    private void startAutoSyncTimer() {
        autoSyncTimer = new javax.swing.Timer(AUTO_SYNC_INTERVAL_MS, e -> {
            if (!isDisplayable() || !isShowing() || hasOpenModalDialog()) {
                return;
            }
            if (txtPortalPassword != null && txtPortalPassword.isFocusOwner()) {
                return;
            }
            if (txtCounterFilter != null && txtCounterFilter.isFocusOwner()) {
                return;
            }
            syncFromDatabaseQuietly();
            refreshActiveViewData();
        });
        autoSyncTimer.start();
    }

    private void syncFromDatabaseQuietly() {
        if (DatabaseManager.hasExistingData()) {
            DatabaseManager.loadAll(
                    drivers,
                    vans,
                    stopFares,
                    schedules,
                    driverQueue,
                    queueDates,
                    bookingDatabase
            );
            refreshDriverLoginDropdown();
        }
        normalizeScheduleCorridors();
        normalizeBookingStatuses();
    }

    private String normalizeBookingStatusValue(String rawStatus) {
        if (rawStatus == null || rawStatus.isBlank()) {
            return "UNCONFIRMED";
        }
        String upper = rawStatus.trim().toUpperCase(Locale.ROOT);
        if (upper.startsWith("UNCONFIRMED") || upper.startsWith("UNPAID")) {
            return "UNCONFIRMED";
        }
        if (upper.startsWith("CONFIRMED") || upper.startsWith("PAID")) {
            return "CONFIRMED";
        }
        return "UNCONFIRMED";
    }

    private void normalizeBookingStatuses() {
        for (Booking b : bookingDatabase.values()) {
            if (b != null) {
                b.setStatus(normalizeBookingStatusValue(b.getStatus()));
            }
        }
    }

    private void normalizeScheduleCorridors() {
        for (Schedule s : schedules) {
            if (s == null) {
                continue;
            }
            List<String> canonical = RouteCorridor.getCanonicalRoute(s.getDestination());
            if (s.getChosenRoute() == null || s.getChosenRoute().isEmpty()
                    || "Sogod (So. Leyte)".equalsIgnoreCase(s.getDestination())
                    || "Sogod".equalsIgnoreCase(s.getDestination())) {
                s.setChosenRoute(canonical);
            }
        }
    }

    private void refreshActiveViewData() {
        refreshWelcomeMetrics();
        refreshAdminTablesPreservingSelection();
        if (loggedInDriver != null) {
            Driver refreshed = findDriverById(loggedInDriver.getId());
            if (refreshed != null) {
                loggedInDriver = refreshed;
                refreshDriverRouteQueueTable();
            }
        }
    }

    private void applyInitialPortalMode(PortalMode mode) {
        switch (mode) {
            case ADMIN:
                setTitle("VanGO — Staff & Driver Operations Portal");
                syncFromDatabaseQuietly();
                refreshAdminTables();
                cardLayout.show(mainContainer, "PORTAL_LANDING");
                break;
            case DRIVER:
                setTitle("VanGO — Driver Queue & Trip Console");
                syncFromDatabaseQuietly();
                openRoleLogin(PortalMode.DRIVER);
                break;
            case PASSENGER:
            default:
                setTitle("VanGO — Terminal Wayfinding & Dispatch Kiosk");
                refreshWelcomeMetrics();
                cardLayout.show(mainContainer, "WELCOME");
                break;
        }
    }

    private void persistCurrentState() {
        DatabaseManager.saveAll(
                drivers,
                vans,
                stopFares,
                schedules,
                driverQueue,
                queueDates,
                bookingDatabase
        );
    }

    public double getFareForStop(String stopName) {
        if (stopName == null || stopName.trim().isEmpty()) {
            return 0.0;
        }
        String target = stopName.trim();
        String normalizedTarget = target.replace(" (So. Leyte)", "").trim();

        for (Map.Entry<String, Double> entry : stopFares.entrySet()) {
            String key = entry.getKey().trim();
            String normalizedKey = key.replace(" (So. Leyte)", "").trim();
            if (key.equalsIgnoreCase(target) || normalizedKey.equalsIgnoreCase(normalizedTarget)) {
                return entry.getValue() != null ? entry.getValue() : 0.0;
            }
        }
        return 0.0;
    }

    private String qKey(String dest, Van v) {
        String safeDest = (dest != null) ? dest.trim().toUpperCase(Locale.ROOT) : "";
        String safeVanId = (v != null && v.getId() != null) ? v.getId().trim() : "";
        return safeDest + "|" + safeVanId;
    }

    private String getQueueDate(String dest, Van v) {
        String key = qKey(dest, v);
        String existing = queueDates.get(key);
        if (existing != null && !existing.isBlank()) {
            return existing;
        }
        if (dest != null && v != null) {
            for (Map.Entry<String, String> entry : queueDates.entrySet()) {
                if (entry.getKey().equalsIgnoreCase(dest + "|" + v.getId())) {
                    return entry.getValue();
                }
            }
        }
        String today = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE);
        queueDates.put(key, today);
        return today;
    }

    private void setQueueDate(String dest, Van v, String dateStr) {
        if (dest == null || v == null || dateStr == null) {
            return;
        }
        removeQueueDate(dest, v);
        queueDates.put(qKey(dest, v), dateStr.trim());
    }

    private void removeQueueDate(String dest, Van v) {
        if (dest == null || v == null) {
            return;
        }
        String exact = qKey(dest, v);
        queueDates.remove(exact);
        String legacy = dest + "|" + v.getId();
        queueDates.entrySet().removeIf(e -> e.getKey().equalsIgnoreCase(legacy));
    }

    private String nextSequentialId(String prefix, List<String> existingIds) {
        int maxNum = 0;
        for (String id : existingIds) {
            if (id == null) {
                continue;
            }
            String upper = id.trim().toUpperCase(Locale.ROOT);
            if (upper.startsWith(prefix.toUpperCase(Locale.ROOT))) {
                String digits = upper.substring(prefix.length()).replaceAll("\\D+", "");
                if (!digits.isEmpty()) {
                    try {
                        maxNum = Math.max(maxNum, Integer.parseInt(digits));
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
        }
        int width = "SCH".equalsIgnoreCase(prefix) ? 3 : 2;
        return String.format(Locale.ROOT, "%s%0" + width + "d", prefix.toUpperCase(Locale.ROOT), maxNum + 1);
    }

    private String safeVanModel(Van v) {
        return (v != null && v.getModel() != null) ? v.getModel() : "Unknown Van";
    }

    private String safeVanPlate(Van v) {
        return (v != null && v.getPlateNumber() != null) ? v.getPlateNumber() : "N/A";
    }

    private String safeDriverName(Van v) {
        return (v != null && v.getDriver() != null && v.getDriver().getName() != null)
                ? v.getDriver().getName()
                : "Unassigned";
    }

    private boolean containsIgnoreCase(List<String> list, String target) {
        if (list == null || target == null) {
            return false;
        }
        for (String item : list) {
            if (item != null && item.equalsIgnoreCase(target)) {
                return true;
            }
        }
        return false;
    }

    private List<String> getAvailablePassengerRoutes() {
        List<String> routes = new ArrayList<>();
        for (Schedule s : schedules) {
            if (!s.isDispatched() && s.getDestination() != null && !s.getDestination().isBlank()) {
                if (!containsIgnoreCase(routes, s.getDestination().trim())) {
                    routes.add(s.getDestination().trim());
                }
            }
        }
        for (String known : RouteCorridor.getKnownDestinations()) {
            if (known != null && !known.isBlank() && !containsIgnoreCase(routes, known.trim())) {
                routes.add(known.trim());
            }
        }
        return routes;
    }

    private Schedule findNextInQueueSchedule(Schedule current) {
        if (current == null || current.getDestination() == null || current.getVan() == null) {
            return null;
        }
        String dest = current.getDestination().trim();
        List<Van> q = driverQueue.getQueue(dest);
        if (q == null || q.isEmpty()) {
            return null;
        }

        int currentIdx = -1;
        for (int i = 0; i < q.size(); i++) {
            Van v = q.get(i);
            if (v != null && v.getId() != null && v.getId().equalsIgnoreCase(current.getVan().getId())) {
                currentIdx = i;
                break;
            }
        }
        if (currentIdx < 0) {
            return null;
        }

        for (int i = currentIdx + 1; i < q.size(); i++) {
            Van candidateVan = q.get(i);
            if (candidateVan == null || candidateVan.getId() == null) {
                continue;
            }
            for (Schedule s : schedules) {
                if (!s.isDispatched()
                        && s.getDestination() != null
                        && s.getDestination().equalsIgnoreCase(dest)
                        && s.getVan() != null
                        && s.getVan().getId() != null
                        && s.getVan().getId().equalsIgnoreCase(candidateVan.getId())) {
                    return s;
                }
            }
        }
        return null;
    }

    private void updateNextInQueueButtonState() {
        if (btnNextInQueueVan == null) {
            return;
        }
        Schedule nextSch = findNextInQueueSchedule(selectedSchedule);
        if (nextSch != null && nextSch.getVan() != null) {
            int pos = driverQueue.positionOf(nextSch.getDestination(), nextSch.getVan());
            String posLabel = pos > 0 ? ("Queue #" + pos) : "Next Van";
            btnNextInQueueVan.setText("Next in Queue (" + posLabel + ")  →");
            btnNextInQueueVan.setBaseBackground(BRAND_NAVY);
            btnNextInQueueVan.setForeground(Color.WHITE);
            btnNextInQueueVan.setEnabled(true);
        } else {
            btnNextInQueueVan.setText("No Next Van in Queue");
            btnNextInQueueVan.setBaseBackground(TEXT_MUTED);
            btnNextInQueueVan.setForeground(Color.WHITE);
            btnNextInQueueVan.setEnabled(false);
        }
        btnNextInQueueVan.repaint();
    }

    private void initUI() {
        setTitle("VanGO — Terminal Wayfinding & Dispatch Kiosk");
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                if (autoSyncTimer != null) {
                    autoSyncTimer.stop();
                }
            }
        });
        setSize(1280, 920);
        setMinimumSize(new Dimension(1024, 780));
        setLocationRelativeTo(null);
        getContentPane().setBackground(BG_CANVAS);

        cardLayout = new CardLayout();
        mainContainer = new JPanel(cardLayout);
        mainContainer.setBackground(BG_CANVAS);

        mainContainer.add(buildWelcomeView(), "WELCOME");
        mainContainer.add(buildScheduleView(), "SCHEDULE");
        mainContainer.add(buildSeatSelectionView(), "SEATS");
        mainContainer.add(buildSummaryView(), "SUMMARY");
        mainContainer.add(buildPortalLandingView(), "PORTAL_LANDING");
        mainContainer.add(buildPortalLoginView(), "PORTAL_LOGIN");
        mainContainer.add(buildAdminDashboardView(), "ADMIN_DASHBOARD");
        mainContainer.add(buildDriverDashboardView(), "DRIVER_DASHBOARD");

        add(mainContainer);
        refreshWelcomeMetrics();
        cardLayout.show(mainContainer, "WELCOME");
    }

    private void openScheduleView() {
        openScheduleView(false);
    }

    private void openScheduleView(boolean resetToAll) {
        syncFromDatabaseQuietly();
        refreshPassengerRouteDropdown(resetToAll);
        renderScheduleCards();
        cardLayout.show(mainContainer, "SCHEDULE");

        if (regionalMapCanvas != null) {
            SwingUtilities.invokeLater(() -> {
                updateMapForCorridorAndWaypoint(selectedPassengerRoute, selectedWaypoint);
                regionalMapCanvas.refreshMapLayout();
            });
        }
    }

    private void refreshPassengerRouteDropdown(boolean resetToAll) {
        if (cbPassengerRouteFilter == null) {
            return;
        }
        List<String> routes = getAvailablePassengerRoutes();
        DefaultComboBoxModel<String> model = new DefaultComboBoxModel<>();
        model.addElement("All Routes");
        for (String r : routes) {
            model.addElement(r);
        }
        cbPassengerRouteFilter.setModel(model);

        if (resetToAll || selectedPassengerRoute == null || selectedPassengerRoute.isBlank()
                || !containsIgnoreCase(routes, selectedPassengerRoute)) {
            selectedPassengerRoute = "";
            cbPassengerRouteFilter.setSelectedIndex(0);
        } else {
            for (int i = 1; i < model.getSize(); i++) {
                if (model.getElementAt(i).equalsIgnoreCase(selectedPassengerRoute)) {
                    cbPassengerRouteFilter.setSelectedIndex(i);
                    break;
                }
            }
        }
    }

    // ==================== DIALOG & RECEIPT ENGINE ====================

    private JDialog createAutoDialog(String title, String badgeText, JComponent bodyComponent,
                                     List<JButton> buttons, int minWidth, int maxWidth) {
        JDialog dialog = new JDialog(this, title, true);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);

        JPanel root = new JPanel(new BorderLayout(0, 14));
        root.setBackground(CARD_SURFACE);
        root.setBorder(new EmptyBorder(22, 24, 20, 24));

        JPanel header = new JPanel();
        header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
        header.setOpaque(false);

        if (badgeText != null && !badgeText.trim().isEmpty()) {
            JLabel badge = new JLabel(badgeText.toUpperCase());
            badge.setFont(VanGoTheme.font(11, Font.BOLD));
            badge.setForeground(BRAND_ORANGE);
            badge.setAlignmentX(Component.LEFT_ALIGNMENT);
            header.add(badge);
            header.add(Box.createRigidArea(new Dimension(0, 4)));
        }

        JLabel heading = new JLabel(title);
        heading.setFont(VanGoTheme.font(22, Font.BOLD));
        heading.setForeground(BRAND_NAVY);
        heading.setAlignmentX(Component.LEFT_ALIGNMENT);
        header.add(heading);

        bodyComponent.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        footer.setOpaque(false);
        for (JButton btn : buttons) {
            footer.add(btn);
        }

        root.add(header, BorderLayout.NORTH);
        root.add(bodyComponent, BorderLayout.CENTER);
        root.add(footer, BorderLayout.SOUTH);

        dialog.setContentPane(root);

        Dimension screen = Toolkit.getDefaultToolkit().getScreenSize();
        int allowedMaxW = Math.min(maxWidth, Math.max(400, (int) (screen.width * 0.85)));
        int allowedMaxH = Math.max(300, (int) (screen.height * 0.85));

        dialog.pack();
        int naturalW = dialog.getPreferredSize().width;
        int targetW = Math.max(minWidth, Math.min(naturalW, allowedMaxW));

        root.setPreferredSize(null);
        root.setSize(new Dimension(targetW, 10000));
        dialog.pack();

        int finalW = Math.max(minWidth, Math.min(dialog.getPreferredSize().width, allowedMaxW));
        int finalH = Math.min(dialog.getPreferredSize().height, allowedMaxH);

        root.setPreferredSize(new Dimension(finalW, finalH));
        dialog.setSize(finalW, finalH);
        dialog.setLocationRelativeTo(this);
        return dialog;
    }

    private JComponent createWrappingMessageBox(String message, int innerWidth) {
        JTextArea textArea = new JTextArea(message);
        textArea.setEditable(false);
        textArea.setFocusable(false);
        textArea.setLineWrap(true);
        textArea.setWrapStyleWord(true);
        textArea.setOpaque(false);
        textArea.setForeground(TEXT_PRIMARY);
        textArea.setFont(VanGoTheme.font(13, Font.PLAIN));
        textArea.setBorder(new EmptyBorder(4, 2, 4, 2));
        textArea.setSize(new Dimension(innerWidth, Short.MAX_VALUE));

        int linesHeight = textArea.getPreferredSize().height;
        textArea.setPreferredSize(new Dimension(innerWidth, Math.max(36, linesHeight)));

        JPanel box = VanGoModernUI.createRoundedCard(14, 14, VanGoModernUI.SURFACE_ALT, BORDER_NEUTRAL, 1);
        box.setLayout(new BorderLayout());
        box.add(textArea, BorderLayout.CENTER);
        return box;
    }

    private boolean showAutoConfirm(String title, String message, String confirmText, String cancelText) {
        final boolean[] confirmed = {false};
        JComponent msgBox = createWrappingMessageBox(message, 460);

        ClarityButton btnCancel = new ClarityButton(cancelText, CARD_SURFACE, BRAND_NAVY, BORDER_NEUTRAL, 13);
        btnCancel.setPreferredSize(new Dimension(130, 42));

        ClarityButton btnConfirm = new ClarityButton(confirmText, BRAND_ORANGE, Color.WHITE, BRAND_ORANGE, 13);
        btnConfirm.setPreferredSize(new Dimension(175, 42));

        JDialog dialog = createAutoDialog(title, "CONFIRM", msgBox, Arrays.asList(btnCancel, btnConfirm), 430, 580);
        btnCancel.addActionListener(e -> {
            confirmed[0] = false;
            dialog.dispose();
        });
        btnConfirm.addActionListener(e -> {
            confirmed[0] = true;
            dialog.dispose();
        });
        dialog.setVisible(true);
        return confirmed[0];
    }

    private void showAutoInfo(String title, String message) {
        showAutoMessage(title, "INFO", message, BRAND_NAVY);
    }

    private void showAutoWarn(String title, String message) {
        showAutoMessage(title, "NOTICE", message, SEMANTIC_AMBER);
    }

    private void showAutoError(String title, String message) {
        showAutoMessage(title, "ALERT", message, SEMANTIC_RED);
    }

    private void showAutoMessage(String title, String badge, String message, Color accentColor) {
        JComponent msgBox = createWrappingMessageBox(message, 460);
        ClarityButton btnOk = new ClarityButton("OK", accentColor, Color.WHITE, accentColor, 13);
        btnOk.setPreferredSize(new Dimension(130, 42));

        JDialog dialog = createAutoDialog(title, badge, msgBox, Collections.singletonList(btnOk), 410, 580);
        btnOk.addActionListener(e -> dialog.dispose());
        dialog.setVisible(true);
    }

    private void showReceiptAndAutoPrint(Booking booking, String stopName, double unitFare, String fullNotice) {
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        int seatCount = booking.getSelectedSeats().size();
        String effectiveStop = (stopName != null && !stopName.isBlank()) ? stopName : booking.getDropOffStop();
        String receiptText =
                "============================================\n"
                + "           VANGO EXPRESS TERMINAL\n"
                + "            BOARDING PASS RECEIPT\n"
                + "============================================\n"
                + "Ref No       : " + booking.getReferenceNo() + "\n"
                + "Issued At    : " + timestamp + "\n"
                + "Origin       : Ormoc City Terminal\n"
                + "Route Van    : Ormoc City -> " + booking.getSchedule().getDestination() + "\n"
                + "Drop-Off     : " + effectiveStop + "\n"
                + "Corridor     : " + RouteCorridor.breadcrumb(booking.getSchedule().getChosenRoute()) + "\n"
                + "Vehicle      : " + safeVanModel(booking.getSchedule().getVan())
                + " (" + safeVanPlate(booking.getSchedule().getVan()) + ")\n"
                + "Driver       : " + safeDriverName(booking.getSchedule().getVan()) + "\n"
                + "Seats (" + seatCount + ")    : " + booking.getSelectedSeats() + "\n"
                + "Fare / Seat  : P" + String.format("%.2f", unitFare) + "\n"
                + "--------------------------------------------\n"
                + "TOTAL FARE   : P" + String.format("%.2f", booking.getTotalAmount()) + "\n"
                + "STATUS       : " + booking.getStatus() + "\n"
                + "============================================\n"
                + "Present this boarding pass at the counter."
                + fullNotice;

        JTextArea receiptArea = new JTextArea(receiptText);
        receiptArea.setEditable(false);
        receiptArea.setFocusable(false);
        receiptArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        receiptArea.setForeground(TEXT_PRIMARY);
        receiptArea.setBackground(VanGoModernUI.SURFACE_ALT);
        receiptArea.setBorder(new EmptyBorder(14, 16, 14, 16));

        JPanel receiptCard = VanGoModernUI.createRoundedCard(14, 12, VanGoModernUI.SURFACE_ALT, BORDER_NEUTRAL, 1);
        receiptCard.setLayout(new BorderLayout());
        receiptCard.add(receiptArea, BorderLayout.CENTER);

        ClarityButton btnReprint = new ClarityButton("Print Again", CARD_SURFACE, BRAND_NAVY, BORDER_NEUTRAL, 13);
        btnReprint.setPreferredSize(new Dimension(130, 42));
        btnReprint.addActionListener(e -> triggerAutomaticReceiptPrint(receiptArea));

        ClarityButton btnDone = new ClarityButton("Done", BRAND_ORANGE, Color.WHITE, BRAND_ORANGE, 13);
        btnDone.setPreferredSize(new Dimension(140, 42));

        JDialog dialog = createAutoDialog(
                "Boarding Pass Receipt",
                "AUTO-PRINTING RECEIPT",
                receiptCard,
                Arrays.asList(btnReprint, btnDone),
                480,
                600
        );
        btnDone.addActionListener(e -> dialog.dispose());

        SwingUtilities.invokeLater(() -> triggerAutomaticReceiptPrint(receiptArea));
        dialog.setVisible(true);
    }

    private void triggerAutomaticReceiptPrint(JComponent printableComp) {
        try {
            PrinterJob job = PrinterJob.getPrinterJob();
            job.setJobName("VanGO Boarding Receipt");
            job.setPrintable((graphics, pageFormat, pageIndex) -> {
                if (pageIndex > 0) {
                    return Printable.NO_SUCH_PAGE;
                }
                Graphics2D g2 = (Graphics2D) graphics;
                g2.translate(pageFormat.getImageableX(), pageFormat.getImageableY());

                double compW = Math.max(1, printableComp.getWidth());
                double compH = Math.max(1, printableComp.getHeight());
                double scaleX = pageFormat.getImageableWidth() / compW;
                double scaleY = pageFormat.getImageableHeight() / compH;
                double scale = Math.min(1.0, Math.min(scaleX, scaleY));
                g2.scale(scale, scale);

                printableComp.printAll(g2);
                return Printable.PAGE_EXISTS;
            });

            if (job.getPrintService() != null) {
                job.print();
            }
        } catch (PrinterException | HeadlessException ex) {
            System.err.println("Auto-print skipped or unavailable: " + ex.getMessage());
        }
    }

    private String showAutoInput(String title, String prompt, String defaultValue) {
        final String[] inputValue = {null};
        JPanel wrapper = new JPanel();
        wrapper.setLayout(new BoxLayout(wrapper, BoxLayout.Y_AXIS));
        wrapper.setOpaque(false);

        JTextArea lblPrompt = new JTextArea(prompt);
        lblPrompt.setEditable(false);
        lblPrompt.setFocusable(false);
        lblPrompt.setLineWrap(true);
        lblPrompt.setWrapStyleWord(true);
        lblPrompt.setOpaque(false);
        lblPrompt.setFont(VanGoTheme.font(13, Font.BOLD));
        lblPrompt.setForeground(BRAND_NAVY);
        lblPrompt.setSize(new Dimension(440, Short.MAX_VALUE));
        lblPrompt.setPreferredSize(new Dimension(440, Math.max(24, lblPrompt.getPreferredSize().height)));
        lblPrompt.setAlignmentX(Component.LEFT_ALIGNMENT);

        JTextField field = createClarityTextField();
        field.setText(defaultValue != null ? defaultValue : "");
        field.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        field.setPreferredSize(new Dimension(440, 42));
        field.setAlignmentX(Component.LEFT_ALIGNMENT);

        wrapper.add(lblPrompt);
        wrapper.add(Box.createRigidArea(new Dimension(0, 10)));
        wrapper.add(field);

        JPanel card = VanGoModernUI.createRoundedCard(14, 14, VanGoModernUI.SURFACE_ALT, BORDER_NEUTRAL, 1);
        card.setLayout(new BorderLayout());
        card.add(wrapper, BorderLayout.CENTER);

        ClarityButton btnCancel = new ClarityButton("Cancel", CARD_SURFACE, BRAND_NAVY, BORDER_NEUTRAL, 13);
        btnCancel.setPreferredSize(new Dimension(120, 42));

        ClarityButton btnSave = new ClarityButton("Save", BRAND_ORANGE, Color.WHITE, BRAND_ORANGE, 13);
        btnSave.setPreferredSize(new Dimension(140, 42));

        JDialog dialog = createAutoDialog(title, "INPUT", card, Arrays.asList(btnCancel, btnSave), 430, 560);
        btnCancel.addActionListener(e -> {
            inputValue[0] = null;
            dialog.dispose();
        });
        btnSave.addActionListener(e -> {
            inputValue[0] = field.getText();
            dialog.dispose();
        });
        field.addActionListener(e -> btnSave.doClick());
        dialog.setVisible(true);
        return inputValue[0];
    }

    private boolean showAutoPanelDialog(String title, String badge, JComponent contentComp, String confirmText) {
        final boolean[] accepted = {false};

        JScrollPane scroll = new JScrollPane(contentComp);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(16);

        Dimension contentPref = contentComp.getPreferredSize();
        int viewW = Math.max(400, Math.min(contentPref.width + 24, 540));
        int viewH = Math.max(120, Math.min(contentPref.height + 16, 420));
        scroll.setPreferredSize(new Dimension(viewW, viewH));

        ClarityButton btnCancel = new ClarityButton("Cancel", CARD_SURFACE, BRAND_NAVY, BORDER_NEUTRAL, 13);
        btnCancel.setPreferredSize(new Dimension(120, 42));

        ClarityButton btnConfirm = new ClarityButton(confirmText, BRAND_ORANGE, Color.WHITE, BRAND_ORANGE, 13);
        btnConfirm.setPreferredSize(new Dimension(150, 42));

        JDialog dialog = createAutoDialog(title, badge, scroll, Arrays.asList(btnCancel, btnConfirm), viewW + 64, 640);
        btnCancel.addActionListener(e -> {
            accepted[0] = false;
            dialog.dispose();
        });
        btnConfirm.addActionListener(e -> {
            accepted[0] = true;
            dialog.dispose();
        });
        dialog.setVisible(true);
        return accepted[0];
    }

    // ==================== HEADER & SHARED UI ====================

    private JPanel createStatusHeader(String stepText, String titleText, boolean showHomeButton) {
        JPanel header = new JPanel(new BorderLayout(14, 0));
        header.setBackground(CARD_SURFACE);
        header.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER_NEUTRAL),
                new EmptyBorder(12, 22, 12, 22)
        ));

        VanGoLogoPanel headerLogo = new VanGoLogoPanel(true) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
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
        headerLogo.setOpaque(false);
        headerLogo.setPreferredSize(new Dimension(190, 50));

        JPanel textGroup = new JPanel();
        textGroup.setLayout(new BoxLayout(textGroup, BoxLayout.Y_AXIS));
        textGroup.setOpaque(false);

        JLabel lblStep = new JLabel(stepText.toUpperCase());
        lblStep.setFont(VanGoTheme.font(11, Font.BOLD));
        lblStep.setForeground(BRAND_ORANGE);

        JLabel lblTitle = new JLabel(titleText);
        lblTitle.setFont(VanGoTheme.font(20, Font.BOLD));
        lblTitle.setForeground(BRAND_NAVY);

        textGroup.add(lblStep);
        textGroup.add(Box.createRigidArea(new Dimension(0, 2)));
        textGroup.add(lblTitle);

        JPanel leftGroup = new JPanel(new FlowLayout(FlowLayout.LEFT, 14, 0));
        leftGroup.setOpaque(false);
        leftGroup.add(headerLogo);

        JPanel divider = new JPanel();
        divider.setBackground(BORDER_NEUTRAL);
        divider.setPreferredSize(new Dimension(1, 40));
        leftGroup.add(divider);
        leftGroup.add(textGroup);

        header.add(leftGroup, BorderLayout.CENTER);

        if (showHomeButton) {
            JPanel navBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
            navBtns.setOpaque(false);
            ClarityButton btnHome = new ClarityButton("← Start Over", CARD_SURFACE, BRAND_NAVY, BORDER_NEUTRAL, 13);
            btnHome.setPreferredSize(new Dimension(136, 40));
            btnHome.addActionListener(e -> {
                selectedSchedule = null;
                selectedPassengerRoute = "";
                selectedPassengerStop = "";
                selectedStopFare = 0.0;
                currentSelectedSeats.clear();
                syncFromDatabaseQuietly();
                refreshWelcomeMetrics();
                cardLayout.show(mainContainer, "WELCOME");
            });
            navBtns.add(btnHome);
            header.add(navBtns, BorderLayout.EAST);
        }
        return header;
    }

    private JPanel createClarityCard() {
        return VanGoModernUI.createRoundedCard(20, 22);
    }

    private JTextField createClarityTextField() {
        return VanGoModernUI.createStyledTextField("");
    }

    // ==================== WELCOME VIEW ====================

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

        JLabel brand = new JLabel("VANGO EXPRESS TERMINAL");
        brand.setFont(VanGoTheme.font(12, Font.BOLD));
        brand.setForeground(BRAND_NAVY);

        leftBrand.add(liveDot);
        leftBrand.add(brand);

        JPanel rightActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 14, 0));
        rightActions.setOpaque(false);

        String todayLabel = LocalDate.now().format(DateTimeFormatter.ofPattern("EEE, MMM dd, yyyy"));
        JLabel dateBadge = createPillBadge(todayLabel.toUpperCase(), VanGoModernUI.SLATE_100, TEXT_MUTED);
        rightActions.add(dateBadge);

        topBar.add(leftBrand, BorderLayout.WEST);
        topBar.add(rightActions, BorderLayout.EAST);

        JPanel centerWrapper = new JPanel(new GridBagLayout());
        centerWrapper.setOpaque(false);
        centerWrapper.setBorder(new EmptyBorder(14, 32, 14, 32));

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
        heroCard.setBorder(new EmptyBorder(26, 52, 28, 52));
        heroCard.setMaximumSize(new Dimension(840, 560));
        heroCard.setAlignmentX(Component.CENTER_ALIGNMENT);

        JPanel logoFrame = VanGoModernUI.createRoundedCard(18, 12, CARD_SURFACE, BORDER_NEUTRAL, 1);
        logoFrame.setLayout(new GridBagLayout());
        logoFrame.setMaximumSize(new Dimension(460, 176));
        logoFrame.setPreferredSize(new Dimension(460, 176));
        logoFrame.setAlignmentX(Component.CENTER_ALIGNMENT);

        VanGoLogoPanel heroLogo = new VanGoLogoPanel(false) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
                double zoom = 2.25;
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
        heroLogo.setPreferredSize(new Dimension(410, 148));
        logoFrame.add(heroLogo);

        JLabel eyebrow = createPillBadge("FILL-AND-DEPART EXPRESS BOARDING", VanGoModernUI.ORANGE_SOFT, BRAND_ORANGE);
        eyebrow.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel lblTitle = new JLabel("Self-Service Ticket Kiosk");
        lblTitle.setFont(VanGoTheme.font(38, Font.BOLD));
        lblTitle.setForeground(BRAND_NAVY);
        lblTitle.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel lblSubtitle = new JLabel(
                "<html><div style='text-align:center; width:560px; line-height:1.5;'>"
                + "Browse queued vans with live route map previews and select your destination route on the next page. "
                + "No fixed waiting clock — vans depart when seats are filled."
                + "</div></html>");
        lblSubtitle.setFont(VanGoTheme.font(15, Font.PLAIN));
        lblSubtitle.setForeground(TEXT_MUTED);
        lblSubtitle.setAlignmentX(Component.CENTER_ALIGNMENT);

        JPanel stepsStrip = new JPanel(new FlowLayout(FlowLayout.CENTER, 12, 0));
        stepsStrip.setOpaque(false);
        stepsStrip.setAlignmentX(Component.CENTER_ALIGNMENT);
        stepsStrip.setMaximumSize(new Dimension(660, 40));

        stepsStrip.add(createStepChip("1", "Pick Route & Stop"));
        stepsStrip.add(createArrowLabel());
        stepsStrip.add(createStepChip("2", "Pick Van Seat"));
        stepsStrip.add(createArrowLabel());
        stepsStrip.add(createStepChip("3", "Print Boarding Pass"));

        ClarityButton btnStart = new ClarityButton("START BOOKING  →", BRAND_ORANGE, Color.WHITE, BRAND_ORANGE, 18);
        btnStart.setPreferredSize(new Dimension(380, 60));
        btnStart.setMaximumSize(new Dimension(380, 60));
        btnStart.setAlignmentX(Component.CENTER_ALIGNMENT);
        btnStart.addActionListener(e -> openScheduleView(true));

        heroCard.add(logoFrame);
        heroCard.add(Box.createRigidArea(new Dimension(0, 14)));
        heroCard.add(eyebrow);
        heroCard.add(Box.createRigidArea(new Dimension(0, 8)));
        heroCard.add(lblTitle);
        heroCard.add(Box.createRigidArea(new Dimension(0, 8)));
        heroCard.add(lblSubtitle);
        heroCard.add(Box.createRigidArea(new Dimension(0, 18)));
        heroCard.add(stepsStrip);
        heroCard.add(Box.createRigidArea(new Dimension(0, 20)));
        heroCard.add(btnStart);

        JPanel liveStrip = new JPanel(new GridLayout(1, 3, 18, 0));
        liveStrip.setOpaque(false);
        liveStrip.setMaximumSize(new Dimension(840, 106));
        liveStrip.setPreferredSize(new Dimension(840, 106));
        liveStrip.setAlignmentX(Component.CENTER_ALIGNMENT);

        lblWelcomeActiveRoutes = new JLabel("0 Routes");
        lblWelcomeBoardingCount = new JLabel("0 Vans");
        lblWelcomeSeatsOpen = new JLabel("0 Seats");

        liveStrip.add(createWelcomeMetricCard("ACTIVE CORRIDORS", lblWelcomeActiveRoutes, "Live database routes", BRAND_NAVY));
        liveStrip.add(createWelcomeMetricCard("BOARDING NOW (#1)", lblWelcomeBoardingCount, "Immediate queue loading", SEMANTIC_GO));
        liveStrip.add(createWelcomeMetricCard("AVAILABLE SEATS", lblWelcomeSeatsOpen, "Real-time seat inventory", BRAND_ORANGE));

        heroColumn.add(heroCard);
        heroColumn.add(Box.createRigidArea(new Dimension(0, 16)));
        heroColumn.add(liveStrip);

        centerWrapper.add(heroColumn);

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.CENTER, 16, 0));
        footer.setOpaque(false);
        footer.setBorder(new EmptyBorder(0, 0, 18, 0));

        JLabel lblStatus = new JLabel("● KIOSK ONLINE   •   AUTO-SYNC ACTIVE   •   AUTO-PRINT RECEIPT ENABLED");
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
                if (s.getDestination() != null) {
                    activeDests.add(s.getDestination().trim().toUpperCase(Locale.ROOT));
                }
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

        root.add(createStatusHeader("Step 1 of 3", "Queued Vans & Live Route Map", true), BorderLayout.NORTH);

        JPanel mainContent = new JPanel(new BorderLayout());
        mainContent.setBorder(new EmptyBorder(16, 20, 16, 20));
        mainContent.setOpaque(false);

        JPanel sidebarColumn = new JPanel(new BorderLayout(0, 10));
        sidebarColumn.setOpaque(false);
        sidebarColumn.setMinimumSize(new Dimension(380, 0));
        sidebarColumn.setPreferredSize(new Dimension(490, 0));

        JPanel routeToolbar = VanGoModernUI.createRoundedCard(14, 12);
        routeToolbar.setLayout(new BorderLayout(10, 0));

        JLabel lblRouteFilter = new JLabel("Destination Route:");
        lblRouteFilter.setFont(VanGoTheme.font(13, Font.BOLD));
        lblRouteFilter.setForeground(BRAND_NAVY);

        cbPassengerRouteFilter = new JComboBox<>(new String[]{"All Routes"});
        VanGoModernUI.styleComboBox(cbPassengerRouteFilter);
        cbPassengerRouteFilter.setPreferredSize(new Dimension(240, 38));
        cbPassengerRouteFilter.addActionListener(e -> {
            String picked = (String) cbPassengerRouteFilter.getSelectedItem();
            if (picked == null || "All Routes".equalsIgnoreCase(picked)) {
                selectedPassengerRoute = "";
            } else {
                selectedPassengerRoute = picked;
                selectedWaypoint = picked;
                activeMapDestination = picked;
                updateMapForCorridorAndWaypoint(picked, picked);
            }
            renderScheduleCards();
        });

        routeToolbar.add(lblRouteFilter, BorderLayout.WEST);
        routeToolbar.add(cbPassengerRouteFilter, BorderLayout.CENTER);

        scheduleListSidebar = new JPanel();
        scheduleListSidebar.setLayout(new BoxLayout(scheduleListSidebar, BoxLayout.Y_AXIS));
        scheduleListSidebar.setOpaque(false);
        scheduleListSidebar.setBorder(new EmptyBorder(0, 0, 0, 6));

        JScrollPane sidebarScroll = new JScrollPane(scheduleListSidebar);
        sidebarScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        sidebarScroll.setBorder(null);
        sidebarScroll.getViewport().setBackground(BG_CANVAS);
        sidebarScroll.getVerticalScrollBar().setUnitIncrement(14);
        sidebarScroll.getViewport().addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                if (scheduleListSidebar != null && scheduleListSidebar.getComponentCount() > 0) {
                    renderScheduleCards();
                }
            }
        });

        sidebarColumn.add(routeToolbar, BorderLayout.NORTH);
        sidebarColumn.add(sidebarScroll, BorderLayout.CENTER);

        JPanel mapWrapper = createClarityCard();
        mapWrapper.setLayout(new BorderLayout(0, 8));
        mapWrapper.setMinimumSize(new Dimension(360, 0));

        JPanel mapHeader = new JPanel();
        mapHeader.setLayout(new BoxLayout(mapHeader, BoxLayout.Y_AXIS));
        mapHeader.setOpaque(false);

        JLabel lblMapTitle = new JLabel("Live Route Map");
        lblMapTitle.setFont(VanGoTheme.h3());
        lblMapTitle.setForeground(BRAND_NAVY);
        lblMapTitle.setAlignmentX(Component.LEFT_ALIGNMENT);

        lblBreadcrumb = new JLabel(" ");
        lblBreadcrumb.setFont(VanGoTheme.font(12, Font.BOLD));
        lblBreadcrumb.setForeground(BRAND_ORANGE);
        lblBreadcrumb.setAlignmentX(Component.LEFT_ALIGNMENT);

        mapHeader.add(lblMapTitle);
        mapHeader.add(Box.createRigidArea(new Dimension(0, 3)));
        mapHeader.add(lblBreadcrumb);

        regionalMapCanvas = new RegionalMapCanvas();

        mapWrapper.add(mapHeader, BorderLayout.NORTH);
        mapWrapper.add(regionalMapCanvas, BorderLayout.CENTER);

        JSplitPane splitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, sidebarColumn, mapWrapper);
        splitPane.setResizeWeight(0.45);
        splitPane.setDividerSize(12);
        splitPane.setBorder(null);
        splitPane.setOpaque(false);

        mainContent.add(splitPane, BorderLayout.CENTER);
        root.add(mainContent, BorderLayout.CENTER);

        SwingUtilities.invokeLater(() -> {
            splitPane.setDividerLocation(0.45);
            if (!activeMapDestination.isEmpty() && regionalMapCanvas != null) {
                regionalMapCanvas.setCorridorAndWaypoint(activeMapDestination, selectedWaypoint);
            }
        });
        return root;
    }

    private void renderScheduleCards() {
        scheduleListSidebar.removeAll();

        List<Schedule> visible = new ArrayList<>();
        for (Schedule s : schedules) {
            if (s.isDispatched()) {
                continue;
            }
            if (selectedPassengerRoute != null && !selectedPassengerRoute.isBlank()) {
                boolean matchesDest = s.getDestination() != null
                        && s.getDestination().equalsIgnoreCase(selectedPassengerRoute.trim());
                if (!matchesDest) {
                    continue;
                }
            }
            visible.add(s);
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
            String routeLabel = (selectedPassengerRoute != null && !selectedPassengerRoute.isBlank())
                    ? selectedPassengerRoute
                    : "this route";
            JLabel empty = new JLabel("No vans currently queued for " + routeLabel + ".");
            empty.setFont(VanGoTheme.body());
            empty.setForeground(TEXT_MUTED);
            empty.setAlignmentX(Component.LEFT_ALIGNMENT);

            ClarityButton btnPickOther = new ClarityButton("Show All Routes", BRAND_ORANGE, Color.WHITE, BRAND_ORANGE, 13);
            btnPickOther.setMaximumSize(new Dimension(220, 40));
            btnPickOther.setAlignmentX(Component.LEFT_ALIGNMENT);
            btnPickOther.addActionListener(e -> openScheduleView(true));

            scheduleListSidebar.add(Box.createRigidArea(new Dimension(0, 20)));
            scheduleListSidebar.add(empty);
            scheduleListSidebar.add(Box.createRigidArea(new Dimension(0, 12)));
            scheduleListSidebar.add(btnPickOther);
            scheduleListSidebar.revalidate();
            scheduleListSidebar.repaint();
            return;
        }

        int viewportW = 0;
        if (scheduleListSidebar.getParent() instanceof JViewport) {
            viewportW = scheduleListSidebar.getParent().getWidth();
        }
        int baseW = viewportW > 100
                ? viewportW - 14
                : (scheduleListSidebar.getWidth() > 80 ? scheduleListSidebar.getWidth() - 14 : 460);
        int innerW = Math.max(240, baseW - 44);

        for (Schedule s : visible) {
            List<String> corridorStops = RouteCorridor.getCanonicalRoute(s.getDestination());
            s.setChosenRoute(corridorStops);

            int queuePos = driverQueue.positionOf(s.getDestination(), s.getVan());
            int queueTotal = driverQueue.size(s.getDestination());
            boolean isQueueLeader = (queuePos == 1);

            boolean isHighlighted = !activeMapDestination.isEmpty()
                    && activeMapDestination.equalsIgnoreCase(s.getDestination()) && isQueueLeader;
            JPanel card = VanGoModernUI.createRoundedCard(
                    16, 18,
                    isQueueLeader ? CARD_SURFACE : VanGoTheme.SURFACE_ALT,
                    isHighlighted ? BRAND_ORANGE : BORDER_NEUTRAL,
                    isHighlighted ? 2 : 1
            );
            card.setLayout(new BorderLayout(0, 10));
            card.setAlignmentX(Component.LEFT_ALIGNMENT);

            List<String> validStops = getSelectableStopsForSchedule(s);
            String defaultStop = validStops.contains(s.getDestination())
                    ? s.getDestination()
                    : validStops.get(validStops.size() - 1);

            JPanel head = new JPanel(new BorderLayout(8, 0));
            head.setOpaque(false);
            head.setAlignmentX(Component.LEFT_ALIGNMENT);

            String queueTag = isQueueLeader
                    ? " · #1 BOARDING"
                    : (queuePos > 0 ? (" · #" + queuePos + "/" + queueTotal + " STANDBY") : " · UNQUEUED");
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
            createClarityDetailRow(body, "Vehicle", safeVanModel(s.getVan()) + " (" + safeVanPlate(s.getVan()) + ")");
            createClarityDetailRow(body, "Driver", safeDriverName(s.getVan()));
            createClarityDetailRow(body, "Passenger Load", s.getBookedCount() + " / " + s.getCapacity() + " seats");

            StringBuilder stopsChain = new StringBuilder();
            for (int i = 0; i < corridorStops.size(); i++) {
                if (i > 0) {
                    stopsChain.append(" › ");
                }
                String st = corridorStops.get(i);
                stopsChain.append(st);
                if ("Bato".equalsIgnoreCase(st) && i < corridorStops.size() - 1) {
                    stopsChain.append("<br>");
                }
            }

            JLabel lblRoute = new JLabel("<html><div style='width:" + Math.max(220, innerW - 8)
                    + "px; line-height:1.35;'>Corridor: " + stopsChain.toString() + "</div></html>");
            lblRoute.setFont(VanGoTheme.font(11, Font.BOLD));
            lblRoute.setForeground(BRAND_ORANGE);
            lblRoute.setBorder(new EmptyBorder(4, 0, 4, 0));
            lblRoute.setAlignmentX(Component.LEFT_ALIGNMENT);

            body.add(lblRoute);
            body.add(Box.createRigidArea(new Dimension(0, 8)));

            JPanel waypointPanel = new JPanel(new BorderLayout(10, 0));
            waypointPanel.setOpaque(false);
            waypointPanel.setAlignmentX(Component.LEFT_ALIGNMENT);
            waypointPanel.setPreferredSize(new Dimension(innerW, 38));
            waypointPanel.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));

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
                    updateMapForCorridorAndWaypoint(s.getDestination(), pickedStop);
                }
            });

            waypointPanel.add(lblWp, BorderLayout.WEST);
            waypointPanel.add(cbWaypoints, BorderLayout.CENTER);
            body.add(waypointPanel);
            body.add(Box.createRigidArea(new Dimension(0, 8)));

            ClarityButton btn;
            if (!isQueueLeader) {
                btn = new ClarityButton(
                        queuePos > 0
                                ? ("STANDBY (#" + queuePos + ") — WAITING FOR #1 TO FILL")
                                : "NOT IN ACTIVE QUEUE",
                        TEXT_MUTED, Color.WHITE, BORDER_NEUTRAL, 11);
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
                    updateMapForCorridorAndWaypoint(s.getDestination(), chosenDropOff);
                    renderScheduleCards();

                    boolean proceed = showAutoConfirm(
                            "Confirm Trip & Drop-Off Stop",
                            "Route Van: Ormoc City → " + s.getDestination() + " (Queue #1)\n"
                            + "Your Drop-Off Stop: " + chosenDropOff + "\n"
                            + "Fare per Seat: ₱" + String.format("%.2f", computedStopFare) + "\n"
                            + "Vehicle: " + safeVanModel(s.getVan()) + " (" + safeVanPlate(s.getVan()) + ")\n\n"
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
            btn.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
            btn.setPreferredSize(new Dimension(innerW, 40));

            card.add(head, BorderLayout.NORTH);
            card.add(body, BorderLayout.CENTER);
            card.add(btn, BorderLayout.SOUTH);

            int prefH = card.getPreferredSize().height + 32;
            card.setPreferredSize(new Dimension(baseW, prefH));
            card.setMaximumSize(new Dimension(Integer.MAX_VALUE, prefH));

            card.addMouseListener(new java.awt.event.MouseAdapter() {
                @Override
                public void mouseClicked(java.awt.event.MouseEvent e) {
                    activeMapDestination = s.getDestination();
                    String wp = (String) cbWaypoints.getSelectedItem();
                    updateMapForCorridorAndWaypoint(s.getDestination(), wp);
                    renderScheduleCards();
                }
            });

            scheduleListSidebar.add(card);
            scheduleListSidebar.add(Box.createRigidArea(new Dimension(0, 12)));
        }

        scheduleListSidebar.revalidate();
        scheduleListSidebar.repaint();
    }

    private List<String> getSelectableStopsForSchedule(Schedule schedule) {
        List<String> route = (schedule.getChosenRoute() != null && !schedule.getChosenRoute().isEmpty())
                ? schedule.getChosenRoute()
                : RouteCorridor.getCanonicalRoute(schedule.getDestination());
        List<String> stops = new ArrayList<>();
        for (String st : route) {
            if (!st.equalsIgnoreCase("Ormoc City") && !stops.contains(st)) {
                stops.add(st);
            }
        }
        if (stops.isEmpty()) {
            stops.add(schedule.getDestination());
        }
        return stops;
    }

    private void updateMapForCorridorAndWaypoint(String destination, String waypoint) {
        List<String> fullCorridor = RouteCorridor.getCanonicalRoute(destination);
        List<String> activePath = RouteCorridor.trimCorridorToWaypoint(fullCorridor, waypoint);
        if (lblBreadcrumb != null) {
            lblBreadcrumb.setText("Corridor: " + RouteCorridor.breadcrumb(fullCorridor)
                    + (waypoint != null && !waypoint.isEmpty() ? "  |  Stop Line: " + RouteCorridor.breadcrumb(activePath) : ""));
        }
        if (regionalMapCanvas != null) {
            regionalMapCanvas.setCorridorAndWaypoint(destination, waypoint);
        }
    }

    private class RegionalMapCanvas extends JFXPanel {

        private WebEngine webEngine;
        private JSObject bridge;
        private final JavaBridge javaBridge = new JavaBridge();
        private volatile boolean isInitialized = false;
        private volatile boolean isDisposed = false;
        private String pendingDest = "";
        private String pendingWaypoint = "";
        private List<String> pendingCorridor = null;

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
                if (isDisposed) {
                    return;
                }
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
                    if (isDisposed) {
                        return;
                    }
                    if (newState == Worker.State.FAILED) {
                        Throwable err = webEngine.getLoadWorker().getException();
                        if (err != null) {
                            err.printStackTrace();
                        }
                    } else if (newState == Worker.State.SUCCEEDED) {
                        try {
                            Object winObj = webEngine.executeScript("window");
                            if (winObj instanceof JSObject) {
                                bridge = (JSObject) winObj;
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
                    new File("out", "map2.html")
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

        public void disposeMap() {
            isDisposed = true;
            isInitialized = false;
            Platform.runLater(() -> {
                if (webEngine != null) {
                    try {
                        webEngine.getLoadWorker().cancel();
                        webEngine.load(null);
                    } catch (Exception ignored) {
                    }
                }
            });
        }

        public class JavaBridge {

            public void onDestinationPicked(String name) {
                if (isDisposed || name == null || name.trim().isEmpty()
                        || name.equalsIgnoreCase("Ormoc City")
                        || name.equalsIgnoreCase("Ormoc")) {
                    return;
                }
                SwingUtilities.invokeLater(() -> {
                    selectedPassengerRoute = name;
                    activeMapDestination = name;
                    selectedWaypoint = name;
                    refreshPassengerRouteDropdown(false);
                    renderScheduleCards();
                    updateMapForCorridorAndWaypoint(name, name);
                });
            }
        }

        public void setCorridorAndWaypoint(String dest, String waypoint) {
            pendingDest = dest;
            pendingWaypoint = (waypoint != null && !waypoint.equalsIgnoreCase("Ormoc City")) ? waypoint : "";
            pendingCorridor = RouteCorridor.getCanonicalRoute(dest);
            if (isInitialized && !isDisposed) {
                applyCorridorAndWaypoint(pendingDest, pendingWaypoint, pendingCorridor);
            }
        }

        public void refreshMapLayout() {
            if (!isInitialized || isDisposed) {
                return;
            }
            runJs("if (window.syncMapSize) { window.syncMapSize(); } else if (typeof map !== 'undefined' && map.invalidateSize) { map.invalidateSize(); }");
            flushPendingRoute();
        }

        private void flushPendingRoute() {
            if (pendingDest != null && !pendingDest.isEmpty()) {
                applyCorridorAndWaypoint(pendingDest, pendingWaypoint, pendingCorridor);
            }
        }

        private void applyCorridorAndWaypoint(String dest, String waypoint, List<String> corridor) {
            if (dest == null || dest.trim().isEmpty()) {
                return;
            }
            List<String> fullRoute = (corridor != null && !corridor.isEmpty())
                    ? corridor
                    : RouteCorridor.getCanonicalRoute(dest);
            List<String> trimmedRoute = RouteCorridor.trimCorridorToWaypoint(fullRoute, waypoint);
            String wp = (waypoint == null || waypoint.equalsIgnoreCase("Ormoc City")) ? "" : waypoint;

            String fullArrJs = toJsArray(fullRoute);
            String trimArrJs = toJsArray(trimmedRoute);

            runJs("if (window.updateCorridorRoute) {"
                    + "  window.updateCorridorRoute('" + js(dest) + "', '" + js(wp) + "', " + fullArrJs + ", " + trimArrJs + ");"
                    + "} else if (window.previewCustomRoute) {"
                    + "  window.previewCustomRoute(" + trimArrJs + ");"
                    + "}");
        }

        private String toJsArray(List<String> stops) {
            StringBuilder sb = new StringBuilder("[");
            if (stops != null) {
                for (int i = 0; i < stops.size(); i++) {
                    if (i > 0) {
                        sb.append(",");
                    }
                    sb.append("'").append(js(stops.get(i))).append("'");
                }
            }
            sb.append("]");
            return sb.toString();
        }

        private void runJs(String script) {
            if (isDisposed) {
                return;
            }
            Platform.runLater(() -> {
                if (isDisposed || webEngine == null || webEngine.getLoadWorker().getState() != Worker.State.SUCCEEDED) {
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
        JPanel row = new JPanel(new BorderLayout(10, 0));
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

        row.add(lblKey, BorderLayout.WEST);
        row.add(lblVal, BorderLayout.CENTER);

        parent.add(row);
        parent.add(Box.createRigidArea(new Dimension(0, 4)));
        return lblVal;
    }

    // ==================== STEP 2: INTERACTIVE SEAT SELECTION ====================

    private JPanel buildSeatSelectionView() {
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(BG_CANVAS);
        root.add(createStatusHeader("Step 2 of 3", "Interactive Seat Map", true), BorderLayout.NORTH);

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
        bottomBar.setLayout(new BorderLayout(12, 0));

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

        JPanel actionBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        actionBtns.setOpaque(false);

        ClarityButton btnBack = new ClarityButton("← Go Back", CARD_SURFACE, BRAND_NAVY, BORDER_NEUTRAL, 14);
        btnBack.setPreferredSize(new Dimension(135, 48));
        btnBack.addActionListener(e -> openScheduleView(false));

        btnNextInQueueVan = new ClarityButton("No Next Van in Queue", TEXT_MUTED, Color.WHITE, BORDER_NEUTRAL, 13);
        btnNextInQueueVan.setPreferredSize(new Dimension(215, 48));
        btnNextInQueueVan.setEnabled(false);
        btnNextInQueueVan.addActionListener(e -> {
            syncFromDatabaseQuietly();
            Schedule nextSch = findNextInQueueSchedule(selectedSchedule);
            if (nextSch == null) {
                updateNextInQueueButtonState();
                return;
            }
            selectedSchedule = nextSch;
            if (selectedPassengerStop != null && !selectedPassengerStop.isBlank()) {
                selectedStopFare = getFareForStop(selectedPassengerStop);
            }
            renderSeatGrid();
        });

        ClarityButton btnProceed = new ClarityButton("Proceed to Confirm  →", BRAND_ORANGE, Color.WHITE, BRAND_ORANGE, 14);
        btnProceed.setPreferredSize(new Dimension(205, 48));
        btnProceed.addActionListener(e -> {
            if (currentSelectedSeats.isEmpty()) {
                showAutoWarn("Seat Selection Required", "Please select at least one seat on the van diagram before continuing.");
                return;
            }
            populateSummaryDetails();
            cardLayout.show(mainContainer, "SUMMARY");
        });

        actionBtns.add(btnBack);
        actionBtns.add(btnNextInQueueVan);
        actionBtns.add(btnProceed);

        bottomBar.add(infoText, BorderLayout.CENTER);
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
            g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);

            int w = getWidth();
            int h = getHeight();
            if (w <= 4 || h <= 4) {
                g2.dispose();
                return;
            }

            Color fill = new Color(0x93C5FD);
            Color stroke = new Color(0x1E293B);

            float strokeW = 2.0f;
            float inset = strokeW / 2.0f;
            float totalW = w - strokeW;
            float totalH = h - strokeW;
            float arc = Math.min(totalW * 0.22f, totalH * 0.25f);

            RoundRectangle2D seat = new RoundRectangle2D.Float(inset, inset, totalW, totalH, arc, arc);
            g2.setColor(fill);
            g2.fill(seat);

            g2.setColor(stroke);
            g2.setStroke(new BasicStroke(strokeW, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(seat);

            float backW = totalW * 0.34f;
            float dividerX = inset + backW;
            g2.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.drawLine(Math.round(dividerX), Math.round(inset + 6f), Math.round(dividerX), Math.round(inset + totalH - 6f));

            float cushX = dividerX;
            float cushW = (inset + totalW) - cushX;
            g2.setColor(VanGoTheme.NAVY);
            g2.setFont(VanGoTheme.font(11, Font.BOLD));
            FontMetrics fm = g2.getFontMetrics();
            String label = "DRIVER";
            int tx = Math.round(cushX + (cushW - fm.stringWidth(label)) / 2.0f);
            int ty = Math.round(inset + (totalH - fm.getHeight()) / 2.0f + fm.getAscent());
            g2.drawString(label, tx, ty);

            g2.dispose();
        }
    }

    private void renderSeatGrid() {
        vanBackgroundCanvas.removeAll();
        currentSelectedSeats.clear();
        updateSeatSummaryDisplay();
        updateNextInQueueButtonState();

        if (selectedSchedule == null || selectedSchedule.getVan() == null) {
            vanBackgroundCanvas.revalidate();
            vanBackgroundCanvas.repaint();
            return;
        }

        Van van = selectedSchedule.getVan();
        String modelName = safeVanModel(van).toUpperCase(Locale.ROOT);
        vanBackgroundCanvas.setVanModel(modelName);

        List<VanBackgroundPanel.SeatSlot> slots =
                VanBackgroundPanel.getSeatSlotsForModel(modelName, van.getCapacity());

        VanBackgroundPanel.SeatSlot seatOneSlot = null;
        for (VanBackgroundPanel.SeatSlot slot : slots) {
            if (slot.seatNumber == 1) {
                seatOneSlot = slot;
                break;
            }
        }
        if (seatOneSlot == null && !slots.isEmpty()) {
            for (VanBackgroundPanel.SeatSlot slot : slots) {
                if (slot.isFrontSeat && (seatOneSlot == null || slot.cy < seatOneSlot.cy)) {
                    seatOneSlot = slot;
                }
            }
        }

        DriverSeatOverlay driverSeat = new DriverSeatOverlay();
        if (seatOneSlot != null) {
            double driverCy = Math.max(0.24, seatOneSlot.cy - 0.190);
            vanBackgroundCanvas.setChildRelativeBounds(driverSeat, seatOneSlot.cx, driverCy, 0.136, 0.182);
        } else {
            vanBackgroundCanvas.setChildRelativeBounds(driverSeat, 0.788, 0.305, 0.136, 0.182);
        }
        vanBackgroundCanvas.add(driverSeat);

        for (VanBackgroundPanel.SeatSlot slot : slots) {
            if (slot.seatNumber < 1 || slot.seatNumber > van.getCapacity()) {
                continue;
            }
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
        if (selectedSchedule == null || selectedSchedule.getVan() == null) {
            return;
        }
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
        if (selectedSchedule == null) {
            lblSelectedSeatsText.setText("Selected Seats: None");
            lblTotalFareText.setText("Total Price: ₱0.00");
            return;
        }
        String vanTag = safeVanModel(selectedSchedule.getVan()) + " (" + safeVanPlate(selectedSchedule.getVan()) + ")";
        if (currentSelectedSeats.isEmpty()) {
            lblSelectedSeatsText.setText("Selected Seats: None  •  Van: " + vanTag);
            lblTotalFareText.setText("Total Price: ₱0.00");
        } else {
            Collections.sort(currentSelectedSeats);
            double unitFare = (selectedStopFare > 0) ? selectedStopFare : selectedSchedule.getFare();
            lblSelectedSeatsText.setText("Selected Seats: " + currentSelectedSeats.toString()
                    + "  •  Van: " + vanTag
                    + "  •  Stop: " + selectedPassengerStop + " (₱" + String.format("%.2f", unitFare) + "/seat)");
            double total = currentSelectedSeats.size() * unitFare;
            lblTotalFareText.setText("Total Price: ₱" + String.format("%.2f", total));
        }
    }

    // ==================== STEP 3: IMPROVED SUMMARY & INSTANT RECEIPT ====================

    private JPanel buildSummaryView() {
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(BG_CANVAS);
        root.add(createStatusHeader("Step 3 of 3", "Trip Summary & Instant Receipt", true), BorderLayout.NORTH);

        JPanel centerStage = new JPanel(new GridBagLayout());
        centerStage.setOpaque(false);
        centerStage.setBorder(new EmptyBorder(20, 28, 20, 28));

        JPanel content = new JPanel(new GridLayout(1, 2, 24, 0));
        content.setOpaque(false);
        content.setPreferredSize(new Dimension(1140, 580));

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
        totalBox.setMaximumSize(new Dimension(Integer.MAX_VALUE, 62));

        JLabel lblTotalCaption = new JLabel("Total Fare at Counter");
        lblTotalCaption.setFont(VanGoTheme.font(13, Font.BOLD));
        lblTotalCaption.setForeground(BRAND_NAVY);

        lblSumTotal = new JLabel("₱0.00");
        lblSumTotal.setFont(VanGoTheme.font(24, Font.BOLD));
        lblSumTotal.setForeground(BRAND_ORANGE);

        totalBox.add(lblTotalCaption, BorderLayout.WEST);
        totalBox.add(lblSumTotal, BorderLayout.EAST);

        summaryCard.add(summaryBody, BorderLayout.CENTER);
        summaryCard.add(totalBox, BorderLayout.SOUTH);

        JPanel confirmCard = VanGoModernUI.createRoundedCard(26, 28);
        confirmCard.setLayout(new BorderLayout(0, 16));

        JPanel formHeader = new JPanel();
        formHeader.setLayout(new BoxLayout(formHeader, BoxLayout.Y_AXIS));
        formHeader.setOpaque(false);

        JLabel lblFormBadge = new JLabel("INSTANT RECEIPT & DISPATCH");
        lblFormBadge.setFont(VanGoTheme.font(11, Font.BOLD));
        lblFormBadge.setForeground(BRAND_ORANGE);

        JLabel lblFormTitle = new JLabel("Confirm & Print Boarding Pass");
        lblFormTitle.setFont(VanGoTheme.h2());
        lblFormTitle.setForeground(BRAND_NAVY);

        JLabel lblFormSub = new JLabel("<html><div style='width:440px; color:#475569; font-size:13px; line-height:1.5;'>"
                + "Check your drop-off stop, corridor path, and selected seats on the left. "
                + "Confirming locks your seats immediately and sends your boarding pass receipt to the printer."
                + "</div></html>");
        lblFormSub.setFont(VanGoTheme.font(13, Font.PLAIN));

        formHeader.add(lblFormBadge);
        formHeader.add(Box.createRigidArea(new Dimension(0, 4)));
        formHeader.add(lblFormTitle);
        formHeader.add(Box.createRigidArea(new Dimension(0, 10)));
        formHeader.add(lblFormSub);
        confirmCard.add(formHeader, BorderLayout.NORTH);

        JPanel receiptPreviewBox = VanGoModernUI.createRoundedCard(16, 16, VanGoModernUI.SURFACE_ALT, BORDER_NEUTRAL, 1);
        receiptPreviewBox.setLayout(new BoxLayout(receiptPreviewBox, BoxLayout.Y_AXIS));

        JLabel lblReceiptTag = new JLabel("RECEIPT OUTPUT PREVIEW");
        lblReceiptTag.setFont(VanGoTheme.font(10, Font.BOLD));
        lblReceiptTag.setForeground(TEXT_MUTED);
        lblReceiptTag.setAlignmentX(Component.LEFT_ALIGNMENT);

        String[] steps = {
            "• Instant Seat Lock — Selected seats are reserved as soon as you confirm.",
            "• Auto-Print Ready — Boarding pass formats automatically for counter printing.",
            "• Counter Check-In — Present your printed pass at the booking counter."
        };
        receiptPreviewBox.add(lblReceiptTag);
        receiptPreviewBox.add(Box.createRigidArea(new Dimension(0, 10)));
        for (String step : steps) {
            JLabel lblStepItem = new JLabel(step);
            lblStepItem.setFont(VanGoTheme.font(13, Font.BOLD));
            lblStepItem.setForeground(BRAND_NAVY);
            lblStepItem.setAlignmentX(Component.LEFT_ALIGNMENT);
            receiptPreviewBox.add(lblStepItem);
            receiptPreviewBox.add(Box.createRigidArea(new Dimension(0, 10)));
        }

        confirmCard.add(receiptPreviewBox, BorderLayout.CENTER);

        JPanel actionPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 0));
        actionPanel.setOpaque(false);

        ClarityButton btnBack = new ClarityButton("← Change Seats", CARD_SURFACE, BRAND_NAVY, BORDER_NEUTRAL, 14);
        btnBack.setPreferredSize(new Dimension(160, 50));
        btnBack.addActionListener(e -> cardLayout.show(mainContainer, "SEATS"));

        ClarityButton btnSubmit = new ClarityButton("Confirm & Print Receipt  →", BRAND_ORANGE, Color.WHITE, BRAND_ORANGE, 14);
        btnSubmit.setPreferredSize(new Dimension(250, 50));
        btnSubmit.addActionListener(e -> handleBookingSubmission());

        actionPanel.add(btnBack);
        actionPanel.add(btnSubmit);

        confirmCard.add(actionPanel, BorderLayout.SOUTH);

        content.add(summaryCard);
        content.add(confirmCard);
        centerStage.add(content);
        root.add(centerStage, BorderLayout.CENTER);

        return root;
    }

    private void populateSummaryDetails() {
        if (selectedSchedule == null) {
            return;
        }
        generatedReferenceNumber = "VG-" + (100000 + new Random().nextInt(900000));
        String stopName = (selectedPassengerStop != null && !selectedPassengerStop.isEmpty())
                ? selectedPassengerStop
                : selectedSchedule.getDestination();
        double unitFare = (selectedStopFare > 0) ? selectedStopFare : getFareForStop(stopName);
        List<String> fullCorridor = RouteCorridor.getCanonicalRoute(selectedSchedule.getDestination());
        List<String> stopPath = RouteCorridor.trimCorridorToWaypoint(fullCorridor, stopName);

        lblSumRef.setText(generatedReferenceNumber);
        lblSumDest.setText(stopName + " (₱" + String.format("%.2f", unitFare) + "/seat)");
        lblSumCorridor.setText("<html><div style='width:270px; text-align:right;'>"
                + RouteCorridor.breadcrumb(stopPath) + "</div></html>");
        lblSumTime.setText(selectedSchedule.getDepartureTime());
        lblSumVan.setText(safeVanModel(selectedSchedule.getVan()) + " (" + safeVanPlate(selectedSchedule.getVan()) + ")");
        lblSumDriver.setText(safeDriverName(selectedSchedule.getVan()));
        lblSumSeats.setText(currentSelectedSeats.size() + " seat(s): " + currentSelectedSeats.toString());

        double total = currentSelectedSeats.size() * unitFare;
        lblSumTotal.setText("₱" + String.format("%.2f", total));
    }

    private void handleBookingSubmission() {
        if (selectedSchedule == null) {
            showAutoWarn("No Active Trip", "Please select a trip and seats before confirming a booking.");
            openScheduleView(false);
            return;
        }

        String targetScheduleId = selectedSchedule.getId();
        List<Integer> seatsToBook = new ArrayList<>(currentSelectedSeats);
        String stopName = (selectedPassengerStop != null && !selectedPassengerStop.isEmpty())
                ? selectedPassengerStop
                : selectedSchedule.getDestination();
        double unitFare = (selectedStopFare > 0) ? selectedStopFare : getFareForStop(stopName);
        String refNo = (generatedReferenceNumber != null && !generatedReferenceNumber.isBlank())
                ? generatedReferenceNumber
                : ("VG-" + (100000 + new Random().nextInt(900000)));

        syncFromDatabaseQuietly();
        Schedule activeSchedule = findScheduleById(targetScheduleId);
        if (activeSchedule == null || activeSchedule.isDispatched()) {
            showAutoWarn("Trip Unavailable", "This trip was already dispatched. Please choose another queued van.");
            openScheduleView(false);
            return;
        }

        for (int seat : seatsToBook) {
            if (activeSchedule.isSeatBooked(seat)) {
                selectedSchedule = activeSchedule;
                showAutoError("Seat Unavailable", "Seat #" + seat + " was just reserved by another passenger. Please choose another seat.");
                renderSeatGrid();
                cardLayout.show(mainContainer, "SEATS");
                return;
            }
        }

        for (int seat : seatsToBook) {
            activeSchedule.bookSeat(seat);
        }

        double total = seatsToBook.size() * unitFare;

        Booking booking = new Booking(
                refNo,
                activeSchedule,
                seatsToBook,
                "Walk-In Passenger",
                "N/A",
                stopName,
                unitFare,
                total
        );
        booking.setStatus("UNCONFIRMED");
        bookingDatabase.put(refNo, booking);
        persistCurrentState();

        boolean justFilled = activeSchedule.isFull();
        String fullNotice = justFilled
                ? "\n\nVan is now FULL (" + activeSchedule.getBookedCount() + "/" + activeSchedule.getCapacity()
                + ") - ready for dispatch."
                : "";

        showReceiptAndAutoPrint(booking, stopName, unitFare, fullNotice);

        selectedSchedule = null;
        selectedPassengerRoute = "";
        selectedPassengerStop = "";
        selectedStopFare = 0.0;
        generatedReferenceNumber = "";
        currentSelectedSeats.clear();
        refreshAdminTables();
        renderScheduleCards();
        refreshWelcomeMetrics();
        cardLayout.show(mainContainer, "WELCOME");
    }

    // ==================== PORTAL LANDING & SIGN-IN ====================

    private JPanel buildPortalLandingView() {
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(BG_CANVAS);
        root.add(createStatusHeader("Operations Portal", "Admin & Driver Portal Landing", false), BorderLayout.NORTH);

        JPanel center = new JPanel(new GridBagLayout());
        center.setOpaque(false);
        center.setBorder(new EmptyBorder(24, 28, 24, 28));

        JPanel wrapper = new JPanel();
        wrapper.setLayout(new BoxLayout(wrapper, BoxLayout.Y_AXIS));
        wrapper.setOpaque(false);

        JLabel heading = new JLabel("Select Portal");
        heading.setFont(VanGoTheme.font(28, Font.BOLD));
        heading.setForeground(BRAND_NAVY);
        heading.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel sub = new JLabel(BYPASS_ADMIN_PASSWORD
                ? "Administrator password is optional right now; Driver sign-in selects your driver profile."
                : "Administrator requires a password; Driver sign-in selects your driver profile.");
        sub.setFont(VanGoTheme.font(14, Font.PLAIN));
        sub.setForeground(TEXT_MUTED);
        sub.setAlignmentX(Component.CENTER_ALIGNMENT);

        JPanel cardsRow = new JPanel(new GridLayout(1, 2, 22, 0));
        cardsRow.setOpaque(false);
        cardsRow.setPreferredSize(new Dimension(760, 250));
        cardsRow.setMaximumSize(new Dimension(760, 250));
        cardsRow.setAlignmentX(Component.CENTER_ALIGNMENT);

        JPanel adminCard = createClarityCard();
        adminCard.setLayout(new BorderLayout(0, 12));
        JLabel adminTitle = new JLabel("Administrator Portal");
        adminTitle.setFont(VanGoTheme.h2());
        adminTitle.setForeground(BRAND_NAVY);
        JLabel adminDesc = new JLabel("<html><div style='color:#475569; line-height:1.45;'>"
                + "Dispatch vans, manage route queues, confirm bookings, update stop fares, and manage fleet & drivers.</div></html>");
        adminDesc.setFont(VanGoTheme.font(13, Font.PLAIN));
        ClarityButton btnGoAdmin = new ClarityButton("Admin Sign-In  →", BRAND_NAVY, Color.WHITE, BRAND_NAVY, 14);
        btnGoAdmin.setPreferredSize(new Dimension(0, 46));
        btnGoAdmin.addActionListener(e -> {
            if (BYPASS_ADMIN_PASSWORD) {
                syncFromDatabaseQuietly();
                refreshAdminTables();
                cardLayout.show(mainContainer, "ADMIN_DASHBOARD");
            } else {
                openRoleLogin(PortalMode.ADMIN);
            }
        });
        adminCard.add(adminTitle, BorderLayout.NORTH);
        adminCard.add(adminDesc, BorderLayout.CENTER);
        adminCard.add(btnGoAdmin, BorderLayout.SOUTH);

        JPanel driverCard = createClarityCard();
        driverCard.setLayout(new BorderLayout(0, 12));
        JLabel driverTitle = new JLabel("Driver Portal");
        driverTitle.setFont(VanGoTheme.h2());
        driverTitle.setForeground(BRAND_NAVY);
        JLabel driverDesc = new JLabel("<html><div style='color:#475569; line-height:1.45;'>"
                + "Select your driver profile to join route queues, pick corridors, and request early departure.</div></html>");
        driverDesc.setFont(VanGoTheme.font(13, Font.PLAIN));
        ClarityButton btnGoDriver = new ClarityButton("Driver Sign-In  →", BRAND_ORANGE, Color.WHITE, BRAND_ORANGE, 14);
        btnGoDriver.setPreferredSize(new Dimension(0, 46));
        btnGoDriver.addActionListener(e -> openRoleLogin(PortalMode.DRIVER));
        driverCard.add(driverTitle, BorderLayout.NORTH);
        driverCard.add(driverDesc, BorderLayout.CENTER);
        driverCard.add(btnGoDriver, BorderLayout.SOUTH);

        cardsRow.add(adminCard);
        cardsRow.add(driverCard);

        wrapper.add(heading);
        wrapper.add(Box.createRigidArea(new Dimension(0, 6)));
        wrapper.add(sub);
        wrapper.add(Box.createRigidArea(new Dimension(0, 26)));
        wrapper.add(cardsRow);

        center.add(wrapper);
        root.add(center, BorderLayout.CENTER);
        return root;
    }

    private void openRoleLogin(PortalMode role) {
        syncFromDatabaseQuietly();
        activeLoginRole = (role == PortalMode.DRIVER) ? PortalMode.DRIVER : PortalMode.ADMIN;
        boolean isDriver = (activeLoginRole == PortalMode.DRIVER);
        boolean showPasswordField = !isDriver && !BYPASS_ADMIN_PASSWORD;

        if (lblLoginRoleBadge != null) {
            lblLoginRoleBadge.setText(isDriver ? "DRIVER ACCESS" : "ADMIN AUTHENTICATION");
        }
        if (lblLoginTitle != null) {
            lblLoginTitle.setText(isDriver ? "Driver Portal Sign-In" : "Administrator Sign-In");
        }
        if (lblLoginSub != null) {
            lblLoginSub.setText(isDriver
                    ? "Choose your driver account to open the Driver Console."
                    : (BYPASS_ADMIN_PASSWORD
                            ? "Password check is currently optional. Click Sign In to open Operations Control."
                            : "Enter the administrator password to open Operations Control."));
        }
        if (lblLoginDriverLabel != null) {
            lblLoginDriverLabel.setVisible(isDriver);
        }
        if (cbActiveDriverLogin != null) {
            cbActiveDriverLogin.setVisible(isDriver);
        }
        if (lblLoginPasswordLabel != null) {
            lblLoginPasswordLabel.setVisible(showPasswordField);
        }
        if (txtPortalPassword != null) {
            txtPortalPassword.setVisible(showPasswordField);
            txtPortalPassword.setText("");
            if (showPasswordField) {
                SwingUtilities.invokeLater(txtPortalPassword::requestFocusInWindow);
            }
        }
        if (btnSignIn != null) {
            btnSignIn.setText(isDriver ? "Continue  →" : "Sign In  →");
        }
        cardLayout.show(mainContainer, "PORTAL_LOGIN");
    }

    private JPanel buildPortalLoginView() {
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(BG_CANVAS);
        root.add(createStatusHeader("Portal Sign-In", "Role Access", false), BorderLayout.NORTH);

        JPanel center = new JPanel(new GridBagLayout());
        center.setOpaque(false);

        JPanel card = createClarityCard();
        card.setPreferredSize(new Dimension(450, 360));
        card.setLayout(new BorderLayout(0, 14));

        JPanel top = new JPanel();
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        top.setOpaque(false);

        lblLoginRoleBadge = new JLabel("ADMIN AUTHENTICATION");
        lblLoginRoleBadge.setFont(VanGoTheme.font(11, Font.BOLD));
        lblLoginRoleBadge.setForeground(BRAND_ORANGE);

        lblLoginTitle = new JLabel("Administrator Sign-In");
        lblLoginTitle.setFont(VanGoTheme.h2());
        lblLoginTitle.setForeground(BRAND_NAVY);

        lblLoginSub = new JLabel("Enter the administrator password to open Operations Control.");
        lblLoginSub.setFont(VanGoTheme.font(12, Font.PLAIN));
        lblLoginSub.setForeground(TEXT_MUTED);

        top.add(lblLoginRoleBadge);
        top.add(Box.createRigidArea(new Dimension(0, 4)));
        top.add(lblLoginTitle);
        top.add(Box.createRigidArea(new Dimension(0, 4)));
        top.add(lblLoginSub);

        JPanel fields = new JPanel();
        fields.setLayout(new BoxLayout(fields, BoxLayout.Y_AXIS));
        fields.setOpaque(false);

        lblLoginDriverLabel = new JLabel("Select Driver Profile:");
        lblLoginDriverLabel.setFont(VanGoTheme.font(12, Font.BOLD));
        lblLoginDriverLabel.setForeground(TEXT_MUTED);
        lblLoginDriverLabel.setAlignmentX(Component.LEFT_ALIGNMENT);

        cbActiveDriverLogin = new JComboBox<>(drivers.toArray(new Driver[0]));
        VanGoModernUI.styleComboBox(cbActiveDriverLogin);
        cbActiveDriverLogin.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        cbActiveDriverLogin.setAlignmentX(Component.LEFT_ALIGNMENT);

        lblLoginPasswordLabel = new JLabel("Password:");
        lblLoginPasswordLabel.setFont(VanGoTheme.font(12, Font.BOLD));
        lblLoginPasswordLabel.setForeground(TEXT_MUTED);
        lblLoginPasswordLabel.setAlignmentX(Component.LEFT_ALIGNMENT);

        txtPortalPassword = new JPasswordField();
        txtPortalPassword.setFont(VanGoTheme.font(14, Font.PLAIN));
        txtPortalPassword.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        txtPortalPassword.setAlignmentX(Component.LEFT_ALIGNMENT);

        fields.add(lblLoginDriverLabel);
        fields.add(Box.createRigidArea(new Dimension(0, 4)));
        fields.add(cbActiveDriverLogin);
        fields.add(Box.createRigidArea(new Dimension(0, 12)));
        fields.add(lblLoginPasswordLabel);
        fields.add(Box.createRigidArea(new Dimension(0, 4)));
        fields.add(txtPortalPassword);

        JPanel btns = new JPanel(new GridLayout(1, 2, 10, 0));
        btns.setOpaque(false);
        btns.setPreferredSize(new Dimension(0, 44));

        ClarityButton btnBack = new ClarityButton("← Landing", CARD_SURFACE, BRAND_NAVY, BORDER_NEUTRAL, 13);
        btnBack.addActionListener(e -> {
            txtPortalPassword.setText("");
            cardLayout.show(mainContainer, "PORTAL_LANDING");
        });

        btnSignIn = new ClarityButton("Sign In  →", BRAND_ORANGE, Color.WHITE, BRAND_ORANGE, 13);
        Runnable submitLogin = () -> {
            if (activeLoginRole == PortalMode.ADMIN) {
                String entered = new String(txtPortalPassword.getPassword());
                txtPortalPassword.setText("");
                if (!BYPASS_ADMIN_PASSWORD && !ADMIN_PORTAL_PASSWORD.equals(entered)) {
                    showAutoError("Invalid Password", "Incorrect Administrator password.");
                    return;
                }
                refreshAdminTables();
                cardLayout.show(mainContainer, "ADMIN_DASHBOARD");
            } else {
                Driver selected = (Driver) cbActiveDriverLogin.getSelectedItem();
                if (selected == null) {
                    showAutoWarn("No Driver Selected", "No driver profiles found in the database.");
                    return;
                }
                loggedInDriver = selected;
                renderDriverDashboard();
                cardLayout.show(mainContainer, "DRIVER_DASHBOARD");
            }
        };
        btnSignIn.addActionListener(e -> submitLogin.run());
        txtPortalPassword.addActionListener(e -> submitLogin.run());

        btns.add(btnBack);
        btns.add(btnSignIn);

        card.add(top, BorderLayout.NORTH);
        card.add(fields, BorderLayout.CENTER);
        card.add(btns, BorderLayout.SOUTH);

        center.add(card);
        root.add(center, BorderLayout.CENTER);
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
                if (d.getId().equalsIgnoreCase(previouslySelected.getId())) {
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
        root.add(createStatusHeader("Administrator Workspace", "Booking Counter & Operations Control", false), BorderLayout.NORTH);

        JPanel body = new JPanel(new BorderLayout(0, 14));
        body.setBorder(new EmptyBorder(16, 24, 16, 24));
        body.setOpaque(false);

        JPanel kpiStrip = new JPanel(new GridLayout(1, 5, 12, 0));
        kpiStrip.setOpaque(false);
        kpiStrip.setPreferredSize(new Dimension(0, 96));
        kpiStrip.add(createStatCard("Trips Today", "0", "queued & active", BRAND_NAVY));
        kpiStrip.add(createStatCard("Ready to Dispatch", "0", "full or approved", SEMANTIC_AMBER));
        kpiStrip.add(createStatCard("Pending Approval", "0", "early-departure requests", SEMANTIC_RED));
        kpiStrip.add(createStatCard("Boarding", "0", "#1 vans accepting load", SEMANTIC_GO));
        kpiStrip.add(createStatCard("Fleet Utilization", "0%", "seats booked today", BRAND_ORANGE));
        body.add(kpiStrip, BorderLayout.NORTH);

        segmentedTabBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 6));
        segmentedTabBar.setOpaque(false);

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
        addSegmentedTab("COUNTER", "Booking Counter");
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

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        footer.setOpaque(false);
        ClarityButton btnSignOut = new ClarityButton("← Portal Landing", CARD_SURFACE, BRAND_NAVY, BORDER_NEUTRAL, 13);
        btnSignOut.setPreferredSize(new Dimension(160, 40));
        btnSignOut.addActionListener(e -> cardLayout.show(mainContainer, "PORTAL_LANDING"));
        footer.add(btnSignOut);

        root.add(body, BorderLayout.CENTER);
        root.add(footer, BorderLayout.SOUTH);

        showTab("DISPATCH");
        refreshKpiCards();
        return root;
    }

    private JPanel createStatCard(String title, String initialValue, String sub, Color accent) {
        JPanel card = VanGoModernUI.createRoundedCard(12, 14);
        card.setLayout(new BorderLayout(10, 0));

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
        stripe.setPreferredSize(new Dimension(8, 0));

        JLabel lblTitle = new JLabel(title.toUpperCase());
        lblTitle.setFont(VanGoTheme.font(10, Font.BOLD));
        lblTitle.setForeground(TEXT_MUTED);

        JLabel lblValue = new JLabel(initialValue);
        lblValue.setFont(VanGoTheme.font(22, Font.BOLD));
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
        btn.setPreferredSize(new Dimension(132, 36));
        btn.setBorder(new EmptyBorder(0, 0, 0, 0));
        btn.addActionListener(e -> {
            syncFromDatabaseQuietly();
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
                showAutoWarn("Select a Trip", "Please click a trip row in the dispatch queue first.");
                return;
            }
            String tripId = (String) modelDispatch.getValueAt(selectedRow, 0);
            syncFromDatabaseQuietly();
            Schedule sch = findScheduleById(tripId);
            if (sch != null) {
                executeDispatchFlow(sch);
            }
        });

        btnRejectEarly.addActionListener(e -> {
            int selectedRow = table.getSelectedRow();
            if (selectedRow < 0) {
                showAutoWarn("Select a Trip", "Please select a trip with an early departure request first.");
                return;
            }
            String tripId = (String) modelDispatch.getValueAt(selectedRow, 0);
            syncFromDatabaseQuietly();
            Schedule sch = findScheduleById(tripId);
            if (sch != null && sch.getDriverDepartureRequested()) {
                String reason = showAutoInput(
                        "Reject Early Departure",
                        "Provide a brief reason for the driver:",
                        ""
                );
                if (reason == null || reason.trim().isEmpty()) {
                    return;
                }

                sch.setDriverDepartureRequested(false);
                sch.setState(Schedule.DispatchState.SCHEDULED);
                sch.setRejectionReason(reason.trim());
                persistCurrentState();

                showAutoInfo("Request Rejected", "Early departure rejected. The van remains open for boarding.");
                refreshAdminTables();
            } else {
                showAutoWarn("No Pending Request", "The selected trip does not have an active early departure request.");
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
        if (schedule == null || schedule.getVan() == null) {
            return;
        }
        String dest = schedule.getDestination();
        Van frontVan = driverQueue.peek(dest);

        if (frontVan == null) {
            driverQueue.enqueueIfAbsent(dest, schedule.getVan());
            frontVan = driverQueue.peek(dest);
        }

        if (frontVan == null || !frontVan.getId().equalsIgnoreCase(schedule.getVan().getId())) {
            String message = String.format(
                    "Route: %s%n"
                    + "Selected Van: %s (%s) — Queue #%d%n"
                    + "Queue #1 Leader: %s (%s) driven by %s%n%n"
                    + "Queue #1 must depart before later vans in line.",
                    dest,
                    safeVanModel(schedule.getVan()), safeVanPlate(schedule.getVan()),
                    driverQueue.positionOf(dest, schedule.getVan()),
                    safeVanModel(frontVan), safeVanPlate(frontVan), safeDriverName(frontVan)
            );
            showAutoWarn("FCFS Queue Order Lock", message);
            return;
        }

        int booked = schedule.getBookedCount();
        int cap = schedule.getCapacity();
        int minRequired = (int) Math.ceil(cap * MIN_EARLY_LOAD_RATIO);

        if (!schedule.isFull() && !schedule.getDriverDepartureRequested()) {
            showAutoWarn(
                    "Van Not Full Yet",
                    "Current Load: " + booked + " / " + cap + " passengers.\n"
                    + "A van must reach 100% capacity, or have an early departure request with at least "
                    + minRequired + " passengers (70% load)."
            );
            return;
        }

        if (!schedule.isFull() && booked < minRequired) {
            showAutoWarn(
                    "Minimum Load Not Met",
                    "Current Load: " + booked + " / " + cap + " passengers.\n"
                    + "At least " + minRequired + " passengers (70%) are required for early departure."
            );
            return;
        }

        driverQueue.dequeue(dest);
        removeQueueDate(dest, schedule.getVan());
        schedule.setDispatched(true);
        schedule.setDriverDepartureRequested(false);
        schedule.getVan().incrementTripsCompleted();
        schedule.setDispatchedAt(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")));
        persistCurrentState();

        Van nextInLine = driverQueue.peek(dest);
        String nextMsg = (nextInLine != null)
                ? ("Next Boarding (#1 Now): " + safeVanModel(nextInLine) + " [" + safeVanPlate(nextInLine) + "] — " + safeDriverName(nextInLine))
                : ("No standby vans waiting in the " + dest + " queue.");

        showAutoInfo(
                "Trip Dispatched",
                "Trip ID: " + schedule.getId() + " (" + dest + ")\n"
                + "Passenger Load: " + booked + " / " + cap + "\n"
                + "Vehicle: " + safeVanModel(schedule.getVan()) + " (" + safeVanPlate(schedule.getVan()) + ")\n"
                + "Driver: " + safeDriverName(schedule.getVan()) + "\n\n"
                + nextMsg
        );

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
                showAutoWarn("Select a Row", "Please select a queued van row first.");
                return;
            }
            String route = (String) modelQueue.getValueAt(row, 0);
            String currentDate = (String) modelQueue.getValueAt(row, 2);
            String plate = (String) modelQueue.getValueAt(row, 4);
            syncFromDatabaseQuietly();
            Van targetVan = findVanByPlate(plate);
            if (targetVan == null) {
                return;
            }

            String newDate = showAutoInput(
                    "Edit Queue Date",
                    "Enter new Queue Date (YYYY-MM-DD) for " + safeVanModel(targetVan) + " (" + plate + "):",
                    currentDate
            );
            if (newDate != null && !newDate.trim().isEmpty()) {
                setQueueDate(route, targetVan, newDate.trim());
                persistCurrentState();
                refreshAdminTables();
                renderScheduleCards();
                showAutoInfo("Queue Date Updated", "Updated queue date to " + newDate.trim() + ".");
            }
        });

        btnForfeit.addActionListener(e -> {
            int row = table.getSelectedRow();
            if (row < 0) {
                showAutoWarn("Select a Row", "Please select a queued driver row to forfeit.");
                return;
            }
            String route = (String) modelQueue.getValueAt(row, 0);
            String qPosStr = (String) modelQueue.getValueAt(row, 1);
            String plate = (String) modelQueue.getValueAt(row, 4);
            String driverName = (String) modelQueue.getValueAt(row, 5);
            syncFromDatabaseQuietly();
            Van targetVan = findVanByPlate(plate);
            if (targetVan == null) {
                return;
            }

            boolean confirmed = showAutoConfirm(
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
        if (route == null || van == null) {
            return;
        }
        driverQueue.removeVan(route, van);
        removeQueueDate(route, van);

        schedules.removeIf(s -> !s.isDispatched()
                && s.getDestination() != null
                && s.getDestination().equalsIgnoreCase(route)
                && s.getVan() != null
                && s.getVan().getId() != null
                && s.getVan().getId().equalsIgnoreCase(van.getId()));
        persistCurrentState();

        Van nextUp = driverQueue.peek(route);
        String promoMsg = (nextUp != null)
                ? ("Promoted to #1 Boarding: " + safeVanModel(nextUp) + " (" + safeVanPlate(nextUp) + ") — " + safeDriverName(nextUp))
                : ("No other vans waiting in the " + route + " queue.");

        refreshAdminTables();
        renderScheduleCards();
        refreshWelcomeMetrics();
        if (loggedInDriver != null) {
            renderDriverDashboard();
        }

        showAutoInfo(
                "Queue Slot Forfeited",
                "Removed: " + safeDriverName(van) + " (" + safeVanPlate(van) + ") from " + route + "\n\n"
                + promoMsg
        );
    }

    private Van findVanByPlate(String plate) {
        if (plate == null) {
            return null;
        }
        for (Van v : vans) {
            if (v.getPlateNumber() != null && v.getPlateNumber().equalsIgnoreCase(plate.trim())) {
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
            if (v.getId() != null && v.getId().equalsIgnoreCase(id.trim())) {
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
            if (d.getId() != null && d.getId().equalsIgnoreCase(id.trim())) {
                return d;
            }
        }
        return null;
    }

    private JPanel buildCounterTab() {
        JPanel panel = new JPanel(new BorderLayout(16, 0));
        panel.setBorder(new EmptyBorder(16, 16, 16, 16));
        panel.setOpaque(false);

        JPanel leftCard = createClarityCard();
        leftCard.setLayout(new BorderLayout(0, 10));

        JPanel topBar = new JPanel(new BorderLayout(10, 0));
        topBar.setOpaque(false);

        JLabel lblListTitle = new JLabel("All Receipts & Bookings");
        lblListTitle.setFont(VanGoTheme.h3());
        lblListTitle.setForeground(BRAND_NAVY);

        JPanel filterGroup = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        filterGroup.setOpaque(false);

        txtCounterFilter = VanGoModernUI.createStyledTextField("Filter ref, route, or status...");
        txtCounterFilter.setPreferredSize(new Dimension(210, 36));

        ClarityButton btnClearFilter = new ClarityButton("Clear", CARD_SURFACE, BRAND_NAVY, BORDER_NEUTRAL, 12);
        btnClearFilter.setPreferredSize(new Dimension(76, 36));

        filterGroup.add(txtCounterFilter);
        filterGroup.add(btnClearFilter);

        topBar.add(lblListTitle, BorderLayout.WEST);
        topBar.add(filterGroup, BorderLayout.EAST);

        String[] cols = {"Ref No", "Route / Stop", "Seats", "Status"};
        modelCounterBookings = new DefaultTableModel(cols, 0) {
            @Override
            public boolean isCellEditable(int r, int c) {
                return false;
            }
        };

        tableCounterBookings = createClarityTable(modelCounterBookings);
        tableCounterBookings.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        JScrollPane listScroll = VanGoModernUI.wrapTable(tableCounterBookings);

        JPanel rightCard = createClarityCard();
        rightCard.setLayout(new BorderLayout(0, 12));
        rightCard.setPreferredSize(new Dimension(440, 0));

        JLabel lblDetailTitle = new JLabel("Receipt Details & Counter Actions");
        lblDetailTitle.setFont(VanGoTheme.h3());
        lblDetailTitle.setForeground(BRAND_NAVY);

        txtCounterReceipt = new JTextArea();
        txtCounterReceipt.setEditable(false);
        txtCounterReceipt.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        txtCounterReceipt.setForeground(TEXT_PRIMARY);
        txtCounterReceipt.setBackground(VanGoModernUI.SURFACE_ALT);
        txtCounterReceipt.setBorder(new EmptyBorder(14, 16, 14, 16));
        txtCounterReceipt.setText("Select any receipt row on the left to view details, confirm booking, or terminate the booking.");

        JScrollPane receiptScroll = new JScrollPane(txtCounterReceipt);
        receiptScroll.setBorder(new LineBorder(BORDER_NEUTRAL, 1, true));

        JPanel actionRow = new JPanel(new GridLayout(1, 2, 10, 0));
        actionRow.setOpaque(false);
        actionRow.setPreferredSize(new Dimension(0, 46));

        ClarityButton btnTerminate = new ClarityButton("Terminate Booking", SEMANTIC_RED, Color.WHITE, SEMANTIC_RED, 13);
        btnTerminate.setEnabled(false);

        ClarityButton btnConfirmBooking = new ClarityButton("Confirm Booking", SEMANTIC_GO, Color.WHITE, SEMANTIC_GO, 13);
        btnConfirmBooking.setEnabled(false);

        actionRow.add(btnTerminate);
        actionRow.add(btnConfirmBooking);

        Runnable syncReceiptSelection = () -> {
            int row = tableCounterBookings.getSelectedRow();
            if (row < 0 || row >= modelCounterBookings.getRowCount()) {
                txtCounterReceipt.setText("Select any receipt row on the left to view details, confirm booking, or terminate the booking.");
                btnConfirmBooking.setEnabled(false);
                btnTerminate.setEnabled(false);
                return;
            }
            String ref = String.valueOf(modelCounterBookings.getValueAt(row, 0));
            Booking b = bookingDatabase.get(ref);
            if (b == null) {
                txtCounterReceipt.setText("Booking not found: " + ref);
                btnConfirmBooking.setEnabled(false);
                btnTerminate.setEnabled(false);
                return;
            }

            Schedule sch = b.getSchedule();
            String vanInfo = (sch != null && sch.getVan() != null)
                    ? safeVanModel(sch.getVan()) + " (" + safeVanPlate(sch.getVan()) + ")"
                    : "N/A";
            String driverInfo = (sch != null && sch.getVan() != null)
                    ? safeDriverName(sch.getVan())
                    : "N/A";
            String destInfo = (sch != null) ? sch.getDestination() : "N/A";
            String stopInfo = (b.getDropOffStop() != null && !b.getDropOffStop().isBlank()) ? b.getDropOffStop() : destInfo;
            String ruleInfo = (sch != null) ? sch.getDepartureTime() : "N/A";
            String normalizedStatus = normalizeBookingStatusValue(b.getStatus());

            txtCounterReceipt.setText(
                    "========================================\n"
                    + "        VANGO EXPRESS BOARDING RECEIPT\n"
                    + "========================================\n"
                    + "Booking Ref : " + b.getReferenceNo() + "\n"
                    + "Passenger   : " + b.getPassengerName() + " (" + b.getPassengerContact() + ")\n"
                    + "Route Van   : " + destInfo + "\n"
                    + "Drop-Off    : " + stopInfo + "\n"
                    + "Dispatch    : " + ruleInfo + "\n"
                    + "Vehicle     : " + vanInfo + "\n"
                    + "Driver      : " + driverInfo + "\n"
                    + "Seats       : " + b.getSelectedSeats() + "\n"
                    + "Status      : " + normalizedStatus + "\n"
                    + "========================================"
            );

            boolean alreadyConfirmed = "CONFIRMED".equalsIgnoreCase(normalizedStatus);
            boolean tripDispatched = (sch != null && sch.isDispatched());
            btnConfirmBooking.setEnabled(!alreadyConfirmed);
            btnTerminate.setEnabled(!tripDispatched);
        };

        tableCounterBookings.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                syncReceiptSelection.run();
            }
        });

        txtCounterFilter.addActionListener(e -> refreshCounterTable());
        txtCounterFilter.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override
            public void insertUpdate(javax.swing.event.DocumentEvent e) {
                refreshCounterTable();
            }

            @Override
            public void removeUpdate(javax.swing.event.DocumentEvent e) {
                refreshCounterTable();
            }

            @Override
            public void changedUpdate(javax.swing.event.DocumentEvent e) {
                refreshCounterTable();
            }
        });

        btnClearFilter.addActionListener(e -> {
            txtCounterFilter.setText("");
            refreshCounterTable();
        });

        btnConfirmBooking.addActionListener(e -> {
            int row = tableCounterBookings.getSelectedRow();
            if (row < 0) {
                return;
            }
            String ref = String.valueOf(modelCounterBookings.getValueAt(row, 0));

            syncFromDatabaseQuietly();
            Booking b = bookingDatabase.get(ref);
            if (b == null) {
                showAutoWarn("Not Found", "Receipt " + ref + " no longer exists.");
                refreshCounterTable();
                return;
            }

            b.setStatus("CONFIRMED");
            persistCurrentState();
            refreshAdminTables();
            showAutoInfo("Booking Confirmed", "Booking status set to CONFIRMED for receipt " + ref + ".");
        });

        btnTerminate.addActionListener(e -> {
            int row = tableCounterBookings.getSelectedRow();
            if (row < 0) {
                return;
            }
            String ref = String.valueOf(modelCounterBookings.getValueAt(row, 0));

            syncFromDatabaseQuietly();
            Booking b = bookingDatabase.get(ref);
            if (b == null) {
                showAutoWarn("Not Found", "Receipt " + ref + " no longer exists.");
                refreshCounterTable();
                return;
            }

            Schedule sch = (b.getSchedule() != null) ? findScheduleById(b.getSchedule().getId()) : null;
            if (sch != null && sch.isDispatched()) {
                showAutoWarn("Cannot Terminate", "This trip has already been dispatched.");
                return;
            }

            boolean confirmed = showAutoConfirm(
                    "Terminate Booking",
                    "Terminate receipt " + ref + " and release seats " + b.getSelectedSeats() + "?\n"
                    + "Those seats will immediately become available again on the kiosk map.",
                    "Terminate Booking",
                    "Cancel"
            );
            if (!confirmed) {
                return;
            }

            if (sch != null && b.getSelectedSeats() != null) {
                for (Integer seatNum : b.getSelectedSeats()) {
                    sch.releaseSeat(seatNum);
                }
            }
            bookingDatabase.remove(ref);
            persistCurrentState();
            refreshAdminTables();
            renderScheduleCards();
            refreshWelcomeMetrics();

            showAutoInfo("Booking Terminated", "Receipt " + ref + " was terminated and its seats were released.");
        });

        leftCard.add(topBar, BorderLayout.NORTH);
        leftCard.add(listScroll, BorderLayout.CENTER);

        rightCard.add(lblDetailTitle, BorderLayout.NORTH);
        rightCard.add(receiptScroll, BorderLayout.CENTER);
        rightCard.add(actionRow, BorderLayout.SOUTH);

        panel.add(leftCard, BorderLayout.CENTER);
        panel.add(rightCard, BorderLayout.EAST);

        refreshCounterTable();
        return panel;
    }

    private void refreshCounterTable() {
        if (modelCounterBookings == null || tableCounterBookings == null) {
            return;
        }

        String query = "";
        if (txtCounterFilter != null) {
            String raw = txtCounterFilter.getText().trim().toLowerCase(Locale.ROOT);
            if (!raw.equals("filter ref, route, or status...")) {
                query = raw;
            }
        }

        String previouslySelectedRef = null;
        int selRow = tableCounterBookings.getSelectedRow();
        if (selRow >= 0 && selRow < modelCounterBookings.getRowCount()) {
            previouslySelectedRef = String.valueOf(modelCounterBookings.getValueAt(selRow, 0));
        }

        modelCounterBookings.setRowCount(0);
        int rowToSelect = -1;

        for (Booking b : bookingDatabase.values()) {
            String ref = b.getReferenceNo();
            String vanDest = (b.getSchedule() != null) ? b.getSchedule().getDestination() : "";
            String stop = (b.getDropOffStop() != null && !b.getDropOffStop().isBlank()) ? b.getDropOffStop() : vanDest;
            String routeStopDisplay = vanDest.isEmpty() ? stop : (vanDest + " → " + stop);
            String seats = b.getSelectedSeats().toString();
            String status = normalizeBookingStatusValue(b.getStatus());

            String hay = (ref + " " + vanDest + " " + stop + " " + seats + " " + status).toLowerCase(Locale.ROOT);
            if (!query.isEmpty() && !hay.contains(query)) {
                continue;
            }

            modelCounterBookings.addRow(new Object[]{ref, routeStopDisplay, seats, status});
            if (previouslySelectedRef != null && previouslySelectedRef.equals(ref)) {
                rowToSelect = modelCounterBookings.getRowCount() - 1;
            }
        }

        if (rowToSelect >= 0) {
            tableCounterBookings.setRowSelectionInterval(rowToSelect, rowToSelect);
        } else if (modelCounterBookings.getRowCount() > 0) {
            tableCounterBookings.setRowSelectionInterval(0, 0);
        } else if (txtCounterReceipt != null) {
            txtCounterReceipt.setText("No receipts or bookings match the current filter.");
        }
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
                + "Set or update the fare price for each drop-off stop in the database."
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
                showAutoWarn("Select a Stop", "Please click a stop row in the table first to edit its fare.");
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
        form.setOpaque(false);
        form.setBorder(new EmptyBorder(4, 4, 8, 8));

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

        form.add(lblStop);
        form.add(Box.createRigidArea(new Dimension(0, 4)));
        form.add(txtStopName);
        form.add(Box.createRigidArea(new Dimension(0, 10)));
        form.add(lblFare);
        form.add(Box.createRigidArea(new Dimension(0, 4)));
        form.add(txtFare);

        while (true) {
            boolean saved = showAutoPanelDialog(
                    isEdit ? ("Edit Stop Fare — " + existingStopName) : "Add New Stop Fare",
                    "TARIFF",
                    form,
                    "Save Fare"
            );
            if (!saved) {
                return;
            }

            String stopName = txtStopName.getText().trim();
            String fareStr = txtFare.getText().trim();

            if (stopName.isEmpty() || fareStr.isEmpty()) {
                showAutoWarn("Missing Details", "Please enter both the stop name and fare amount.");
                continue;
            }

            double fareVal;
            try {
                fareVal = Double.parseDouble(fareStr);
                if (Double.isNaN(fareVal) || Double.isInfinite(fareVal) || fareVal <= 0) {
                    showAutoWarn("Invalid Fare", "Fare amount must be greater than ₱0.00.");
                    continue;
                }
            } catch (NumberFormatException ex) {
                showAutoWarn("Invalid Fare", "Please enter a valid numeric price (e.g., 180 or 180.00).");
                continue;
            }

            syncFromDatabaseQuietly();
            stopFares.put(stopName, fareVal);

            for (Schedule s : schedules) {
                if (s.getDestination() != null && s.getDestination().equalsIgnoreCase(stopName)) {
                    s.setFare(fareVal);
                }
            }

            persistCurrentState();
            refreshAdminTables();
            renderScheduleCards();

            showAutoInfo(
                    "Stop Fare Saved",
                    "Stop: " + stopName + "\n"
                    + "Updated Fare: ₱" + String.format("%.2f", fareVal)
            );
            return;
        }
    }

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
                showAutoWarn("Select a Van", "Please select a van row in the table first to edit its details.");
                return;
            }
            String vanId = (String) modelVans.getValueAt(row, 0);
            syncFromDatabaseQuietly();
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
            showAutoWarn("No Drivers Available", "Please add a driver first before registering or editing a van.");
            return;
        }

        boolean isEdit = (existingVan != null);
        List<String> vanIds = new ArrayList<>();
        for (Van v : vans) {
            vanIds.add(v.getId());
        }
        String vanId = isEdit ? existingVan.getId() : nextSequentialId("VAN", vanIds);

        JPanel form = new JPanel();
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.setOpaque(false);
        form.setBorder(new EmptyBorder(4, 4, 8, 8));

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

        JLabel lblPlate = new JLabel("Plate Number *");
        lblPlate.setFont(VanGoTheme.font(12, Font.BOLD));
        lblPlate.setForeground(BRAND_NAVY);
        lblPlate.setAlignmentX(Component.LEFT_ALIGNMENT);

        JTextField txtPlate = createClarityTextField();
        txtPlate.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
        txtPlate.setAlignmentX(Component.LEFT_ALIGNMENT);
        if (isEdit) {
            txtPlate.setText(existingVan.getPlateNumber());
        }

        JLabel lblCap = new JLabel("Passenger Capacity *");
        lblCap.setFont(VanGoTheme.font(12, Font.BOLD));
        lblCap.setForeground(BRAND_NAVY);
        lblCap.setAlignmentX(Component.LEFT_ALIGNMENT);

        JTextField txtCap = createClarityTextField();
        if (isEdit) {
            txtCap.setText(String.valueOf(existingVan.getCapacity()));
        }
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
            for (int i = 0; i < cbDriver.getItemCount(); i++) {
                Driver item = cbDriver.getItemAt(i);
                if (item != null && item.getId().equalsIgnoreCase(existingVan.getDriver().getId())) {
                    cbDriver.setSelectedIndex(i);
                    break;
                }
            }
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

        while (true) {
            boolean saved = showAutoPanelDialog(
                    isEdit ? ("Edit Van — " + vanId) : "Register New Van",
                    "FLEET",
                    form,
                    isEdit ? "Update Van" : "Save Van"
            );
            if (!saved) {
                return;
            }

            String model = (String) cbModel.getSelectedItem();
            String plate = txtPlate.getText().trim().toUpperCase(Locale.ROOT);
            String capStr = txtCap.getText().trim();
            Driver selectedDriver = (Driver) cbDriver.getSelectedItem();

            if (model == null || plate.isEmpty() || capStr.isEmpty() || selectedDriver == null) {
                showAutoWarn("Required Details Missing", "Please complete Model, Plate Number, Capacity, and Assigned Driver.");
                continue;
            }

            Van duplicatePlateVan = findVanByPlate(plate);
            if (duplicatePlateVan != null && (!isEdit || !duplicatePlateVan.getId().equalsIgnoreCase(existingVan.getId()))) {
                showAutoWarn("Duplicate Plate Number", "A van with plate number '" + plate + "' is already registered.");
                continue;
            }

            int capacity;
            try {
                capacity = Integer.parseInt(capStr);
                if (capacity < 4 || capacity > 30) {
                    showAutoWarn("Invalid Capacity", "Please enter a valid van seating capacity between 4 and 30.");
                    continue;
                }
            } catch (NumberFormatException ex) {
                showAutoWarn("Invalid Capacity", "Capacity must be a whole number.");
                continue;
            }

            String bgImage = resolveLayoutImageForModel(model);
            syncFromDatabaseQuietly();
            Driver targetDrv = findDriverById(selectedDriver.getId());
            Driver resolvedDriver = (targetDrv != null) ? targetDrv : selectedDriver;

            if (isEdit) {
                Van target = findVanById(vanId);
                if (target != null) {
                    target.setModel(model);
                    target.setPlateNumber(plate);
                    target.setCapacity(capacity);
                    target.setDriver(resolvedDriver);
                    target.setLayoutImagePath(bgImage);
                }
            } else {
                Van newVan = new Van(vanId, model, plate, capacity, resolvedDriver, bgImage);
                vans.add(newVan);
            }

            persistCurrentState();
            refreshAdminTables();
            renderScheduleCards();
            if (loggedInDriver != null) {
                renderDriverDashboard();
            }

            showAutoInfo(
                    isEdit ? "Van Updated" : "Van Registered",
                    "Van ID: " + vanId + "\n"
                    + "Model: " + model + "\n"
                    + "Plate Number: " + plate + "\n"
                    + "Capacity: " + capacity + " seats\n"
                    + "Assigned Driver: " + resolvedDriver.getName()
            );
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
                showAutoWarn("Select a Driver", "Please select a driver row in the table first to edit their info.");
                return;
            }
            String drvId = (String) modelDrivers.getValueAt(row, 0);
            syncFromDatabaseQuietly();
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
        List<String> drvIds = new ArrayList<>();
        for (Driver d : drivers) {
            drvIds.add(d.getId());
        }
        String drvId = isEdit ? existingDriver.getId() : nextSequentialId("DRV", drvIds);

        JPanel form = new JPanel();
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.setOpaque(false);
        form.setBorder(new EmptyBorder(4, 4, 8, 8));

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

        JLabel lblLicense = new JLabel("Driver's License Number *");
        lblLicense.setFont(VanGoTheme.font(12, Font.BOLD));
        lblLicense.setForeground(BRAND_NAVY);
        lblLicense.setAlignmentX(Component.LEFT_ALIGNMENT);

        JTextField txtLicense = createClarityTextField();
        txtLicense.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
        txtLicense.setAlignmentX(Component.LEFT_ALIGNMENT);
        if (isEdit) {
            txtLicense.setText(existingDriver.getLicenseNo());
        }

        JLabel lblPhone = new JLabel("Mobile Contact Number *");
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

        while (true) {
            boolean saved = showAutoPanelDialog(
                    isEdit ? ("Edit Driver — " + drvId) : "Add New Driver",
                    "DRIVER",
                    form,
                    isEdit ? "Update Driver" : "Save Driver"
            );
            if (!saved) {
                return;
            }

            String fullName = txtName.getText().trim();
            String licenseNo = txtLicense.getText().trim().toUpperCase(Locale.ROOT);
            String phone = txtPhone.getText().trim();

            if (fullName.isEmpty() || licenseNo.isEmpty() || phone.isEmpty()) {
                showAutoWarn("Required Details Missing", "Please fill in Full Name, License Number, and Contact Number.");
                continue;
            }

            boolean duplicateLicense = drivers.stream()
                    .anyMatch(d -> d.getLicenseNo() != null && d.getLicenseNo().equalsIgnoreCase(licenseNo)
                            && (!isEdit || !d.getId().equalsIgnoreCase(existingDriver.getId())));
            if (duplicateLicense) {
                showAutoWarn("Duplicate License", "A driver with license number '" + licenseNo + "' already exists.");
                continue;
            }

            syncFromDatabaseQuietly();
            if (isEdit) {
                Driver target = findDriverById(drvId);
                if (target != null) {
                    target.setName(fullName);
                    target.setLicenseNo(licenseNo);
                    target.setPhone(phone);
                }
            } else {
                Driver newDriver = new Driver(drvId, fullName, licenseNo, phone);
                drivers.add(newDriver);
            }

            persistCurrentState();
            refreshAdminTables();
            refreshDriverLoginDropdown();
            renderScheduleCards();
            if (loggedInDriver != null) {
                renderDriverDashboard();
            }

            showAutoInfo(
                    isEdit ? "Driver Updated" : "Driver Added",
                    "Driver ID: " + drvId + "\n"
                    + "Full Name: " + fullName + "\n"
                    + "License Number: " + licenseNo + "\n"
                    + "Contact: " + phone
            );
            return;
        }
    }

    // ==================== DRIVER CONSOLE ====================

    private JPanel buildDriverDashboardView() {
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(BG_CANVAS);
        root.add(createStatusHeader("Driver Console", "Queue Lineup & Trip Status", false), BorderLayout.NORTH);

        JPanel content = new JPanel(new BorderLayout(16, 14));
        content.setBorder(new EmptyBorder(16, 22, 12, 22));
        content.setOpaque(false);

        JPanel driverCard = createClarityCard();
        driverCard.setLayout(new BorderLayout(12, 12));

        JPanel infoGroup = new JPanel();
        infoGroup.setLayout(new BoxLayout(infoGroup, BoxLayout.Y_AXIS));
        infoGroup.setOpaque(false);

        lblDriverVanName = new JLabel("Assigned Vehicle: -");
        lblDriverVanName.setFont(VanGoTheme.font(20, Font.BOLD));
        lblDriverVanName.setForeground(BRAND_NAVY);

        lblDriverPlate = new JLabel("Plate Number: - | License: -");
        lblDriverPlate.setFont(VanGoTheme.body());
        lblDriverPlate.setForeground(TEXT_MUTED);

        lblDriverQueueStatus = new JLabel("Queue Status: Not lined up yet");
        lblDriverQueueStatus.setFont(VanGoTheme.font(12, Font.BOLD));
        lblDriverQueueStatus.setForeground(SEMANTIC_GO);

        infoGroup.add(lblDriverVanName);
        infoGroup.add(Box.createRigidArea(new Dimension(0, 3)));
        infoGroup.add(lblDriverPlate);
        infoGroup.add(Box.createRigidArea(new Dimension(0, 5)));
        infoGroup.add(lblDriverQueueStatus);

        JPanel queueActionBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 4));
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
        btnJoinQueue.setPreferredSize(new Dimension(185, 40));
        btnJoinQueue.addActionListener(e -> handleDriverJoinQueue());

        queueActionBar.add(lblDestPick);
        queueActionBar.add(cbDriverQueueDest);
        queueActionBar.add(btnJoinQueue);

        driverCard.add(infoGroup, BorderLayout.NORTH);
        driverCard.add(queueActionBar, BorderLayout.SOUTH);

        JPanel splitCenter = new JPanel(new GridLayout(1, 2, 16, 0));
        splitCenter.setOpaque(false);

        driverTripsContainer = new JPanel();
        driverTripsContainer.setLayout(new BoxLayout(driverTripsContainer, BoxLayout.Y_AXIS));
        driverTripsContainer.setOpaque(false);
        driverTripsContainer.setBorder(new EmptyBorder(0, 0, 0, 4));

        JScrollPane scrollTrips = new JScrollPane(driverTripsContainer);
        scrollTrips.setBorder(null);
        scrollTrips.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scrollTrips.getViewport().setBackground(BG_CANVAS);
        scrollTrips.getVerticalScrollBar().setUnitIncrement(14);

        JPanel routeQueueCard = createClarityCard();
        routeQueueCard.setLayout(new BorderLayout(0, 10));

        lblRouteQueueHeader = new JLabel("Route Queue");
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

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        footer.setOpaque(false);
        ClarityButton btnSwitchDriver = new ClarityButton("← Switch Driver", CARD_SURFACE, BRAND_NAVY, BORDER_NEUTRAL, 13);
        btnSwitchDriver.setPreferredSize(new Dimension(165, 40));
        btnSwitchDriver.addActionListener(e -> openRoleLogin(PortalMode.DRIVER));

        ClarityButton btnLanding = new ClarityButton("Portal Landing", CARD_SURFACE, BRAND_NAVY, BORDER_NEUTRAL, 13);
        btnLanding.setPreferredSize(new Dimension(150, 40));
        btnLanding.addActionListener(e -> {
            loggedInDriver = null;
            cardLayout.show(mainContainer, "PORTAL_LANDING");
        });

        footer.add(btnSwitchDriver);
        footer.add(btnLanding);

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
                        && s.getDestination() != null
                        && s.getDestination().equalsIgnoreCase(dest)
                        && s.getVan() != null
                        && s.getVan().getId() != null
                        && s.getVan().getId().equalsIgnoreCase(v.getId())) {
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
                safeVanModel(v),
                safeVanPlate(v),
                safeDriverName(v),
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
        syncFromDatabaseQuietly();
        Driver currentDrv = findDriverById(loggedInDriver.getId());
        if (currentDrv != null) {
            loggedInDriver = currentDrv;
        }
        Van assignedVan = getVanForDriver(loggedInDriver);
        if (assignedVan == null) {
            showAutoWarn("No Vehicle Assigned", "No van is currently linked to your driver profile. Ask Admin to assign a van in Fleet.");
            return;
        }

        String dest = (String) cbDriverQueueDest.getSelectedItem();
        if (dest == null) {
            return;
        }

        String today = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE);
        driverQueue.enqueueIfAbsent(dest, assignedVan);
        setQueueDate(dest, assignedVan, getQueueDate(dest, assignedVan).isBlank() ? today : getQueueDate(dest, assignedVan));

        int pos = driverQueue.positionOf(dest, assignedVan);
        int totalInQueue = driverQueue.size(dest);

        Schedule existing = null;
        for (Schedule s : schedules) {
            if (!s.isDispatched()
                    && s.getVan() != null
                    && s.getVan().getId() != null
                    && s.getVan().getId().equalsIgnoreCase(assignedVan.getId())
                    && s.getDestination() != null
                    && s.getDestination().equalsIgnoreCase(dest)) {
                existing = s;
                break;
            }
        }

        if (existing == null) {
            List<String> schIds = new ArrayList<>();
            for (Schedule s : schedules) {
                schIds.add(s.getId());
            }
            String newId = nextSequentialId("SCH", schIds);
            double fare = getFareForStop(dest);
            Schedule newTrip = new Schedule(newId, dest, FILL_AND_DEPART_MODE, fare, assignedVan);
            schedules.add(newTrip);
            persistCurrentState();

            String boardingNote = (pos == 1)
                    ? "You are #1 in line — your van is now boarding passengers."
                    : "You are #" + pos + " in line — boarding starts automatically once vans ahead depart.";

            showAutoInfo(
                    "Added to " + dest + " Queue",
                    "Queue Position: #" + pos + " of " + totalInQueue + "\n"
                    + "Queue Date: " + getQueueDate(dest, assignedVan) + "\n"
                    + "Trip ID: " + newId + "\n\n"
                    + boardingNote
            );
        } else {
            persistCurrentState();
            showAutoInfo(
                    "Already in Queue",
                    "You are already lined up on the " + dest + " route.\n"
                    + "Queue Position: #" + pos + " of " + totalInQueue + "\n"
                    + "Trip ID: " + existing.getId()
            );
        }

        refreshAdminTables();
        renderScheduleCards();
        refreshWelcomeMetrics();
        renderDriverDashboard();
    }

    private Van getVanForDriver(Driver driver) {
        if (driver == null || driver.getId() == null) {
            return null;
        }
        for (Van v : vans) {
            if (v.getDriver() != null && v.getDriver().getId() != null
                    && v.getDriver().getId().equalsIgnoreCase(driver.getId())) {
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
            lblDriverVanName.setText(loggedInDriver.getName() + " — " + safeVanModel(assignedVan));
            lblDriverPlate.setText("Plate: " + safeVanPlate(assignedVan) + "  |  License: " + loggedInDriver.getLicenseNo());

            List<String> activeQueues = new ArrayList<>();
            for (Map.Entry<String, Deque<Van>> entry : driverQueue.getAllQueues().entrySet()) {
                int pos = driverQueue.positionOf(entry.getKey(), assignedVan);
                if (pos > 0) {
                    activeQueues.add(entry.getKey() + " (#" + pos + " of " + entry.getValue().size() + ")");
                }
            }
            if (activeQueues.isEmpty()) {
                lblDriverQueueStatus.setText("Status: Not lined up yet — pick a destination below to join");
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
            if (assignedVan != null && s.getVan() != null && s.getVan().getId() != null
                    && s.getVan().getId().equalsIgnoreCase(assignedVan.getId())) {
                tripCount++;
                int qPos = driverQueue.positionOf(s.getDestination(), assignedVan);
                boolean isLeader = (qPos == 1);
                int booked = s.getBookedCount();
                int cap = s.getCapacity();
                int minEarlySeats = (int) Math.ceil(cap * MIN_EARLY_LOAD_RATIO);

                JPanel card = VanGoModernUI.createRoundedCard(
                        16, 16,
                        CARD_SURFACE,
                        isLeader && !s.isDispatched() ? BRAND_ORANGE : BORDER_NEUTRAL,
                        isLeader && !s.isDispatched() ? 2 : 1
                );
                card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
                card.setAlignmentX(Component.LEFT_ALIGNMENT);

                String posBadge = (qPos > 0) ? ("  |  Queue #" + qPos) : "";
                String stateBadge = s.isDispatched() ? "  [DISPATCHED]"
                        : (s.isFull() ? "  [FULL · READY]"
                        : (isLeader ? "  [#1 BOARDING]" : "  [STANDBY]"));

                JLabel lblTripId = new JLabel(s.getDestination() + " (" + s.getId() + ")" + posBadge + stateBadge);
                lblTripId.setFont(VanGoTheme.font(14, Font.BOLD));
                lblTripId.setForeground(s.isDispatched() ? TEXT_MUTED : BRAND_NAVY);
                lblTripId.setAlignmentX(Component.LEFT_ALIGNMENT);

                JLabel lblLoadInfo = new JLabel("Date: " + getQueueDate(s.getDestination(), assignedVan)
                        + "  |  Seats Filled: " + booked + " / " + cap + " (Min early depart: " + minEarlySeats + ")");
                lblLoadInfo.setFont(VanGoTheme.font(12, Font.PLAIN));
                lblLoadInfo.setForeground(TEXT_MUTED);
                lblLoadInfo.setAlignmentX(Component.LEFT_ALIGNMENT);

                JPanel routeRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
                routeRow.setOpaque(false);
                routeRow.setAlignmentX(Component.LEFT_ALIGNMENT);

                JLabel lblRoad = new JLabel("Route:");
                lblRoad.setFont(VanGoTheme.font(12, Font.BOLD));
                lblRoad.setForeground(TEXT_MUTED);

                List<String> routeOptions = RouteCorridor.getRouteOptionsForDriver(s.getDestination());
                JComboBox<String> cbRoads = new JComboBox<>(routeOptions.toArray(new String[0]));
                VanGoModernUI.styleComboBox(cbRoads);
                cbRoads.setPreferredSize(new Dimension(205, 34));
                cbRoads.setSelectedItem(routeOptions.get(0));
                cbRoads.setEnabled(!s.isDispatched());

                JLabel lblSaved = new JLabel("<html><div style='width:360px; color:#15803D; font-size:11px; font-weight:bold;'>"
                        + "Corridor: " + RouteCorridor.breadcrumb(s.getChosenRoute()) + "</div></html>");
                lblSaved.setAlignmentX(Component.LEFT_ALIGNMENT);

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
                    persistCurrentState();
                    lblSaved.setText("<html><div style='width:360px; color:#15803D; font-size:11px; font-weight:bold;'>"
                            + "Corridor: " + RouteCorridor.breadcrumb(chosen) + "</div></html>");
                    renderScheduleCards();
                });

                routeRow.add(lblRoad);
                routeRow.add(cbRoads);

                JPanel btnRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
                btnRow.setOpaque(false);
                btnRow.setAlignmentX(Component.LEFT_ALIGNMENT);

                ClarityButton btnViewQueue = new ClarityButton("Queue", BRAND_NAVY, Color.WHITE, BRAND_NAVY, 11);
                btnViewQueue.setPreferredSize(new Dimension(76, 34));
                btnViewQueue.addActionListener(e -> {
                    cbDriverQueueDest.setSelectedItem(s.getDestination());
                    refreshDriverRouteQueueTable();
                });

                ClarityButton btnEarlyDepart = new ClarityButton(
                        s.isDispatched() ? "Dispatched" : (s.getDriverDepartureRequested() ? "Requested" : "Early Depart"),
                        SEMANTIC_AMBER, Color.WHITE, SEMANTIC_AMBER, 11);
                btnEarlyDepart.setPreferredSize(new Dimension(118, 34));
                btnEarlyDepart.setEnabled(!s.isDispatched() && !s.getDriverDepartureRequested() && isLeader);
                btnEarlyDepart.addActionListener(e -> {
                    syncFromDatabaseQuietly();
                    Schedule fresh = findScheduleById(s.getId());
                    if (fresh == null || fresh.isDispatched()) {
                        renderDriverDashboard();
                        return;
                    }
                    if (fresh.getBookedCount() < minEarlySeats) {
                        showAutoWarn(
                                "Minimum Load Not Reached",
                                "Current Load: " + fresh.getBookedCount() + " / " + cap + " passengers.\n"
                                + "At least " + minEarlySeats + " passengers (70% load) are required before requesting early departure."
                        );
                        return;
                    }
                    fresh.setDriverDepartureRequested(true);
                    persistCurrentState();
                    refreshAdminTables();
                    renderDriverDashboard();
                    showAutoInfo(
                            "Early Departure Requested",
                            "Request sent to Admin (" + fresh.getBookedCount() + "/" + cap + " passengers onboard)."
                    );
                });

                btnRow.add(btnViewQueue);
                btnRow.add(btnEarlyDepart);

                card.add(lblTripId);
                card.add(Box.createRigidArea(new Dimension(0, 3)));
                card.add(lblLoadInfo);
                card.add(Box.createRigidArea(new Dimension(0, 8)));
                card.add(routeRow);
                card.add(Box.createRigidArea(new Dimension(0, 8)));
                card.add(btnRow);
                card.add(Box.createRigidArea(new Dimension(0, 6)));
                card.add(lblSaved);
                card.setMaximumSize(new Dimension(Integer.MAX_VALUE, card.getPreferredSize().height));

                driverTripsContainer.add(card);
                driverTripsContainer.add(Box.createRigidArea(new Dimension(0, 10)));
            }
        }

        if (tripCount == 0) {
            JPanel emptyCard = createClarityCard();
            emptyCard.setLayout(new BorderLayout());
            JLabel lblEmpty = new JLabel("No active trips yet. Pick a destination above and click '+ Join Route Queue'.");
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
            showAutoInfo(
                    "Direct Route",
                    "This route is a direct corridor (" + RouteCorridor.breadcrumb(canonical) + ") with no intermediate stops."
            );
            return canonical;
        }

        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setOpaque(false);
        panel.setBorder(new EmptyBorder(4, 4, 8, 8));

        JLabel intro = new JLabel("Select intermediate stops between Ormoc City and " + destination + ":");
        intro.setFont(VanGoTheme.font(13, Font.PLAIN));
        intro.setForeground(TEXT_MUTED);
        intro.setAlignmentX(Component.LEFT_ALIGNMENT);
        panel.add(intro);
        panel.add(Box.createRigidArea(new Dimension(0, 10)));

        List<JCheckBox> boxes = new ArrayList<>();
        for (int i = 1; i < canonical.size() - 1; i++) {
            String stop = canonical.get(i);
            JCheckBox cb = new JCheckBox(stop, currentRoute != null && currentRoute.contains(stop));
            cb.setOpaque(false);
            cb.setFont(VanGoTheme.font(13, Font.BOLD));
            cb.setForeground(BRAND_NAVY);
            cb.setAlignmentX(Component.LEFT_ALIGNMENT);
            boxes.add(cb);
            panel.add(cb);
            panel.add(Box.createRigidArea(new Dimension(0, 4)));
        }

        boolean ok = showAutoPanelDialog("Customize Route Stops", "ROUTE", panel, "Apply Route");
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
            if (s.getId() != null && s.getId().equalsIgnoreCase(id.trim())) {
                return s;
            }
        }
        return null;
    }

    private void refreshAdminTablesPreservingSelection() {
        refreshAdminTables();
    }

    private void refreshAdminTables() {
        if (modelSchedules != null) {
            modelSchedules.setRowCount(0);
            for (Schedule s : schedules) {
                int qPos = driverQueue.positionOf(s.getDestination(), s.getVan());
                double stopPrice = getFareForStop(s.getDestination());
                s.setFare(stopPrice);
                modelSchedules.addRow(new Object[]{
                    s.getId(), s.getDestination(),
                    qPos > 0 ? ("#" + qPos) : "Dispatched",
                    getQueueDate(s.getDestination(), s.getVan()),
                    s.getDepartureTime(), "₱" + String.format("%.2f", stopPrice),
                    safeVanModel(s.getVan()) + " [" + safeVanPlate(s.getVan()) + "]", safeDriverName(s.getVan())
                });
            }
        }

        if (modelStopFares != null) {
            modelStopFares.setRowCount(0);
            for (Map.Entry<String, Double> entry : stopFares.entrySet()) {
                double val = entry.getValue() != null ? entry.getValue() : 0.0;
                modelStopFares.addRow(new Object[]{
                    "Ormoc City",
                    entry.getKey(),
                    "₱" + String.format("%.2f", val)
                });
            }
        }

        if (modelVans != null) {
            modelVans.setRowCount(0);
            for (Van v : vans) {
                modelVans.addRow(new Object[]{v.getId(), safeVanModel(v), safeVanPlate(v), v.getCapacity(), safeDriverName(v)});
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
                                && s.getDestination() != null
                                && s.getDestination().equalsIgnoreCase(dest)
                                && s.getVan() != null
                                && s.getVan().getId() != null
                                && s.getVan().getId().equalsIgnoreCase(v.getId())) {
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
                        safeVanModel(v),
                        safeVanPlate(v),
                        safeDriverName(v),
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
                    safeVanModel(s.getVan()) + " (" + safeVanPlate(s.getVan()) + ")",
                    safeDriverName(s.getVan()), status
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
                    safeVanModel(s.getVan()) + " (" + safeVanPlate(s.getVan()) + ")",
                    safeDriverName(s.getVan()),
                    s.getDispatchedAt(),
                    RouteCorridor.breadcrumb(s.getChosenRoute())
                });
            }
        }

        refreshCounterTable();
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
            return (van != null) ? van.getCapacity() : 0;
        }

        public int getBookedCount() {
            return bookedSeats.size();
        }

        public boolean isFull() {
            return van != null && bookedSeats.size() >= van.getCapacity();
        }

        public boolean isSeatBooked(int seatNum) {
            return bookedSeats.contains(seatNum);
        }

        public void bookSeat(int seatNum) {
            bookedSeats.add(seatNum);
        }

        public void releaseSeat(int seatNum) {
            bookedSeats.remove(seatNum);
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
        private final String dropOffStop;
        private final double unitFare;
        private final double totalAmount;
        private String status = "UNCONFIRMED";

        public Booking(String referenceNo, Schedule schedule, List<Integer> selectedSeats,
                       String passengerName, String passengerContact, double totalAmount) {
            this(
                    referenceNo,
                    schedule,
                    selectedSeats,
                    passengerName,
                    passengerContact,
                    (schedule != null) ? schedule.getDestination() : "",
                    (selectedSeats != null && !selectedSeats.isEmpty()) ? (totalAmount / selectedSeats.size()) : 0.0,
                    totalAmount
            );
        }

        public Booking(String referenceNo, Schedule schedule, List<Integer> selectedSeats,
                       String passengerName, String passengerContact, String dropOffStop,
                       double unitFare, double totalAmount) {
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

        private String normKey(String destination) {
            return (destination == null) ? "" : destination.trim().toUpperCase(Locale.ROOT);
        }

        public void enqueueIfAbsent(String destination, Van van) {
            if (destination == null || destination.isBlank() || van == null || van.getId() == null) {
                return;
            }
            String key = normKey(destination);
            Deque<Van> q = queues.computeIfAbsent(key, k -> new ArrayDeque<>());
            for (Van existing : q) {
                if (existing.getId() != null && existing.getId().equalsIgnoreCase(van.getId())) {
                    return;
                }
            }
            q.addLast(van);
        }

        public Van peek(String destination) {
            Deque<Van> q = queues.get(normKey(destination));
            return (q == null || q.isEmpty()) ? null : q.peekFirst();
        }

        public Van dequeue(String destination) {
            Deque<Van> q = queues.get(normKey(destination));
            return (q == null || q.isEmpty()) ? null : q.pollFirst();
        }

        public void removeVan(String destination, Van van) {
            if (van == null || van.getId() == null) {
                return;
            }
            Deque<Van> q = queues.get(normKey(destination));
            if (q == null) {
                return;
            }
            q.removeIf(v -> v.getId() != null && v.getId().equalsIgnoreCase(van.getId()));
        }

        public int positionOf(String destination, Van van) {
            if (van == null || van.getId() == null) {
                return -1;
            }
            Deque<Van> q = queues.get(normKey(destination));
            if (q == null) {
                return -1;
            }
            int idx = 1;
            for (Van v : q) {
                if (v.getId() != null && v.getId().equalsIgnoreCase(van.getId())) {
                    return idx;
                }
                idx++;
            }
            return -1;
        }

        public int size(String destination) {
            Deque<Van> q = queues.get(normKey(destination));
            return (q == null) ? 0 : q.size();
        }

        public List<Van> getQueue(String destination) {
            Deque<Van> q = queues.get(normKey(destination));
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
            new VanGoKiosk(PortalMode.PASSENGER).setVisible(true);
        });
    }
}