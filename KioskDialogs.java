import java.awt.*;
import java.awt.print.Printable;
import java.awt.print.PrinterException;
import java.awt.print.PrinterJob;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

public final class KioskDialogs {

    private KioskDialogs() {}

    public static JDialog createAutoDialog(
            Component ownerComp,
            String title,
            String badgeText,
            JComponent bodyComponent,
            List<JButton> buttons,
            int minWidth,
            int maxWidth
    ) {
        Window owner = (ownerComp instanceof Window w)
                ? w
                : SwingUtilities.getWindowAncestor(ownerComp);
        JDialog dialog = new JDialog(owner, title, Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);

        JPanel root = new JPanel(new BorderLayout(0, 14));
        root.setBackground(VanGoTheme.SURFACE);
        root.setBorder(new EmptyBorder(22, 24, 20, 24));

        JPanel header = new JPanel();
        header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
        header.setOpaque(false);

        if (badgeText != null && !badgeText.trim().isEmpty()) {
            JLabel badge = new JLabel(badgeText.trim().toUpperCase());
            badge.setFont(VanGoTheme.font(11, Font.BOLD));
            badge.setForeground(VanGoTheme.ORANGE);
            badge.setAlignmentX(Component.LEFT_ALIGNMENT);
            header.add(badge);
            header.add(Box.createRigidArea(new Dimension(0, 4)));
        }

        JLabel heading = new JLabel(title);
        heading.setFont(VanGoTheme.font(22, Font.BOLD));
        heading.setForeground(VanGoTheme.NAVY);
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
        int targetW = Math.max(minWidth, Math.min(dialog.getPreferredSize().width, allowedMaxW));

        root.setPreferredSize(null);
        root.setSize(new Dimension(targetW, 10000));
        dialog.pack();

        int finalW = Math.max(minWidth, Math.min(dialog.getPreferredSize().width, allowedMaxW));
        int finalH = Math.min(dialog.getPreferredSize().height, allowedMaxH);

        root.setPreferredSize(new Dimension(finalW, finalH));
        dialog.setSize(finalW, finalH);
        dialog.setLocationRelativeTo(ownerComp);
        return dialog;
    }

    public static JComponent createWrappingMessageBox(String message, int innerWidth) {
        JTextArea textArea = new JTextArea(message);
        textArea.setEditable(false);
        textArea.setFocusable(false);
        textArea.setLineWrap(true);
        textArea.setWrapStyleWord(true);
        textArea.setOpaque(false);
        textArea.setForeground(VanGoTheme.TEXT);
        textArea.setFont(VanGoTheme.font(13, Font.PLAIN));
        textArea.setBorder(new EmptyBorder(4, 2, 4, 2));
        textArea.setSize(new Dimension(innerWidth, Short.MAX_VALUE));
        textArea.setPreferredSize(new Dimension(innerWidth, Math.max(36, textArea.getPreferredSize().height)));

        JPanel box = VanGoModernUI.createRoundedCard(14, 14, VanGoTheme.SURFACE_ALT, VanGoTheme.BORDER, 1);
        box.setLayout(new BorderLayout());
        box.add(textArea, BorderLayout.CENTER);
        return box;
    }

    public static boolean confirm(Component owner, String title, String message, String confirmText, String cancelText) {
        final boolean[] confirmed = {false};
        JComponent msgBox = createWrappingMessageBox(message, 460);

        ClarityButton btnCancel = new ClarityButton(cancelText, VanGoTheme.SURFACE, VanGoTheme.NAVY, VanGoTheme.BORDER, 13);
        btnCancel.setPreferredSize(new Dimension(130, 42));

        ClarityButton btnConfirm = new ClarityButton(confirmText, VanGoTheme.ORANGE, Color.WHITE, VanGoTheme.ORANGE, 13);
        btnConfirm.setPreferredSize(new Dimension(175, 42));

        JDialog dialog = createAutoDialog(owner, title, "CONFIRM", msgBox, Arrays.asList(btnCancel, btnConfirm), 430, 580);
        btnCancel.addActionListener(e -> dialog.dispose());
        btnConfirm.addActionListener(e -> {
            confirmed[0] = true;
            dialog.dispose();
        });
        dialog.setVisible(true);
        return confirmed[0];
    }

    public static void info(Component owner, String title, String message) {
        message(owner, title, "INFO", message, VanGoTheme.NAVY);
    }

    public static void warn(Component owner, String title, String message) {
        message(owner, title, "NOTICE", message, VanGoTheme.WARN);
    }

    public static void error(Component owner, String title, String message) {
        message(owner, title, "ALERT", message, VanGoTheme.DANGER);
    }

