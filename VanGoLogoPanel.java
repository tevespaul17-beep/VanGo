import java.awt.*;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.net.URL;
import javax.imageio.ImageIO;
import javax.swing.*;

public class VanGoLogoPanel extends JPanel {

    private static final Color NAVY        = new Color(0x0D273B);
    private static final Color WINDSHIELD  = new Color(0xCDE5F5);
    private static final Color ORANGE      = new Color(0xD95816);
    private static final Color HUB_ORANGE  = new Color(0xE06319);

    private final BufferedImage customImage;
    private final int fontSize;
    private final boolean showBadge;

    public VanGoLogoPanel() {
        this(32, true);
    }

    public VanGoLogoPanel(boolean compactHeader) {
        this(compactHeader ? 20 : 34, true);
    }

    public VanGoLogoPanel(int fontSize, boolean showBadge) {
        this.fontSize = fontSize;
        this.showBadge = showBadge;
        this.customImage = loadLogoImage();

        setOpaque(false);
        int h = Math.max(40, fontSize * 2 + 12);
        int w = Math.max(140, fontSize * 7 + 30);
        setPreferredSize(new Dimension(w, h));
        setMinimumSize(new Dimension(w, h));
    }

    private BufferedImage loadLogoImage() {
        String[] relativePaths = {
                "VanGo logo.png",
                "vango-logo.png",
                "images/VanGo logo.png",
                "images/vango-logo.png",
                "out/VanGo logo.png",
                "out/vango-logo.png",
                "out/images/VanGo logo.png",
                "out/images/vango-logo.png"
        };

        for (String p : relativePaths) {
            try {
                File f = new File(p);
                if (f.exists() && f.isFile()) {
                    BufferedImage img = ImageIO.read(f);
                    if (img != null) {
                        return img;
                    }
                }
            } catch (Exception ignored) {
            }
        }

        String[] resourcePaths = {
                "/VanGo logo.png",
                "/vango-logo.png",
                "/images/VanGo logo.png",
                "/images/vango-logo.png"
        };

        for (String res : resourcePaths) {
            try {
                URL url = VanGoLogoPanel.class.getResource(res);
                if (url != null) {
                    BufferedImage img = ImageIO.read(url);
                    if (img != null) {
                        return img;
                    }
                }
            } catch (Exception ignored) {
            }
        }

        return null;
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);

        int w = getWidth();
        int h = getHeight();
        if (w <= 4 || h <= 4) {
            g2.dispose();
            return;
        }

        if (customImage != null) {
            double scale = Math.min((w - 8) / (double) customImage.getWidth(),
                                    (h - 6) / (double) customImage.getHeight());
            int drawW = Math.max(16, (int) Math.round(customImage.getWidth() * scale));
            int drawH = Math.max(16, (int) Math.round(customImage.getHeight() * scale));
            int x = (w - drawW) / 2;
            int y = (h - drawH) / 2;
            g2.drawImage(customImage, x, y, drawW, drawH, this);
            g2.dispose();
            return;
        }

        Font wordFont = new Font("SansSerif", Font.BOLD | Font.ITALIC, fontSize);
        g2.setFont(wordFont);
        FontMetrics fm = g2.getFontMetrics();
        String fullWord = "VanGO";
        int wordW = fm.stringWidth(fullWord);
        int wordH = fm.getHeight();

        int vanIconW = (int) Math.round(fontSize * 1.95);
        int vanIconH = (int) Math.round(fontSize * 1.05);
        int totalBlockW = showBadge ? Math.max(wordW, vanIconW) : wordW;
        int totalBlockH = showBadge ? (vanIconH + 6 + wordH + 7) : (wordH + 7);

        int startX = Math.max(4, (w - totalBlockW) / 2);
        int startY = Math.max(3, (h - totalBlockH) / 2);

        int textTopY = startY;

        if (showBadge) {
            int vanX = startX + (totalBlockW - vanIconW) / 2 + 8;
            int vanY = startY;
            drawSpeedVanIcon(g2, vanX, vanY, vanIconW, vanIconH);
            textTopY = vanY + vanIconH + 5;
        }

        int baselineY = textTopY + fm.getAscent();
        int textX = startX + (totalBlockW - wordW) / 2;

        g2.setColor(NAVY);
        g2.drawString("Van", textX, baselineY);

        int goX = textX + fm.stringWidth("Van");
        g2.setColor(ORANGE);
        g2.drawString("GO", goX, baselineY);

