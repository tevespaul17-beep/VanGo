import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

public class SeatMapPanel extends JPanel {

    public interface Callbacks {
        void onBackToRoutes();
        void onNextInQueue();
        void onProceedToSummary(List<Integer> selectedSeats);
        String formatVanLabel(VanGoKiosk.Van van);
        int getQueuePosition(VanGoKiosk.Schedule schedule);
        String getNextQueueLabel(VanGoKiosk.Schedule schedule);
        boolean hasNextInQueue(VanGoKiosk.Schedule schedule);
        double getUnitFare(VanGoKiosk.Schedule schedule, String dropOffStop);
    }

    private final Callbacks callbacks;
    private final VanBackgroundPanel vanCanvas = new VanBackgroundPanel();

    private VanGoKiosk.Schedule schedule;
    private String dropOffStop = "";
    private double unitFare = 0.0;
    private int targetPassengers = 1;

    private JLabel lblVanHeader;
    private JLabel lblPassengerCount;
    private JLabel lblSeatsLeft;
    private JLabel lblSelectedSeats;
    private JLabel lblTotalFare;
    private ClarityButton btnNextInQueue;

    public SeatMapPanel(Callbacks callbacks) {
        this.callbacks = callbacks;
        setLayout(new BorderLayout(0, 14));
        setBorder(new EmptyBorder(15, 30, 15, 30));
        setOpaque(false);

        JPanel seatCard = VanGoModernUI.createRoundedCard(20, 22);
        seatCard.setLayout(new BorderLayout(0, 12));

        JPanel topStack = new JPanel();
        topStack.setLayout(new BoxLayout(topStack, BoxLayout.Y_AXIS));
        topStack.setOpaque(false);
        topStack.add(buildLegendBar());
        topStack.add(Box.createRigidArea(new Dimension(0, 10)));
        topStack.add(buildPassengerBar());

        JPanel canvasCenter = new JPanel(new GridBagLayout());
        canvasCenter.setOpaque(false);
        canvasCenter.add(vanCanvas);

        JScrollPane scroll = new JScrollPane(canvasCenter);
        scroll.setBorder(null);
        scroll.getViewport().setBackground(VanGoTheme.SURFACE);

        seatCard.add(topStack, BorderLayout.NORTH);
        seatCard.add(scroll, BorderLayout.CENTER);

        add(seatCard, BorderLayout.CENTER);
        add(buildFooterBar(), BorderLayout.SOUTH);
    }

    private JPanel buildLegendBar() {
        JPanel legend = new JPanel(new FlowLayout(FlowLayout.CENTER, 18, 0));
        legend.setOpaque(false);
        legend.add(chip("Available", VanGoTheme.SEAT_AVAILABLE, VanGoTheme.NAVY));
        legend.add(chip("Selected", VanGoTheme.ORANGE, Color.WHITE));
        legend.add(chip("Booked", VanGoTheme.DANGER, Color.WHITE));
        legend.add(chip("Jump Seat", VanGoTheme.SEAT_JUMP, VanGoTheme.NAVY));
        return legend;
    }

