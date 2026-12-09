import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import javax.swing.*;

public class AnimatedSeatButton extends JButton {

    private final int seatNumber;
    private final boolean isJumpSeat;
    private final boolean isFrontSeat;
    private final boolean isDriverSeat;
    private final boolean isBooked;
    private boolean isSelected = false;
    private boolean isHovered = false;
    private float hoverScale = 0.0f;
    private Timer animTimer;

    public AnimatedSeatButton(int seatNumber, boolean isJumpSeat, boolean isBooked, Runnable onToggle) {
        this(seatNumber, isJumpSeat, false, false, isBooked, onToggle);
    }

    public AnimatedSeatButton(int seatNumber, boolean isJumpSeat, boolean isFrontSeat, boolean isBooked, Runnable onToggle) {
        this(seatNumber, isJumpSeat, isFrontSeat, false, isBooked, onToggle);
    }

    public AnimatedSeatButton(int seatNumber, boolean isJumpSeat, boolean isFrontSeat, boolean isDriverSeat, boolean isBooked, Runnable onToggle) {
        this.seatNumber = seatNumber;
        this.isJumpSeat = isJumpSeat;
        this.isFrontSeat = isFrontSeat;
        this.isDriverSeat = isDriverSeat;
        this.isBooked = isBooked;

        setText(isDriverSeat ? "DRIVER" : String.valueOf(seatNumber));
        setFont(VanGoTheme.font(isDriverSeat ? 12 : 15, Font.BOLD));
        setFocusPainted(false);
        setBorderPainted(false);
        setContentAreaFilled(false);
        setOpaque(false);
        setCursor(Cursor.getPredefinedCursor((isBooked || isDriverSeat) ? Cursor.DEFAULT_CURSOR : Cursor.HAND_CURSOR));

        if (isBooked || isDriverSeat) {
            setEnabled(!isDriverSeat && !isBooked);
        }

        animTimer = new Timer(16, e -> {
            float target = isHovered ? 1.0f : 0.0f;
            float diff = target - hoverScale;
            if (Math.abs(diff) < 0.05f) {
                hoverScale = target;
                animTimer.stop();
            } else {
                hoverScale += diff * 0.35f;
            }
            repaint();
        });

        addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                if (!isBooked && !isDriverSeat) {
                    isHovered = true;
                    animTimer.start();
                }
            }

            @Override
            public void mouseExited(MouseEvent e) {
                isHovered = false;
                animTimer.start();
            }

