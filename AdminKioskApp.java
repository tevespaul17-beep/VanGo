import javafx.embed.swing.JFXPanel;
import javax.swing.*;

public class AdminKioskApp {
    public static void main(String[] args) {
        new JFXPanel();
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception ignored) {
            }
            new VanGoKiosk(VanGoKiosk.PortalMode.ADMIN).setVisible(true);
        });
    }
}