    private JPanel buildPassengerBar() {
        JPanel bar = VanGoModernUI.createRoundedCard(12, 10, VanGoTheme.SURFACE_ALT, VanGoTheme.BORDER, 1);
        bar.setLayout(new BorderLayout(12, 0));

        lblVanHeader = new JLabel("BOARDING #1 • - • 0 seat(s) left");
        lblVanHeader.setFont(VanGoTheme.font(13, Font.BOLD));
        lblVanHeader.setForeground(VanGoTheme.NAVY);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.setOpaque(false);

        JLabel lblPass = new JLabel("Passengers:");
        lblPass.setFont(VanGoTheme.font(13, Font.BOLD));
        lblPass.setForeground(VanGoTheme.NAVY);

        ClarityButton btnMinus = new ClarityButton("-", VanGoTheme.SURFACE, VanGoTheme.NAVY, VanGoTheme.BORDER, 14);
        btnMinus.setPreferredSize(new Dimension(36, 36));
        btnMinus.setBorder(new EmptyBorder(0, 0, 0, 0));

        lblPassengerCount = new JLabel("1", SwingConstants.CENTER);
        lblPassengerCount.setFont(VanGoTheme.font(15, Font.BOLD));
        lblPassengerCount.setForeground(VanGoTheme.ORANGE);
        lblPassengerCount.setPreferredSize(new Dimension(28, 36));

        ClarityButton btnAdd = new ClarityButton("+ Add Passenger", VanGoTheme.NAVY, Color.WHITE, VanGoTheme.NAVY, 13);
        btnAdd.setPreferredSize(new Dimension(150, 36));

        lblSeatsLeft = new JLabel("(0 seat(s) left on this van)");
        lblSeatsLeft.setFont(VanGoTheme.font(12, Font.PLAIN));
        lblSeatsLeft.setForeground(VanGoTheme.TEXT_SECOND);

        btnMinus.addActionListener(e -> {
            if (targetPassengers > 1) {
                targetPassengers--;
                List<Integer> selected = collectSelectedSeats();
                while (selected.size() > targetPassengers) {
                    selected.remove(selected.size() - 1);
                }
                applySelectedSeatNumbers(selected);
                refreshPassengerHeader();
                refreshFooterSummary();
            }
        });

        btnAdd.addActionListener(e -> {
            int free = countAvailableSeats();
            List<Integer> selected = collectSelectedSeats();
            if (selected.size() >= free) {
                KioskDialogs.warn(this, "No More Seats", "All available seats on this van are already selected.");
                return;
            }
            targetPassengers = Math.min(free, Math.max(targetPassengers, selected.size()) + 1);
            autoSelectUpToTarget(selected);
            applySelectedSeatNumbers(selected);
            refreshPassengerHeader();
            refreshFooterSummary();
        });

        right.add(lblPass);
        right.add(btnMinus);
        right.add(lblPassengerCount);
        right.add(btnAdd);
        right.add(lblSeatsLeft);

        bar.add(lblVanHeader, BorderLayout.WEST);
        bar.add(right, BorderLayout.EAST);
        return bar;
    }

    private JPanel buildFooterBar() {
        JPanel footer = VanGoModernUI.createRoundedCard(20, 22);
        footer.setLayout(new BorderLayout(12, 0));

        JPanel summary = new JPanel();
        summary.setLayout(new BoxLayout(summary, BoxLayout.Y_AXIS));
        summary.setOpaque(false);

        lblSelectedSeats = new JLabel("Selected Seats: None");
        lblSelectedSeats.setFont(VanGoTheme.font(13, Font.BOLD));
        lblSelectedSeats.setForeground(VanGoTheme.TEXT_SECOND);

        lblTotalFare = new JLabel("Total Price: P0.00");
        lblTotalFare.setFont(VanGoTheme.h2());
        lblTotalFare.setForeground(VanGoTheme.NAVY);

        summary.add(lblSelectedSeats);
        summary.add(Box.createRigidArea(new Dimension(0, 4)));
        summary.add(lblTotalFare);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        buttons.setOpaque(false);

        ClarityButton btnBack = new ClarityButton("<- Go Back", VanGoTheme.SURFACE, VanGoTheme.NAVY, VanGoTheme.BORDER, 14);
        btnBack.setPreferredSize(new Dimension(135, 48));
        btnBack.addActionListener(e -> callbacks.onBackToRoutes());

        btnNextInQueue = new ClarityButton("No Next Van in Queue", VanGoTheme.TEXT_SECOND, Color.WHITE, VanGoTheme.BORDER, 13);
        btnNextInQueue.setPreferredSize(new Dimension(215, 48));
        btnNextInQueue.setEnabled(false);
        btnNextInQueue.addActionListener(e -> callbacks.onNextInQueue());

        ClarityButton btnProceed = new ClarityButton("Proceed to Confirm  ->", VanGoTheme.ORANGE, Color.WHITE, VanGoTheme.ORANGE, 14);
        btnProceed.setPreferredSize(new Dimension(205, 48));
        btnProceed.addActionListener(e -> {
            List<Integer> chosen = collectSelectedSeats();
            if (chosen.isEmpty()) {
                KioskDialogs.warn(this, "Seat Selection Required", "Please select at least one seat on the van diagram before continuing.");
                return;
            }
            callbacks.onProceedToSummary(chosen);
        });

        buttons.add(btnBack);
        buttons.add(btnNextInQueue);
        buttons.add(btnProceed);

        footer.add(summary, BorderLayout.CENTER);
        footer.add(buttons, BorderLayout.EAST);
        return footer;
    }