    private static void message(Component owner, String title, String badge, String message, Color accent) {
        JComponent msgBox = createWrappingMessageBox(message, 460);
        ClarityButton btnOk = new ClarityButton("OK", accent, Color.WHITE, accent, 13);
        btnOk.setPreferredSize(new Dimension(120, 40));

        JDialog dialog = createAutoDialog(owner, title, badge, msgBox, Collections.singletonList(btnOk), 410, 580);
        btnOk.addActionListener(e -> dialog.dispose());
        dialog.setVisible(true);
    }

    public static String input(Component owner, String title, String prompt, String defaultValue) {
        final String[] result = {null};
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
        lblPrompt.setForeground(VanGoTheme.NAVY);
        lblPrompt.setSize(new Dimension(440, Short.MAX_VALUE));
        lblPrompt.setPreferredSize(new Dimension(440, Math.max(24, lblPrompt.getPreferredSize().height)));
        lblPrompt.setAlignmentX(Component.LEFT_ALIGNMENT);

        JTextField field = VanGoModernUI.createStyledTextField("");
        field.setText(defaultValue != null ? defaultValue : "");
        field.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        field.setPreferredSize(new Dimension(440, 42));
        field.setAlignmentX(Component.LEFT_ALIGNMENT);

        wrapper.add(lblPrompt);
        wrapper.add(Box.createRigidArea(new Dimension(0, 10)));
        wrapper.add(field);

        JPanel card = VanGoModernUI.createRoundedCard(14, 14, VanGoTheme.SURFACE_ALT, VanGoTheme.BORDER, 1);
        card.setLayout(new BorderLayout());
        card.add(wrapper, BorderLayout.CENTER);

        ClarityButton btnCancel = new ClarityButton("Cancel", VanGoTheme.SURFACE, VanGoTheme.NAVY, VanGoTheme.BORDER, 13);
        btnCancel.setPreferredSize(new Dimension(120, 42));

        ClarityButton btnSave = new ClarityButton("Save", VanGoTheme.ORANGE, Color.WHITE, VanGoTheme.ORANGE, 13);
        btnSave.setPreferredSize(new Dimension(140, 42));

        JDialog dialog = createAutoDialog(owner, title, "INPUT", card, Arrays.asList(btnCancel, btnSave), 430, 560);
        btnCancel.addActionListener(e -> dialog.dispose());
        btnSave.addActionListener(e -> {
            result[0] = field.getText();
            dialog.dispose();
        });
        field.addActionListener(e -> btnSave.doClick());
        dialog.setVisible(true);
        return result[0];
    }

    public static boolean panelDialog(Component owner, String title, String badge, JComponent contentComp, String confirmText) {
        final boolean[] accepted = {false};

        JScrollPane scroll = new JScrollPane(contentComp);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(16);

        Dimension pref = contentComp.getPreferredSize();
        int viewW = Math.max(400, Math.min(pref.width + 24, 540));
        int viewH = Math.max(120, Math.min(pref.height + 16, 420));
        scroll.setPreferredSize(new Dimension(viewW, viewH));

        ClarityButton btnCancel = new ClarityButton("Cancel", VanGoTheme.SURFACE, VanGoTheme.NAVY, VanGoTheme.BORDER, 13);
        btnCancel.setPreferredSize(new Dimension(120, 42));

        ClarityButton btnConfirm = new ClarityButton(confirmText, VanGoTheme.ORANGE, Color.WHITE, VanGoTheme.ORANGE, 13);
        btnConfirm.setPreferredSize(new Dimension(150, 42));

        JDialog dialog = createAutoDialog(owner, title, badge, scroll, Arrays.asList(btnCancel, btnConfirm), viewW + 64, 640);
        btnCancel.addActionListener(e -> dialog.dispose());
        btnConfirm.addActionListener(e -> {
            accepted[0] = true;
            dialog.dispose();
        });
        dialog.setVisible(true);
        return accepted[0];
    }

