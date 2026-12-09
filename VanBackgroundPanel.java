import java.awt.*;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.QuadCurve2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.swing.*;

public class VanBackgroundPanel extends JPanel {

    public static final int REF_W = 1600;
    public static final int REF_H = 660;

    public static class SeatSlot {
        public final int seatNumber;
        public final double cx;
        public final double cy;
        public final double w;
        public final double h;
        public final boolean isJump;
        public final boolean isFrontSeat;

        public SeatSlot(int seatNumber, double cx, double cy, double w, double h, boolean isJump) {
            this(seatNumber, cx, cy, w, h, isJump, false);
        }

        public SeatSlot(int seatNumber, double cx, double cy, double w, double h, boolean isJump, boolean isFrontSeat) {
            this.seatNumber = seatNumber;
            this.cx = cx;
            this.cy = cy;
            this.w = w;
            this.h = h;
            this.isJump = isJump;
            this.isFrontSeat = isFrontSeat;
        }
    }

    private static class RelativeBounds {
        final double cx, cy, w, h;
        RelativeBounds(double cx, double cy, double w, double h) {
            this.cx = cx;
            this.cy = cy;
            this.w = w;
            this.h = h;
        }
    }

    private static final Color BODY_FILL  = Color.WHITE;
    private static final Color OUTLINE    = new Color(0x1E293B);
    private static final Color FRONT_BLUE = new Color(0x93C5FD);

    private String vanModel = "NISSAN NV350";
    private final Map<Component, RelativeBounds> childBounds = new HashMap<>();