    public void loadSchedule(VanGoKiosk.Schedule sch, String stop, double fare) {
        this.schedule = sch;
        this.dropOffStop = stop != null ? stop : "";
        this.unitFare = fare > 0 ? fare : callbacks.getUnitFare(sch, stop);
        this.targetPassengers = 1;

        vanCanvas.removeAll();
        if (sch == null || sch.getVan() == null) {
            refreshPassengerHeader();
            refreshNextQueueButton();
            refreshFooterSummary();
            vanCanvas.revalidate();
            vanCanvas.repaint();
            return;
        }

        VanGoKiosk.Van van = sch.getVan();
        String modelUpper = van.getModel() != null ? van.getModel().toUpperCase(Locale.ROOT) : "NISSAN NV350";
        vanCanvas.setVanModel(modelUpper);

        List<VanBackgroundPanel.SeatSlot> slots = VanBackgroundPanel.getSeatSlotsForModel(modelUpper, van.getCapacity());
        VanBackgroundPanel.SeatSlot seatOne = null;
        for (VanBackgroundPanel.SeatSlot slot : slots) {
            if (slot.seatNumber == 1) {
                seatOne = slot;
                break;
            }
        }
        double driverCy = (seatOne != null) ? Math.max(0.24, seatOne.cy - 0.190) : 0.305;
        double driverCx = (seatOne != null) ? seatOne.cx : 0.788;

        DriverSeatOverlay driverSeat = new DriverSeatOverlay();
        vanCanvas.setChildRelativeBounds(driverSeat, driverCx, driverCy, 0.136, 0.182);
        vanCanvas.add(driverSeat);

        for (VanBackgroundPanel.SeatSlot slot : slots) {
            if (slot.seatNumber < 1 || slot.seatNumber > van.getCapacity()) continue;
            boolean booked = sch.isSeatBooked(slot.seatNumber);
            AnimatedSeatButton btn = new AnimatedSeatButton(slot.seatNumber, slot.isJump, slot.isFrontSeat, booked, () -> {
                targetPassengers = Math.max(1, collectSelectedSeats().size());
                refreshPassengerHeader();
                refreshFooterSummary();
            });
            vanCanvas.setChildRelativeBounds(btn, slot.cx, slot.cy, slot.w, slot.h);
            vanCanvas.add(btn);
        }

        vanCanvas.repositionChildren();
        vanCanvas.revalidate();
        vanCanvas.repaint();

        refreshPassengerHeader();
        refreshNextQueueButton();
        refreshFooterSummary();
    }

    private int countAvailableSeats() {
        if (schedule == null || schedule.getVan() == null) return 0;
        int free = 0;
        for (int i = 1; i <= schedule.getVan().getCapacity(); i++) {
            if (!schedule.isSeatBooked(i)) free++;
        }
        return free;
    }

    private List<Integer> collectSelectedSeats() {
        List<Integer> ids = new java.util.ArrayList<>();
        for (Component comp : vanCanvas.getComponents()) {
            if (comp instanceof AnimatedSeatButton btn && btn.isSelected()) {
                ids.add(btn.getSeatNumber());
            }
        }
        Collections.sort(ids);
        return ids;
    }

    private void autoSelectUpToTarget(List<Integer> current) {
        if (schedule == null || schedule.getVan() == null) return;
        for (int seat = 1; seat <= schedule.getVan().getCapacity() && current.size() < targetPassengers; seat++) {
            if (!schedule.isSeatBooked(seat) && !current.contains(seat)) {
                current.add(seat);
            }
        }
        Collections.sort(current);
    }

    private void applySelectedSeatNumbers(List<Integer> desiredSeats) {
        for (Component comp : vanCanvas.getComponents()) {
            if (comp instanceof AnimatedSeatButton btn) {
                boolean shouldSelect = desiredSeats.contains(btn.getSeatNumber());
                if (btn.isSelected() != shouldSelect) {
                    btn.doClick();
                }
            }
        }
    }

