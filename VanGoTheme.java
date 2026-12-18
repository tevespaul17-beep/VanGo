import java.awt.Color;
import java.awt.Font;

public final class VanGoTheme {

    public static final Color BG = new Color(0xF8FAFC);
    public static final Color SURFACE = new Color(0xFFFFFF);
    public static final Color SURFACE_ALT = new Color(0xF1F5F9);
    public static final Color BORDER = new Color(0xE2E8F0);

    public static final Color NAVY = new Color(0x0F172A);
    public static final Color NAVY_DARK = new Color(0x090D16);
    public static final Color CYAN = new Color(0x0284C7);
    public static final Color GREEN = new Color(0x16A34A);
    public static final Color ORANGE = new Color(0xFF6B00);
    public static final Color ORANGE_DARK = new Color(0xC2410C);

    public static final Color TEXT = new Color(0x0F172A);
    public static final Color TEXT_SECOND = new Color(0x475569);
    public static final Color TEXT_TERT = new Color(0x64748B);

    public static final Color GO = new Color(0x16A34A);
    public static final Color GO_BG = new Color(0xDCFCE7);
    public static final Color WARN = new Color(0xD97706);
    public static final Color WARN_BG = new Color(0xFEF3C7);
    public static final Color DANGER = new Color(0xDC2626);

    // Seat map colors
    public static final Color SEAT_AVAILABLE = new Color(0xEFF6FF);
    public static final Color SEAT_SELECTED = new Color(0xFF6B00);
    public static final Color SEAT_BOOKED = new Color(0xFEE2E2);
    public static final Color SEAT_JUMP = new Color(0xFEF3C7);
    public static final Color SEAT_DRIVER = new Color(0xE2E8F0);

    private static final String FONT_FAMILY = "SansSerif";

    private VanGoTheme() {
    }

    public static Font font(int size, int style) {
        return new Font(FONT_FAMILY, style, size);
    }

    public static Font body() {
        return new Font(FONT_FAMILY, Font.PLAIN, 16);
    }

    public static Font h2() {
        return new Font(FONT_FAMILY, Font.BOLD, 24);
    }

    public static Font h3() {
        return new Font(FONT_FAMILY, Font.BOLD, 17);
    }
}