    public static void showBoardingPassGenerated(
            Component owner,
            String referenceNo,
            String vanDestination,
            String dropOffStop,
            List<Integer> selectedSeats,
            double totalFare
    ) {
        String effectiveStop = (dropOffStop != null && !dropOffStop.isBlank()) ? dropOffStop : vanDestination;
        String stopDisplay = (vanDestination != null && !vanDestination.isBlank() && !vanDestination.equalsIgnoreCase(effectiveStop))
                ? (vanDestination + " -> " + effectiveStop)
                : ("Ormoc City -> " + effectiveStop);

        String body = "Reference Number: " + referenceNo + "\n"
                + "Drop-Off Stop: " + stopDisplay + "\n"
                + "Seats: " + selectedSeats + "\n"
                + "Total Due: P" + String.format("%.2f", totalFare);

        JComponent infoBox = createWrappingMessageBox(body, 440);
        ClarityButton btnOk = new ClarityButton("OK", VanGoTheme.NAVY, Color.WHITE, VanGoTheme.ORANGE, 13);
        btnOk.setPreferredSize(new Dimension(110, 40));

        JDialog dialog = createAutoDialog(owner, "Boarding Pass Generated", "INFO", infoBox, Collections.singletonList(btnOk), 460, 560);
        btnOk.addActionListener(e -> dialog.dispose());
        dialog.setVisible(true);
    }

    public static void showReceiptAndPrint(
            Component owner,
            String referenceNo,
            String destination,
            String dropOffStop,
            String corridorText,
            String vehicleText,
            String driverText,
            List<Integer> seats,
            double unitFare,
            double totalAmount,
            String status,
            String extraNotice
    ) {
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        String receiptText =
                "============================================\n"
                + "           VANGO EXPRESS TERMINAL\n"
                + "            BOARDING PASS RECEIPT\n"
                + "============================================\n"
                + "Ref No       : " + referenceNo + "\n"
                + "Issued At    : " + timestamp + "\n"
                + "Origin       : Ormoc City Terminal\n"
                + "Route Van    : Ormoc City -> " + destination + "\n"
                + "Drop-Off     : " + dropOffStop + "\n"
                + "Corridor     : " + corridorText + "\n"
                + "Vehicle      : " + vehicleText + "\n"
                + "Driver       : " + driverText + "\n"
                + "Seats (" + seats.size() + ")    : " + seats + "\n"
                + "Fare / Seat  : P" + String.format("%.2f", unitFare) + "\n"
                + "--------------------------------------------\n"
                + "TOTAL FARE   : P" + String.format("%.2f", totalAmount) + "\n"
                + "STATUS       : " + status + "\n"
                + "============================================\n"
                + "Present this boarding pass at the counter."
                + (extraNotice != null ? extraNotice : "");

        JTextArea area = new JTextArea(receiptText);
        area.setEditable(false);
        area.setFocusable(false);
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        area.setForeground(VanGoTheme.TEXT);
        area.setBackground(VanGoTheme.SURFACE_ALT);
        area.setBorder(new EmptyBorder(14, 16, 14, 16));

        JPanel card = VanGoModernUI.createRoundedCard(14, 12, VanGoTheme.SURFACE_ALT, VanGoTheme.BORDER, 1);
        card.setLayout(new BorderLayout());
        card.add(area, BorderLayout.CENTER);

        ClarityButton btnReprint = new ClarityButton("Print Again", VanGoTheme.SURFACE, VanGoTheme.NAVY, VanGoTheme.BORDER, 13);
        btnReprint.setPreferredSize(new Dimension(130, 42));
        btnReprint.addActionListener(e -> printComponent(area));

        ClarityButton btnDone = new ClarityButton("Done", VanGoTheme.ORANGE, Color.WHITE, VanGoTheme.ORANGE, 13);
        btnDone.setPreferredSize(new Dimension(140, 42));

        JDialog dialog = createAutoDialog(owner, "Boarding Pass Receipt", "AUTO-PRINTING RECEIPT", card, Arrays.asList(btnReprint, btnDone), 480, 600);
        btnDone.addActionListener(e -> dialog.dispose());

        SwingUtilities.invokeLater(() -> printComponent(area));
        dialog.setVisible(true);
    }

    public static void printComponent(JComponent target) {
        try {
            PrinterJob job = PrinterJob.getPrinterJob();
            job.setJobName("VanGO Boarding Receipt");
            job.setPrintable((graphics, pageFormat, pageIndex) -> {
                if (pageIndex > 0) return Printable.NO_SUCH_PAGE;
                Graphics2D g2 = (Graphics2D) graphics;
                g2.translate(pageFormat.getImageableX(), pageFormat.getImageableY());
                double scale = Math.min(
                        1.0,
                        Math.min(
                                pageFormat.getImageableWidth() / Math.max(1, target.getWidth()),
                                pageFormat.getImageableHeight() / Math.max(1, target.getHeight())
                        )
                );
                g2.scale(scale, scale);
                target.printAll(g2);
                return Printable.PAGE_EXISTS;
            });
            if (job.getPrintService() != null) {
                job.print();
            }
        } catch (PrinterException | HeadlessException ex) {
            System.err.println("Receipt print skipped: " + ex.getMessage());
        }
    }
}