    private void refreshPassengerHeader() {
        if (schedule == null || schedule.getVan() == null) {
            lblVanHeader.setText("BOARDING #1 • - • 0 seat(s) left");
            lblPassengerCount.setText("1");
            lblSeatsLeft.setText("(0 seat(s) left on this van)");
            return;
        }
        VanGoKiosk.Van van = schedule.getVan();
        int qPos = callbacks.getQueuePosition(schedule);
        int seatsLeft = Math.max(0, van.getCapacity() - schedule.getBookedCount());
        String prefix = qPos > 0 ? "BOARDING #" + qPos : "BOARDING";

        lblVanHeader.setText(prefix + " • " + callbacks.formatVanLabel(van) + " • " + seatsLeft + " seat(s) left");
        lblPassengerCount.setText(String.valueOf(Math.max(1, targetPassengers)));
        lblSeatsLeft.setText("(" + seatsLeft + " seat(s) left on this van)");
    }

    private void refreshNextQueueButton() {
        if (callbacks.hasNextInQueue(schedule)) {
            btnNextInQueue.setText(callbacks.getNextQueueLabel(schedule));
            btnNextInQueue.setBaseBackground(VanGoTheme.NAVY);
            btnNextInQueue.setForeground(Color.WHITE);
            btnNextInQueue.setEnabled(true);
        } else {
            btnNextInQueue.setText("No Next Van in Queue");
            btnNextInQueue.setBaseBackground(VanGoTheme.TEXT_SECOND);
            btnNextInQueue.setForeground(Color.WHITE);
            btnNextInQueue.setEnabled(false);
        }
        btnNextInQueue.repaint();
    }

    private void refreshFooterSummary() {
        if (schedule == null) {
            lblSelectedSeats.setText("Selected Seats: None");
            lblTotalFare.setText("Total Price: P0.00");
            return;
        }
        List<Integer> selected = collectSelectedSeats();
        String vanLabel = callbacks.formatVanLabel(schedule.getVan());
        if (selected.isEmpty()) {
            lblSelectedSeats.setText("Selected Seats: None  •  Van: " + vanLabel);
            lblTotalFare.setText("Total Price: P0.00");
        } else {
            lblSelectedSeats.setText("Selected Seats: " + selected + "  •  Van: " + vanLabel
                    + "  •  Stop: " + dropOffStop + " (P" + String.format("%.2f", unitFare) + "/seat)");
            lblTotalFare.setText("Total Price: P" + String.format("%.2f", selected.size() * unitFare));
        }
    }

    private static JPanel chip(String text, Color bg, Color fg) {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.CENTER, 14, 6)) {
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
        p.setOpaque(false);
        JLabel l = new JLabel(text);
        l.setFont(VanGoTheme.font(12, Font.BOLD));
        l.setForeground(fg);
        p.add(l);
        return p;
    }

    private static final class DriverSeatOverlay extends JComponent {
        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            if (w <= 4 || h <= 4) {
                g2.dispose();
                return;
            }
            RoundRectangle2D seat = new RoundRectangle2D.Float(1f, 1f, w - 2f, h - 2f, 10f, 10f);
            g2.setColor(new Color(0x93C5FD));
            g2.fill(seat);
            g2.setColor(VanGoTheme.NAVY_DARK);
            g2.setStroke(new BasicStroke(2f));
            g2.draw(seat);

            int divX = Math.round(1f + (w - 2f) * 0.34f);
            g2.drawLine(divX, 6, divX, h - 6);

            g2.setColor(VanGoTheme.NAVY);
            g2.setFont(VanGoTheme.font(11, Font.BOLD));
            FontMetrics fm = g2.getFontMetrics();
            String label = "DRIVER";
            int tx = Math.round(divX + ((w - 1f - divX) - fm.stringWidth(label)) / 2f);
            int ty = Math.round(1f + ((h - 2f) - fm.getHeight()) / 2f + fm.getAscent());
            g2.drawString(label, tx, ty);
            g2.dispose();
        }
    }
}