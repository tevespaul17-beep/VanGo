import java.awt.*;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.net.URL;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import javax.swing.*;

public class VanGoLogoPanel extends JPanel {

    private static final Color NAVY_DARK  = new Color(0x16293A);
    private static final Color TEXT_LIGHT = new Color(0xF8FAFC);
    private static final Color WINDSHIELD = new Color(0xCDE5F5);
    private static final Color ORANGE     = new Color(0xFF6B00);
    private static final Color HUB_ORANGE = new Color(0xEA580C);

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
        int h = Math.max(46, fontSize * 2 + 18);
        int w = Math.max(155, fontSize * 7 + 40);
        setPreferredSize(new Dimension(w, h));
        setMinimumSize(new Dimension(w, h));
    }

    private BufferedImage loadLogoImage() {
        String[] fileNames = {
                "VanGo logo.jpeg",
                "VanGo logo.jpg",
                "VanGo logo.png",
                "vango-logo.jpeg",
                "vango-logo.jpg",
                "vango-logo.png",
                "vango.jpeg",
                "vango.jpg",
                "vango.png"
        };

        List<Path> baseDirs = new ArrayList<>();
        baseDirs.add(Paths.get("").toAbsolutePath());
        baseDirs.add(Paths.get("..").toAbsolutePath());

        try {
            URL loc = VanGoLogoPanel.class.getProtectionDomain().getCodeSource().getLocation();
            if (loc != null) {
                Path codePath = Paths.get(loc.toURI());
                Path codeDir = codePath.toFile().isDirectory() ? codePath : codePath.getParent();
                if (codeDir != null) {
                    baseDirs.add(codeDir);
                    if (codeDir.getParent() != null) baseDirs.add(codeDir.getParent());
                    if (codeDir.getParent() != null && codeDir.getParent().getParent() != null) {
                        baseDirs.add(codeDir.getParent().getParent());
                    }
                }
            }
        } catch (Exception ignored) {
        }

        String[] subFolders = {"", "src", "resources", "images", "assets", "build/classes", "out"};

        for (Path base : baseDirs) {
            for (String sub : subFolders) {
                for (String name : fileNames) {
                    try {
                        Path candidate = sub.isEmpty() ? base.resolve(name) : base.resolve(sub).resolve(name);
                        File f = candidate.toFile();
                        if (f.exists() && f.isFile()) {
                            BufferedImage img = ImageIO.read(f);
                            if (img != null) {
                                return img;
                            }
                        }
                    } catch (Exception ignored) {
                    }
                }
            }
        }

        for (String name : fileNames) {
            for (String prefix : new String[]{"/", "/images/", "/resources/", "/assets/"}) {
                try {
                    URL url = VanGoLogoPanel.class.getResource(prefix + name);
                    if (url != null) {
                        BufferedImage img = ImageIO.read(url);
                        if (img != null) {
                            return img;
                        }
                    }
                } catch (Exception ignored) {
                }
            }
        }

        return null;
    }

    private boolean isOnDarkBackground() {
        Container cur = getParent();
        while (cur != null) {
            Color bg = cur.getBackground();
            if (bg != null && bg.getAlpha() > 0) {
                double lum = 0.2126 * bg.getRed() + 0.7152 * bg.getGreen() + 0.0722 * bg.getBlue();
                return lum < 128;
            }
            cur = cur.getParent();
        }
        return false;
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);

        int w = getWidth();
        int h = getHeight();
        if (w <= 4 || h <= 4) {
            g2.dispose();
            return;
        }

        if (customImage != null) {
            int pad = 3;
            double scale = Math.min(
                    Math.max(0.01, (w - pad * 2) / (double) customImage.getWidth()),
                    Math.max(0.01, (h - pad * 2) / (double) customImage.getHeight())
            );
            int drawW = Math.max(16, (int) Math.round(customImage.getWidth() * scale));
            int drawH = Math.max(16, (int) Math.round(customImage.getHeight() * scale));
            int x = (w - drawW) / 2;
            int y = (h - drawH) / 2;

            g2.setColor(Color.WHITE);
            g2.fill(new RoundRectangle2D.Float(x - 2, y - 2, drawW + 4, drawH + 4, 12, 12));

            Shape oldClip = g2.getClip();
            g2.setClip(new RoundRectangle2D.Float(x, y, drawW, drawH, 10, 10));
            g2.drawImage(customImage, x, y, drawW, drawH, this);
            g2.setClip(oldClip);

            g2.dispose();
            return;
        }

        boolean darkBg = isOnDarkBackground();
        Color primaryInk = darkBg ? TEXT_LIGHT : NAVY_DARK;

        Font wordFont = new Font("SansSerif", Font.BOLD, fontSize);
        g2.setFont(wordFont);
        FontMetrics fm = g2.getFontMetrics();
        String fullWord = "vango";
        int wordW = fm.stringWidth(fullWord);
        int wordH = fm.getHeight();

        int vanIconW = (int) Math.round(fontSize * 2.1);
        int vanIconH = (int) Math.round(fontSize * 1.15);
        int totalBlockW = showBadge ? Math.max(wordW, vanIconW) : wordW;
        int totalBlockH = showBadge ? (vanIconH + 6 + wordH) : wordH;

        int startX = Math.max(4, (w - totalBlockW) / 2);
        int startY = Math.max(3, (h - totalBlockH) / 2);

        int textTopY = startY;
        if (showBadge) {
            int vanX = startX + (totalBlockW - vanIconW) / 2 + 6;
            int vanY = startY;
            drawSpeedVanIcon(g2, vanX, vanY, vanIconW, vanIconH, primaryInk);
            textTopY = vanY + vanIconH + 5;
        }

        int baselineY = textTopY + fm.getAscent();
        int textX = startX + (totalBlockW - wordW) / 2;

        g2.setColor(primaryInk);
        g2.drawString(fullWord, textX, baselineY);

        g2.dispose();
    }

    private void drawSpeedVanIcon(Graphics2D g2, int x, int y, int w, int h, Color bodyColor) {
        float wheelR = Math.max(8f, h * 0.34f);
        float bodyBottom = y + h - wheelR * 0.45f;
        float bodyTop = y + h * 0.08f;
        float bodyLeft = x + w * 0.22f;
        float bodyRight = x + w * 0.94f;
        float bodyW = bodyRight - bodyLeft;
        float bodyH = bodyBottom - bodyTop;

        g2.setColor(ORANGE);
        float lineThick = Math.max(2.2f, h * 0.075f);
        g2.fill(new RoundRectangle2D.Float(x, bodyTop + bodyH * 0.22f, w * 0.14f, lineThick, lineThick, lineThick));
        g2.fill(new RoundRectangle2D.Float(x - w * 0.02f, bodyTop + bodyH * 0.50f, w * 0.18f, lineThick, lineThick, lineThick));
        g2.fill(new RoundRectangle2D.Float(x + w * 0.02f, bodyTop + bodyH * 0.78f, w * 0.12f, lineThick, lineThick, lineThick));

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

        g2.setColor(bodyColor);
        g2.fill(vanBody);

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

        float rearWheelX = bodyLeft + bodyW * 0.15f;
        float frontWheelX = bodyLeft + bodyW * 0.68f;
        float wheelTop = bodyBottom - wheelR * 0.42f;

        drawWheel(g2, rearWheelX, wheelTop, wheelR, bodyColor);
        drawWheel(g2, frontWheelX, wheelTop, wheelR, bodyColor);
    }

    private void drawWheel(Graphics2D g2, float cx, float cy, float d, Color tireColor) {
        g2.setColor(tireColor);
        g2.fillOval(Math.round(cx), Math.round(cy), Math.round(d), Math.round(d));

        float hubD = Math.max(3.5f, d * 0.40f);
        float hubX = cx + (d - hubD) / 2f;
        float hubY = cy + (d - hubD) / 2f;
        g2.setColor(HUB_ORANGE);
        g2.fillOval(Math.round(hubX), Math.round(hubY), Math.round(hubD), Math.round(hubD));
    }
}