    public VanBackgroundPanel() {
        setLayout(null);
        setOpaque(false);
        setPreferredSize(new Dimension(1040, 430));

        addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                repositionChildren();
            }
        });
    }

    public void setVanModel(String vanModel) {
        this.vanModel = (vanModel != null) ? vanModel.toUpperCase() : "NISSAN NV350";
        repaint();
    }

    public String getVanModel() {
        return vanModel;
    }

    public void setChildRelativeBounds(Component comp, double cx, double cy, double w, double h) {
        childBounds.put(comp, new RelativeBounds(cx, cy, w, h));
        repositionChild(comp, childBounds.get(comp));
    }

    public void repositionChildren() {
        for (Map.Entry<Component, RelativeBounds> entry : childBounds.entrySet()) {
            repositionChild(entry.getKey(), entry.getValue());
        }
    }

    private void repositionChild(Component comp, RelativeBounds b) {
        if (comp == null || b == null) return;
        int pw = Math.max(1, getWidth());
        int ph = Math.max(1, getHeight());
        int cw = Math.max(22, (int) Math.round(b.w * pw));
        int ch = Math.max(22, (int) Math.round(b.h * ph));
        int cxPx = (int) Math.round(b.cx * pw);
        int cyPx = (int) Math.round(b.cy * ph);
        comp.setBounds(cxPx - cw / 2, cyPx - ch / 2, cw, ch);
    }

    @Override
    public void removeAll() {
        super.removeAll();
        childBounds.clear();
    }

    public static boolean isDeluxe(String modelName) {
        return modelName != null && modelName.toUpperCase().contains("DELUXE");
    }

    public static boolean isHiaceCommuter(String modelName) {
        if (modelName == null) return false;
        String m = modelName.toUpperCase();
        return m.contains("HIACE") && !m.contains("DELUXE");
    }

    public static boolean isUrvan(String modelName) {
        return modelName != null && modelName.toUpperCase().contains("URVAN");
    }

    public static List<SeatSlot> getSeatSlotsForModel(String modelName, int capacity) {
        List<SeatSlot> slots = new ArrayList<>();
        double frontX = 0.788;
        double frontW = 0.136;

        if (isDeluxe(modelName)) {
            double sw = 0.102;
            double sh = 0.152;
            double jh = 0.120;

            if (capacity >= 1)  slots.add(new SeatSlot(1,  frontX, 0.495, frontW, 0.176, false, true));
            if (capacity >= 2)  slots.add(new SeatSlot(2,  frontX, 0.695, frontW, 0.192, false, true));

            if (capacity >= 3)  slots.add(new SeatSlot(3,  0.585, 0.240, sw, sh, false, false));
            if (capacity >= 4)  slots.add(new SeatSlot(4,  0.585, 0.375, sw, sh, false, false));
            if (capacity >= 5)  slots.add(new SeatSlot(5,  0.585, 0.510, sw, sh, false, false));
            if (capacity >= 6)  slots.add(new SeatSlot(6,  0.585, 0.645, sw, sh, false, false));

            if (capacity >= 7)  slots.add(new SeatSlot(7,  0.385, 0.255, sw, sh, false, false));
            if (capacity >= 8)  slots.add(new SeatSlot(8,  0.385, 0.415, sw, sh, false, false));
            if (capacity >= 9)  slots.add(new SeatSlot(9,  0.385, 0.565, sw, jh, true, false));
            if (capacity >= 10) slots.add(new SeatSlot(10, 0.385, 0.730, sw, sh, false, false));

            if (capacity >= 11) slots.add(new SeatSlot(11, 0.190, 0.255, sw, sh, false, false));
            if (capacity >= 12) slots.add(new SeatSlot(12, 0.190, 0.415, sw, sh, false, false));
            if (capacity >= 13) slots.add(new SeatSlot(13, 0.190, 0.565, sw, jh, true, false));
            if (capacity >= 14) slots.add(new SeatSlot(14, 0.190, 0.730, sw, sh, false, false));
            return slots;
        }

        if (isHiaceCommuter(modelName)) {
            double sw = 0.092;
            double sh = 0.168;
            double rearH = 0.214;

            if (capacity >= 1)  slots.add(new SeatSlot(1,  frontX, 0.495, frontW, 0.176, false, true));
            if (capacity >= 2)  slots.add(new SeatSlot(2,  frontX, 0.695, frontW, 0.192, false, true));

            if (capacity >= 3)  slots.add(new SeatSlot(3,  0.600, 0.255, sw, sh, false, false));
            if (capacity >= 4)  slots.add(new SeatSlot(4,  0.600, 0.435, sw, sh, false, false));
            if (capacity >= 5)  slots.add(new SeatSlot(5,  0.600, 0.615, sw, sh, false, false));

            if (capacity >= 6)  slots.add(new SeatSlot(6,  0.450, 0.255, sw, sh, false, false));
            if (capacity >= 7)  slots.add(new SeatSlot(7,  0.450, 0.435, sw, sh, false, false));
            if (capacity >= 8)  slots.add(new SeatSlot(8,  0.450, 0.730, sw, sh, false, false));

            if (capacity >= 9)  slots.add(new SeatSlot(9,  0.300, 0.255, sw, sh, false, false));
            if (capacity >= 10) slots.add(new SeatSlot(10, 0.300, 0.435, sw, sh, false, false));
            if (capacity >= 11) slots.add(new SeatSlot(11, 0.300, 0.730, sw, sh, false, false));

            if (capacity >= 12) slots.add(new SeatSlot(12, 0.150, 0.286, sw, rearH, false, false));
            if (capacity >= 13) slots.add(new SeatSlot(13, 0.150, 0.500, sw, rearH, false, false));
            if (capacity >= 14) slots.add(new SeatSlot(14, 0.150, 0.714, sw, rearH, false, false));
            return slots;
        }

        double sw = 0.092;
        double sh = 0.168;

        if (capacity >= 1)  slots.add(new SeatSlot(1,  frontX, 0.495, frontW, 0.176, false, true));
        if (capacity >= 2)  slots.add(new SeatSlot(2,  frontX, 0.695, frontW, 0.192, false, true));

        if (capacity >= 3)  slots.add(new SeatSlot(3,  0.600, 0.255, sw, sh, false, false));
        if (capacity >= 4)  slots.add(new SeatSlot(4,  0.600, 0.435, sw, sh, false, false));
        if (capacity >= 5)  slots.add(new SeatSlot(5,  0.600, 0.615, sw, sh, false, false));

        if (capacity >= 6)  slots.add(new SeatSlot(6,  0.450, 0.255, sw, sh, false, false));
        if (capacity >= 7)  slots.add(new SeatSlot(7,  0.450, 0.435, sw, sh, false, false));
        if (capacity >= 8)  slots.add(new SeatSlot(8,  0.450, 0.615, sw, sh, false, false));

        if (capacity >= 9)  slots.add(new SeatSlot(9,  0.300, 0.255, sw, sh, false, false));
        if (capacity >= 10) slots.add(new SeatSlot(10, 0.300, 0.435, sw, sh, false, false));
        if (capacity >= 11) slots.add(new SeatSlot(11, 0.300, 0.615, sw, sh, false, false));

        if (isUrvan(modelName) || capacity >= 15) {
            double urvanRearH = 0.160;
            if (capacity >= 12) slots.add(new SeatSlot(12, 0.150, 0.260, sw, urvanRearH, false, false));
            if (capacity >= 13) slots.add(new SeatSlot(13, 0.150, 0.420, sw, urvanRearH, false, false));
            if (capacity >= 14) slots.add(new SeatSlot(14, 0.150, 0.580, sw, urvanRearH, false, false));
            if (capacity >= 15) slots.add(new SeatSlot(15, 0.150, 0.740, sw, urvanRearH, false, false));
        } else {
            double nvRearH = 0.214;
            if (capacity >= 12) slots.add(new SeatSlot(12, 0.150, 0.286, sw, nvRearH, false, false));
            if (capacity >= 13) slots.add(new SeatSlot(13, 0.150, 0.500, sw, nvRearH, false, false));
            if (capacity >= 14) slots.add(new SeatSlot(14, 0.150, 0.714, sw, nvRearH, false, false));
        }

        return slots;
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        double sx = getWidth() / (double) REF_W;
        double sy = getHeight() / (double) REF_H;
        g2.scale(sx, sy);

        boolean deluxe = isDeluxe(vanModel);
        boolean hiace  = isHiaceCommuter(vanModel);

        drawExteriorHull(g2, deluxe, hiace);
        drawFrontCabAndDriver(g2, deluxe);
        drawSideStepAndFittings(g2, deluxe);

        g2.dispose();
    }

    private void drawExteriorHull(Graphics2D g2, boolean deluxe, boolean hiace) {
        double topY    = deluxe ? 84  : 96;
        double botY    = deluxe ? 576 : 564;
        double rearX   = 96;
        double frontX  = hiace ? 1468 : 1455;
        double noseTip = hiace ? 1552 : 1558;

        Path2D hull = new Path2D.Double();
        hull.moveTo(rearX + 65, topY);
        hull.lineTo(frontX, topY);

        if (hiace) {
            hull.curveTo(frontX + 55, topY, noseTip, topY + 75, noseTip, 330);
            hull.curveTo(noseTip, botY - 75, frontX + 55, botY, frontX, botY);
        } else {
            hull.curveTo(frontX + 62, topY + 6, noseTip, topY + 95, noseTip, 330);
            hull.curveTo(noseTip, botY - 95, frontX + 62, botY - 6, frontX, botY);
        }

        hull.lineTo(rearX + 65, botY);
        hull.curveTo(rearX + 12, botY, rearX, botY - 68, rearX, 330);
        hull.curveTo(rearX, topY + 68, rearX + 12, topY, rearX + 65, topY);
        hull.closePath();

        g2.setColor(BODY_FILL);
        g2.fill(hull);
        g2.setColor(OUTLINE);
        g2.setStroke(new BasicStroke(3.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g2.draw(hull);

        g2.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g2.draw(new QuadCurve2D.Double(frontX - 18, topY + 18, frontX + 14, 330, frontX - 18, botY - 18));
        g2.draw(new QuadCurve2D.Double(frontX + 32, topY + 42, frontX + 58, 330, frontX + 32, botY - 42));

        Path2D topLamp = new Path2D.Double();
        topLamp.moveTo(frontX - 20, topY + 14);
        topLamp.curveTo(frontX + 28, topY + 18, frontX + 60, topY + 44, frontX + 74, topY + 78);
        topLamp.curveTo(frontX + 30, topY + 72, frontX - 2, topY + 48, frontX - 20, topY + 14);
        g2.draw(topLamp);

        Path2D botLamp = new Path2D.Double();
        botLamp.moveTo(frontX - 20, botY - 14);
        botLamp.curveTo(frontX + 28, botY - 18, frontX + 60, botY - 44, frontX + 74, botY - 78);
        botLamp.curveTo(frontX + 30, botY - 72, frontX - 2, botY - 48, frontX - 20, botY - 14);
        g2.draw(botLamp);

        g2.draw(new QuadCurve2D.Double(rearX + 42, topY + 34, rearX + 14, 330, rearX + 42, botY - 34));
        g2.draw(new RoundRectangle2D.Double(rearX - 24, 294, 18, 72, 5, 5));
    }

    private void drawFrontCabAndDriver(Graphics2D g2, boolean deluxe) {
        double botY = deluxe ? 576 : 564;
        double drvH = 126;
        double drvY = botY - drvH - 28; // Placed at the bottom front-cab slot aligned with Seat #2
        double drvX = 1152;
        double drvW = 218;

        RoundRectangle2D driverSeat = new RoundRectangle2D.Double(drvX, drvY, drvW, drvH, 24, 24);
        g2.setColor(FRONT_BLUE);
        g2.fill(driverSeat);

        g2.setColor(OUTLINE);
        g2.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g2.draw(driverSeat);

        double backW = 64;
        g2.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g2.draw(new Line2D.Double(drvX + backW, drvY + 10, drvX + backW, drvY + drvH - 10));
    }

    private void drawSideStepAndFittings(Graphics2D g2, boolean deluxe) {
        g2.setColor(OUTLINE);
        g2.setStroke(new BasicStroke(2.2f));

        g2.draw(new RoundRectangle2D.Double(1175, deluxe ? 66 : 78, 145, 16, 4, 4));
        Path2D topMirror = new Path2D.Double();
        topMirror.moveTo(1335, deluxe ? 84 : 96);
        topMirror.curveTo(1335, 58, 1346, 48, 1354, 48);
        topMirror.curveTo(1364, 54, 1370, 72, 1370, deluxe ? 84 : 96);
        g2.draw(topMirror);

        g2.draw(new RoundRectangle2D.Double(1245, deluxe ? 576 : 564, 72, 14, 4, 4));

        if (deluxe) {
            RoundRectangle2D step = new RoundRectangle2D.Double(775, 482, 325, 68, 10, 10);
            g2.setColor(BODY_FILL);
            g2.fill(step);
            g2.setColor(OUTLINE);
            g2.draw(step);
            g2.draw(new Line2D.Double(798, 504, 1078, 504));
            g2.draw(new Line2D.Double(798, 517, 1078, 517));
            g2.draw(new Line2D.Double(798, 530, 1078, 530));

            g2.draw(new RoundRectangle2D.Double(775, 562, 325, 14, 3, 3));
            g2.draw(new RoundRectangle2D.Double(1035, 576, 54, 12, 3, 3));

            Path2D botMirror = new Path2D.Double();
            botMirror.moveTo(1335, 576);
            botMirror.curveTo(1335, 602, 1346, 612, 1354, 612);
            botMirror.curveTo(1364, 606, 1370, 588, 1370, 576);
            g2.draw(botMirror);
        } else {
            RoundRectangle2D step = new RoundRectangle2D.Double(882, 488, 165, 56, 9, 9);
            g2.setColor(BODY_FILL);
            g2.fill(step);
            g2.setColor(OUTLINE);
            g2.draw(step);
            g2.draw(new Line2D.Double(902, 506, 1028, 506));
            g2.draw(new Line2D.Double(902, 517, 1028, 517));
            g2.draw(new Line2D.Double(902, 528, 1028, 528));

            g2.draw(new RoundRectangle2D.Double(875, 550, 180, 14, 3, 3));
            g2.draw(new RoundRectangle2D.Double(1002, 564, 54, 12, 3, 3));
        }
    }
}