        // Orange underline bar matching the VanGO logo
        int barY = textTopY + wordH + 2;
        int barH = Math.max(3, Math.round(fontSize * 0.14f));
        int barW = (int) Math.round(wordW * 0.96);
        g2.setColor(ORANGE);
        g2.fill(new RoundRectangle2D.Float(textX, barY, barW, barH, barH, barH));

        g2.dispose();
    }

    private void drawSpeedVanIcon(Graphics2D g2, int x, int y, int w, int h) {
        float wheelR = Math.max(8f, h * 0.34f);
        float bodyBottom = y + h - wheelR * 0.45f;
        float bodyTop = y + h * 0.08f;
        float bodyLeft = x + w * 0.22f;
        float bodyRight = x + w * 0.94f;
        float bodyW = bodyRight - bodyLeft;
        float bodyH = bodyBottom - bodyTop;

        // Orange speed lines on the left
        g2.setColor(ORANGE);
        float lineThick = Math.max(2.2f, h * 0.075f);
        float l1Y = bodyTop + bodyH * 0.22f;
        float l2Y = bodyTop + bodyH * 0.50f;
        float l3Y = bodyTop + bodyH * 0.78f;

        g2.fill(new RoundRectangle2D.Float(x, l1Y, w * 0.13f, lineThick, lineThick, lineThick));
        g2.fill(new RoundRectangle2D.Float(x - w * 0.03f, l2Y, w * 0.17f, lineThick, lineThick, lineThick));
        g2.fill(new RoundRectangle2D.Float(x + w * 0.02f, l3Y, w * 0.12f, lineThick, lineThick, lineThick));

        // Navy van silhouette with sloped windshield & front nose
        Path2D vanBody = new Path2D.Double();
        float r = Math.max(4f, bodyH * 0.18f);
        double slopeX = bodyLeft + bodyW * 0.56;
        double noseX = bodyRight - bodyW * 0.04;
        double noseMidY = bodyTop + bodyH * 0.54;

        vanBody.moveTo(bodyLeft + r, bodyTop);
        vanBody.lineTo(slopeX, bodyTop);
        vanBody.lineTo(noseX, noseMidY);
        vanBody.quadTo(bodyRight, noseMidY + bodyH * 0.06, bodyRight, bodyBottom - r * 0.5f);
        vanBody.lineTo(bodyLeft + r * 0.5f, bodyBottom);
        vanBody.quadTo(bodyLeft, bodyBottom, bodyLeft, bodyBottom - r * 0.5f);
        vanBody.lineTo(bodyLeft, bodyTop + r);
        vanBody.quadTo(bodyLeft, bodyTop, bodyLeft + r, bodyTop);
        vanBody.closePath();

        g2.setColor(NAVY);
        g2.fill(vanBody);

        // Light blue side/windshield window cutout
        Path2D window = new Path2D.Double();
        double winLeft = bodyLeft + bodyW * 0.09;
        double winRight = slopeX - bodyW * 0.02;
        double winTop = bodyTop + bodyH * 0.18;
        double winBot = bodyTop + bodyH * 0.58;
        double winSlopeTopX = bodyLeft + bodyW * 0.51;
        double winSlopeBotX = bodyLeft + bodyW * 0.67;

        window.moveTo(winLeft, winTop);
        window.lineTo(winSlopeTopX, winTop);
        window.lineTo(winSlopeBotX, winBot);
        window.lineTo(winLeft, winBot);
        window.closePath();

        g2.setColor(WINDSHIELD);
        g2.fill(window);

        // Two wheels (rear & front) with orange hub centers
        float rearWheelX = bodyLeft + bodyW * 0.15f;
        float frontWheelX = bodyLeft + bodyW * 0.68f;
        float wheelTop = bodyBottom - wheelR * 0.42f;

        drawWheel(g2, rearWheelX, wheelTop, wheelR);
        drawWheel(g2, frontWheelX, wheelTop, wheelR);
    }

    private void drawWheel(Graphics2D g2, float cx, float cy, float d) {
        g2.setColor(NAVY);
        g2.fillOval(Math.round(cx), Math.round(cy), Math.round(d), Math.round(d));

        float hubD = Math.max(3.5f, d * 0.40f);
        float hubX = cx + (d - hubD) / 2f;
        float hubY = cy + (d - hubD) / 2f;
        g2.setColor(HUB_ORANGE);
        g2.fillOval(Math.round(hubX), Math.round(hubY), Math.round(hubD), Math.round(hubD));
    }
}