            @Override
            public void mousePressed(MouseEvent e) {
                if (!isBooked && !isDriverSeat) {
                    isSelected = !isSelected;
                    repaint();
                    if (onToggle != null) {
                        onToggle.run();
                    }
                }
            }
        });
    }

    /**
     * Creates a non-bookable driver seat button whose overlay covers the full
     * backrest + seat cushion cleanly with zero gap or overhang.
     */
    public static AnimatedSeatButton createDriverSeat() {
        return new AnimatedSeatButton(0, false, true, true, false, null);
    }

    public boolean isSelected() {
        return isSelected;
    }

    public int getSeatNumber() {
        return seatNumber;
    }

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

        Color fillColor;
        Color fgColor;
        Color borderColor = isHovered && !isBooked && !isDriverSeat ? VanGoTheme.ORANGE : new Color(0x1E293B);
        float strokeW = (isHovered && !isBooked && !isDriverSeat) ? (1.8f + hoverScale * 0.8f) : 1.8f;

        if (isDriverSeat) {
            fillColor = new Color(0x93, 0xC5, 0xFD);
            fgColor = VanGoTheme.NAVY;
        } else if (isBooked) {
            fillColor = VanGoTheme.DANGER;
            fgColor = Color.WHITE;
        } else if (isSelected) {
            fillColor = VanGoTheme.ORANGE;
            fgColor = Color.WHITE;
        } else if (isJumpSeat) {
            fillColor = VanGoTheme.SEAT_JUMP;
            fgColor = VanGoTheme.NAVY;
        } else {
            fillColor = VanGoTheme.SEAT_AVAILABLE;
            fgColor = VanGoTheme.NAVY;
        }

        float pad = 1.5f;
        float arc = Math.min(w, h) * 0.26f;

        if (isFrontSeat) {
            float top = pad;
            float bot = h - pad;
            float left = pad;
            float right = w - pad;
            float totalW = right - left;
            float totalH = bot - top;
            float backW = totalW * 0.38f;
            float fArc = Math.min(totalW * 0.22f, totalH * 0.25f);

            if (isDriverSeat) {
                // Single unified overlay covering both backrest and cushion flush
                RoundRectangle2D fullDriverSeat = new RoundRectangle2D.Float(left, top, totalW, totalH, fArc, fArc);
                g2.setColor(fillColor);
                g2.fill(fullDriverSeat);

                g2.setColor(borderColor);
                g2.setStroke(new BasicStroke(strokeW, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.draw(fullDriverSeat);

                // Backrest / cushion divider & headrest detail inside the unified seat
                float dividerX = left + backW;
                g2.setStroke(new BasicStroke(1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.drawLine((int) dividerX, (int) (top + 3), (int) dividerX, (int) (bot - 3));

                float hw = Math.max(8f, backW * 0.45f);
                float hh = Math.max(12f, totalH * 0.36f);
                float hx = left + (backW - hw) * 0.5f;
                float hy = top + (totalH - hh) * 0.5f;
                g2.draw(new RoundRectangle2D.Float(hx, hy, hw, hh, 5f, 5f));

                float cushX = dividerX + 1f;
                float cushW = Math.max(10f, right - cushX);
                g2.setColor(fgColor);
                g2.setFont(getFont());
                FontMetrics fm = g2.getFontMetrics();
                String txt = getText();
                int textX = (int) (cushX + (cushW - fm.stringWidth(txt)) / 2f);
                int textY = (int) (top + (totalH - fm.getHeight()) / 2f + fm.getAscent());
                g2.drawString(txt, textX, textY);

                g2.dispose();
                return;
            }

            // Left backrest cushion
            RoundRectangle2D backrest = new RoundRectangle2D.Float(left, top, backW, totalH, fArc, fArc);
            g2.setColor(fillColor);
            g2.fill(backrest);
            g2.setColor(borderColor);
            g2.setStroke(new BasicStroke(strokeW, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(backrest);

            // Oval bolster on Seat 2 backrest
            if (seatNumber == 2) {
                float bw = Math.max(8f, backW * 0.36f);
                float bh = Math.max(14f, totalH * 0.44f);
                float bx = left + (backW - bw) * 0.5f;
                float by = top + (totalH - bh) * 0.5f;
                g2.setStroke(new BasicStroke(1.3f));
                g2.draw(new RoundRectangle2D.Float(bx, by, bw, bh, bw, bw));
            }

            // Right seat cushion
            float cushX = left + backW + 1f;
            float cushW = Math.max(10f, right - cushX);
            RoundRectangle2D cushion = new RoundRectangle2D.Float(cushX, top, cushW, totalH, fArc, fArc);
            g2.setColor(fillColor);
            g2.fill(cushion);
            g2.setColor(borderColor);
            g2.setStroke(new BasicStroke(strokeW, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(cushion);

            // Seat number centered in the main seat cushion
            g2.setColor(fgColor);
            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            String txt = getText();
            int textX = (int) (cushX + (cushW - fm.stringWidth(txt)) / 2f);
            int textY = (int) (top + (totalH - fm.getHeight()) / 2f + fm.getAscent());
            g2.drawString(txt, textX, textY);

            g2.dispose();
            return;
        }

        if (isJumpSeat) {
            Path2D jumpShape = new Path2D.Double();
            float left = pad + 8f;
            float right = w - pad;
            float top = pad;
            float bot = h - pad;
            float midY = (top + bot) * 0.5f;

            jumpShape.moveTo(left + arc * 0.5f, top);
            jumpShape.lineTo(right - arc * 0.5f, top);
            jumpShape.quadTo(right, top, right, top + arc * 0.5f);
            jumpShape.lineTo(right, bot - arc * 0.5f);
            jumpShape.quadTo(right, bot, right - arc * 0.5f, bot);
            jumpShape.lineTo(left + arc * 0.5f, bot);
            jumpShape.quadTo(left, bot, left, bot - arc * 0.5f);
            jumpShape.lineTo(left, midY + (bot - top) * 0.24f);
            jumpShape.quadTo(pad, midY + (bot - top) * 0.22f, pad, midY);
            jumpShape.quadTo(pad, midY - (bot - top) * 0.22f, left, midY - (bot - top) * 0.24f);
            jumpShape.lineTo(left, top + arc * 0.5f);
            jumpShape.quadTo(left, top, left + arc * 0.5f, top);
            jumpShape.closePath();

            g2.setColor(fillColor);
            g2.fill(jumpShape);

            g2.setColor(borderColor);
            g2.setStroke(new BasicStroke(strokeW, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(jumpShape);

            float backX = left + (right - left) * 0.26f;
            g2.setStroke(new BasicStroke(1.2f));
            g2.drawLine((int) backX, (int) (top + 3), (int) backX, (int) (bot - 3));
        } else {
            RoundRectangle2D seatBox = new RoundRectangle2D.Float(pad, pad, w - pad * 2f, h - pad * 2f, arc, arc);
            g2.setColor(fillColor);
            g2.fill(seatBox);

            g2.setColor(borderColor);
            g2.setStroke(new BasicStroke(strokeW, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(seatBox);

            float backLineX = pad + Math.max(8f, (w - pad * 2f) * 0.24f);
            g2.setStroke(new BasicStroke(1.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.drawLine((int) backLineX, (int) (pad + 3), (int) backLineX, (int) (h - pad - 3));
        }

        g2.setColor(fgColor);
        g2.setFont(getFont());
        FontMetrics fm = g2.getFontMetrics();
        String txt = getText();
        int textX = (w - fm.stringWidth(txt)) / 2 + 3;
        int textY = (h - fm.getHeight()) / 2 + fm.getAscent();
        g2.drawString(txt, textX, textY);

        g2.dispose();
    }
}