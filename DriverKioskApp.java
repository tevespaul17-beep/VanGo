import javafx.embed.swing.JFXPanel;
import javax.swing.*;

public class DriverKioskApp {
    public static void main(String[] args) {
        new JFXPanel();
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception ignored) {
            }
            new VanGoKiosk(VanGoKiosk.PortalMode.DRIVER).setVisible(true);
        });
    }
}