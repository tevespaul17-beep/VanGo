import java.awt.*;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;
import javax.swing.*;

public final class AdminAuthDialog {

    private static final Preferences PREFS = Preferences.userRoot().node("vango_admin_portal");
    private static final String KEY_PASSWORD = "admin_password";
    private static final String DEFAULT_PASSWORD = "admin";

    private AdminAuthDialog() {}

    public static String getStoredPassword() {
        String stored = PREFS.get(KEY_PASSWORD, DEFAULT_PASSWORD);
        return (stored == null || stored.isBlank()) ? DEFAULT_PASSWORD : stored.trim();
    }

    public static boolean verifyPassword(char[] input) {
        if (input == null) return false;
        String entered = new String(input).trim();
        return getStoredPassword().equals(entered);
    }

    public static void setStoredPassword(String newPassword) {
        if (newPassword != null && !newPassword.isBlank()) {
            PREFS.put(KEY_PASSWORD, newPassword.trim());
            try {
                PREFS.flush();
            } catch (BackingStoreException ignored) {
            }
        }
    }

    public static void promptChangePassword(Component parent) {
        JPasswordField txtCur = new JPasswordField();
        JPasswordField txtNew = new JPasswordField();
        JPasswordField txtConfirm = new JPasswordField();

        txtCur.setFont(VanGoTheme.font(14, Font.PLAIN));
        txtNew.setFont(VanGoTheme.font(14, Font.PLAIN));
        txtConfirm.setFont(VanGoTheme.font(14, Font.PLAIN));

        JPanel form = new JPanel();
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));

        JLabel lblCur = new JLabel("Current Password:");
        lblCur.setFont(VanGoTheme.font(12, Font.BOLD));
        lblCur.setForeground(VanGoTheme.NAVY);

        JLabel lblNew = new JLabel("New Password:");
        lblNew.setFont(VanGoTheme.font(12, Font.BOLD));
        lblNew.setForeground(VanGoTheme.NAVY);

        JLabel lblConf = new JLabel("Confirm New Password:");
        lblConf.setFont(VanGoTheme.font(12, Font.BOLD));
        lblConf.setForeground(VanGoTheme.NAVY);

        form.add(lblCur);
        form.add(Box.createRigidArea(new Dimension(0, 4)));
        form.add(txtCur);
        form.add(Box.createRigidArea(new Dimension(0, 10)));
        form.add(lblNew);
        form.add(Box.createRigidArea(new Dimension(0, 4)));
        form.add(txtNew);
        form.add(Box.createRigidArea(new Dimension(0, 10)));
        form.add(lblConf);
        form.add(Box.createRigidArea(new Dimension(0, 4)));
        form.add(txtConfirm);

        if (!KioskDialogs.panelDialog(parent, "Change Admin Password", "SECURITY", form, "Update Password")) {
            return;
        }

        String cur = new String(txtCur.getPassword()).trim();
        String next = new String(txtNew.getPassword()).trim();
        String conf = new String(txtConfirm.getPassword()).trim();

        if (!getStoredPassword().equals(cur)) {
            KioskDialogs.error(parent, "Invalid Password", "Current password is incorrect.");
            return;
        }
        if (next.isBlank() || !next.equals(conf)) {
            KioskDialogs.warn(parent, "Mismatch", "New password cannot be empty and must match confirmation.");
            return;
        }

        setStoredPassword(next);
        KioskDialogs.info(parent, "Password Updated", "Administrator password has been updated.");
    }
}