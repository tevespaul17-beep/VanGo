
import java.awt.*;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.JTableHeader;

public class VanGoModernUI {

    public static final Color NAVY = VanGoTheme.NAVY;
    public static final Color ORANGE = VanGoTheme.ORANGE;
    public static final Color ORANGE_DARK = VanGoTheme.ORANGE_DARK;
    public static final Color ORANGE_SOFT = new Color(0xFFEDD5);
    public static final Color BG = VanGoTheme.BG;
    public static final Color SURFACE = VanGoTheme.SURFACE;
    public static final Color SURFACE_ALT = VanGoTheme.SURFACE_ALT;
    public static final Color BORDER = VanGoTheme.BORDER;
    public static final Color SLATE_100 = new Color(0xF1F5F9);
    public static final Color SLATE_200 = new Color(0xE2E8F0);
    public static final Color SLATE_400 = new Color(0x94A3B8);
    public static final Color TEXT = VanGoTheme.TEXT;
    public static final Color TEXT_MUTED = VanGoTheme.TEXT_SECOND;
    public static final Color SUCCESS = VanGoTheme.GO;
    public static final Color WARNING = VanGoTheme.WARN;
    public static final Color DANGER = VanGoTheme.DANGER;

    private VanGoModernUI() {
    }

    public static Font font(int size, int style) {
        return VanGoTheme.font(size, style);
    }

    public static JPanel createRoundedCard(int radius, int padding) {
        return createRoundedCard(radius, padding, SURFACE, BORDER, 1);
    }

    public static JPanel createRoundedCard(int radius, int padding, Color bg, Color borderColor, int borderThickness) {
        JPanel card = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth();
                int h = getHeight();

                if (radius > 0) {
                    g2.setColor(new Color(15, 23, 42, 8));
                    g2.fill(new RoundRectangle2D.Float(1, 2, w - 2, h - 2, radius, radius));

                    g2.setColor(bg);
                    g2.fill(new RoundRectangle2D.Float(0, 0, w - 1, h - 2, radius, radius));

                    if (borderThickness > 0 && borderColor != null) {
                        g2.setColor(borderColor);
                        g2.setStroke(new BasicStroke(borderThickness));
                        float inset = borderThickness / 2f;
                        g2.draw(new RoundRectangle2D.Float(inset, inset, w - 1 - borderThickness, h - 2 - borderThickness, radius, radius));
                    }
                } else {
                    g2.setColor(bg);
                    g2.fillRect(0, 0, w, h);
                    if (borderThickness > 0 && borderColor != null) {
                        g2.setColor(borderColor);
                        g2.setStroke(new BasicStroke(borderThickness));
                        g2.drawRect(0, 0, w - 1, h - 1);
                    }
                }
                g2.dispose();
            }
        };
        card.setOpaque(false);
        if (padding > 0) {
            card.setBorder(new EmptyBorder(padding, padding, padding, padding));
        }
        return card;
    }

    public static JButton createSecondaryButton(String text) {
        JButton btn = new JButton(text) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(getBackground());
                g2.fill(new RoundRectangle2D.Float(0, 0, getWidth() - 1, getHeight() - 1, 12, 12));
                g2.setColor(SLATE_200);
                g2.setStroke(new BasicStroke(1.2f));
                g2.draw(new RoundRectangle2D.Float(0.6f, 0.6f, getWidth() - 2.2f, getHeight() - 2.2f, 12, 12));
                g2.dispose();
                super.paintComponent(g);
            }
        };
        btn.setFont(font(13, Font.BOLD));
        btn.setForeground(NAVY);
        btn.setBackground(SURFACE);
        btn.setContentAreaFilled(false);
        btn.setFocusPainted(false);
        btn.setBorderPainted(false);
        btn.setOpaque(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.setBorder(new EmptyBorder(10, 22, 10, 22));
        btn.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                btn.setBackground(SURFACE_ALT);
                btn.repaint();
            }

            @Override
            public void mouseExited(MouseEvent e) {
                btn.setBackground(SURFACE);
                btn.repaint();
            }
        });
        return btn;
    }

    public static JTextField createStyledTextField(String placeholder) {
        JTextField field = new JTextField() {
            private boolean focused = false;

            {
                addFocusListener(new FocusAdapter() {
                    @Override
                    public void focusGained(FocusEvent e) {
                        focused = true;
                        repaint();
                    }

                    @Override
                    public void focusLost(FocusEvent e) {
                        focused = false;
                        repaint();
                    }
                });
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth();
                int h = getHeight();

                g2.setColor(isEnabled() ? SURFACE : SLATE_100);
                g2.fill(new RoundRectangle2D.Float(0, 0, w, h, 12, 12));

                g2.setColor(focused ? ORANGE : SLATE_200);
                g2.setStroke(new BasicStroke(focused ? 1.8f : 1.2f));
                g2.draw(new RoundRectangle2D.Float(0.6f, 0.6f, w - 1.2f, h - 1.2f, 12, 12));

                g2.dispose();
                super.paintComponent(g);

                if (getText().isEmpty() && placeholder != null && !placeholder.isEmpty() && !focused) {
                    Graphics2D pg = (Graphics2D) g.create();
                    pg.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                    pg.setColor(SLATE_400);
                    pg.setFont(getFont());
                    Insets ins = getInsets();
                    FontMetrics fm = pg.getFontMetrics();
                    int y = (h - fm.getHeight()) / 2 + fm.getAscent();
                    pg.drawString(placeholder, ins.left + 2, y);
                    pg.dispose();
                }
            }
        };
        field.setOpaque(false);
        field.setFont(font(14, Font.PLAIN));
        field.setForeground(TEXT);
        field.setCaretColor(ORANGE);
        field.setBorder(new EmptyBorder(10, 14, 10, 14));
        return field;
    }

    public static <T> void styleComboBox(JComboBox<T> combo) {
        combo.setFont(font(14, Font.BOLD));
        combo.setForeground(NAVY);
        combo.setBackground(SURFACE);
        combo.setFocusable(false);
        combo.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        combo.setBorder(BorderFactory.createCompoundBorder(
                new javax.swing.border.LineBorder(SLATE_200, 1, true),
                new EmptyBorder(4, 8, 4, 8)
        ));
    }

    public static JLabel addDetailRow(JPanel parent, String label, String value, boolean highlight) {
        JPanel row = new JPanel(new BorderLayout(12, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 32));

        JLabel lblKey = new JLabel(label);
        lblKey.setFont(font(12, Font.PLAIN));
        lblKey.setForeground(TEXT_MUTED);

        JLabel lblVal = new JLabel(value);
        lblVal.setFont(font(highlight ? 14 : 13, Font.BOLD));
        lblVal.setForeground(highlight ? ORANGE : NAVY);
        lblVal.setHorizontalAlignment(SwingConstants.RIGHT);

        row.add(lblKey, BorderLayout.WEST);
        row.add(lblVal, BorderLayout.CENTER);

        parent.add(row);
        parent.add(Box.createRigidArea(new Dimension(0, 6)));
        return lblVal;
    }

    public static void styleTable(JTable table) {
        table.setFont(VanGoTheme.font(13, Font.PLAIN));
        table.setForeground(VanGoTheme.TEXT);
        table.setBackground(Color.WHITE);
        table.setRowHeight(40);
        table.setShowHorizontalLines(true);
        table.setShowVerticalLines(false);
        table.setGridColor(VanGoTheme.BORDER);
        table.setIntercellSpacing(new Dimension(0, 1));
        table.setFillsViewportHeight(true);

        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setRowSelectionAllowed(true);
        table.setColumnSelectionAllowed(false);
        Color selectBg = new Color(0xE2E8F0);
        Color selectFg = VanGoTheme.NAVY;
        table.setSelectionBackground(selectBg);
        table.setSelectionForeground(selectFg);

        DefaultTableCellRenderer rowRenderer = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(
                    JTable t, Object value, boolean isSelected, boolean hasFocus, int row, int col) {
                super.getTableCellRendererComponent(t, value, isSelected, hasFocus, row, col);
                setBorder(new EmptyBorder(0, 12, 0, 12));

                if (isSelected) {
                    setBackground(selectBg);
                    setForeground(selectFg);
                    setFont(VanGoTheme.font(13, Font.BOLD));
                } else {
                    setBackground(row % 2 == 0 ? Color.WHITE : new Color(0xF8FAFC));
                    setForeground(VanGoTheme.TEXT);
                    setFont(col == 0
                            ? VanGoTheme.font(13, Font.BOLD)
                            : VanGoTheme.font(13, Font.PLAIN));
                }
                return this;
            }
        };
        table.setDefaultRenderer(Object.class, rowRenderer);

        JTableHeader header = table.getTableHeader();
        header.setFont(VanGoTheme.font(12, Font.BOLD));
        header.setForeground(VanGoTheme.NAVY);
        header.setBackground(new Color(0xF1F5F9));
        header.setPreferredSize(new Dimension(0, 38));
        header.setReorderingAllowed(false);
    }

    public static JScrollPane wrapTable(JTable table) {
        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(BorderFactory.createLineBorder(BORDER, 1, true));
        scroll.getViewport().setBackground(SURFACE);
        scroll.getVerticalScrollBar().setUnitIncrement(14);
        return scroll;
    }

    private static JDialog createDialogShell(Component parent, String title, String badgeText, Color accentColor, int width, int height) {
        Window owner = parent instanceof Window ? (Window) parent : SwingUtilities.getWindowAncestor(parent);
        JDialog dialog = new JDialog(owner, title, Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setSize(width, height);
        dialog.setMinimumSize(new Dimension(width, height));
        dialog.setLocationRelativeTo(parent);
        dialog.getContentPane().setBackground(BG);
        dialog.getContentPane().setLayout(new BorderLayout(0, 12));

        JPanel top = new JPanel(new BorderLayout(10, 0));
        top.setBackground(SURFACE);
        top.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER),
                new EmptyBorder(14, 20, 14, 20)
        ));

        JPanel titleStack = new JPanel();
        titleStack.setLayout(new BoxLayout(titleStack, BoxLayout.Y_AXIS));
        titleStack.setOpaque(false);

        JLabel badge = new JLabel(badgeText.toUpperCase());
        badge.setFont(font(10, Font.BOLD));
        badge.setForeground(accentColor);

        JLabel lblTitle = new JLabel(title);
        lblTitle.setFont(font(17, Font.BOLD));
        lblTitle.setForeground(NAVY);

        titleStack.add(badge);
        titleStack.add(Box.createRigidArea(new Dimension(0, 2)));
        titleStack.add(lblTitle);
        top.add(titleStack, BorderLayout.CENTER);

        dialog.getContentPane().add(top, BorderLayout.NORTH);
        return dialog;
    }

    public static void info(Component parent, String title, String message) {
        showMessageDialog(parent, title, "INFO", message, SUCCESS);
    }

    public static void warn(Component parent, String title, String message) {
        showMessageDialog(parent, title, "NOTICE", message, WARNING);
    }

    public static void error(Component parent, String title, String message) {
        showMessageDialog(parent, title, "ALERT", message, DANGER);
    }

    private static void showMessageDialog(Component parent, String title, String badge, String message, Color accent) {
        JDialog dialog = createDialogShell(parent, title, badge, accent, 460, 270);

        JPanel body = createRoundedCard(16, 18);
        body.setLayout(new BorderLayout());
        String html = "<html><div style='width:380px; color:#334155; font-size:13px; line-height:1.5;'>"
                + escapeHtml(message) + "</div></html>";
        JLabel lblMsg = new JLabel(html);
        body.add(lblMsg, BorderLayout.CENTER);

        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.setOpaque(false);
        wrapper.setBorder(new EmptyBorder(0, 18, 0, 18));
        wrapper.add(body, BorderLayout.CENTER);

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        footer.setOpaque(false);
        footer.setBorder(new EmptyBorder(0, 18, 16, 18));

        ClarityButton btnOk = new ClarityButton("OK", NAVY, Color.WHITE, NAVY, 13);
        btnOk.setPreferredSize(new Dimension(110, 40));
        btnOk.addActionListener(e -> dialog.dispose());
        footer.add(btnOk);

        dialog.getContentPane().add(wrapper, BorderLayout.CENTER);
        dialog.getContentPane().add(footer, BorderLayout.SOUTH);
        dialog.setVisible(true);
    }

    public static boolean confirm(Component parent, String title, String message, String confirmLabel, String cancelLabel) {
        Window owner = parent instanceof Window w ? w : SwingUtilities.getWindowAncestor(parent);
        JDialog dialog = new JDialog(owner, title, Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);

        final boolean[] result = {false};

        JPanel root = new JPanel(new BorderLayout(0, 14));
        root.setBackground(VanGoTheme.BG);
        root.setBorder(new EmptyBorder(18, 22, 18, 22));

        JLabel badge = new JLabel("CONFIRM");
        badge.setFont(VanGoTheme.font(11, Font.BOLD));
        badge.setForeground(VanGoTheme.ORANGE);

        JLabel heading = new JLabel(title);
        heading.setFont(VanGoTheme.h2());
        heading.setForeground(VanGoTheme.NAVY);

        JPanel header = new JPanel();
        header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
        header.setOpaque(false);
        header.add(badge);
        header.add(Box.createRigidArea(new Dimension(0, 4)));
        header.add(heading);

        JPanel msgCard = createRoundedCard(14, 16);
        msgCard.setLayout(new BorderLayout());

        JTextArea txtMsg = new JTextArea(message);
        txtMsg.setEditable(false);
        txtMsg.setFocusable(false);
        txtMsg.setOpaque(false);
        txtMsg.setLineWrap(true);
        txtMsg.setWrapStyleWord(true);
        txtMsg.setFont(VanGoTheme.font(15, Font.PLAIN));
        txtMsg.setForeground(VanGoTheme.TEXT);
        txtMsg.setColumns(34);
        txtMsg.setBorder(new EmptyBorder(2, 2, 2, 2));
        msgCard.add(txtMsg, BorderLayout.CENTER);

        ClarityButton btnCancel = new ClarityButton(cancelLabel, VanGoTheme.SURFACE, VanGoTheme.NAVY, VanGoTheme.BORDER, 14);
        btnCancel.setPreferredSize(new Dimension(120, 44));
        btnCancel.addActionListener(e -> {
            result[0] = false;
            dialog.dispose();
        });

        ClarityButton btnOk = new ClarityButton(confirmLabel, VanGoTheme.ORANGE, Color.WHITE, VanGoTheme.ORANGE, 14);
        btnOk.setPreferredSize(new Dimension(180, 44));
        btnOk.addActionListener(e -> {
            result[0] = true;
            dialog.dispose();
        });

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        footer.setOpaque(false);
        footer.add(btnCancel);
        footer.add(btnOk);

        root.add(header, BorderLayout.NORTH);
        root.add(msgCard, BorderLayout.CENTER);
        root.add(footer, BorderLayout.SOUTH);

        dialog.setContentPane(root);
        dialog.pack();
        dialog.setMinimumSize(new Dimension(480, dialog.getHeight()));
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
        return result[0];
    }

    public static String promptInput(Component parent, String title, String prompt, String defaultValue) {
        final String[] result = {null};
        JDialog dialog = createDialogShell(parent, title, "INPUT", NAVY, 470, 270);

        JPanel body = createRoundedCard(16, 18);
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));

        JLabel lblPrompt = new JLabel(prompt);
        lblPrompt.setFont(font(13, Font.BOLD));
        lblPrompt.setForeground(NAVY);
        lblPrompt.setAlignmentX(Component.LEFT_ALIGNMENT);

        JTextField txtInput = createStyledTextField("");
        txtInput.setText(defaultValue != null ? defaultValue : "");
        txtInput.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        txtInput.setAlignmentX(Component.LEFT_ALIGNMENT);

        body.add(lblPrompt);
        body.add(Box.createRigidArea(new Dimension(0, 10)));
        body.add(txtInput);

        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.setOpaque(false);
        wrapper.setBorder(new EmptyBorder(0, 18, 0, 18));
        wrapper.add(body, BorderLayout.CENTER);

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 0));
        footer.setOpaque(false);
        footer.setBorder(new EmptyBorder(0, 18, 16, 18));

        JButton btnCancel = createSecondaryButton("Cancel");
        btnCancel.addActionListener(e -> {
            result[0] = null;
            dialog.dispose();
        });

        ClarityButton btnSave = new ClarityButton("Save", ORANGE, Color.WHITE, ORANGE, 13);
        btnSave.setPreferredSize(new Dimension(120, 40));
        btnSave.addActionListener(e -> {
            result[0] = txtInput.getText();
            dialog.dispose();
        });

        footer.add(btnCancel);
        footer.add(btnSave);

        dialog.getContentPane().add(wrapper, BorderLayout.CENTER);
        dialog.getContentPane().add(footer, BorderLayout.SOUTH);
        dialog.setVisible(true);
        return result[0];
    }

    public static boolean promptCustomPanel(Component parent, String title, String badge, JComponent formPanel, String confirmLabel) {
        final boolean[] confirmed = {false};
        JDialog dialog = createDialogShell(parent, title, badge, ORANGE, 490, 460);

        JPanel body = createRoundedCard(16, 18);
        body.setLayout(new BorderLayout());
        formPanel.setOpaque(false);
        body.add(formPanel, BorderLayout.CENTER);

        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.setOpaque(false);
        wrapper.setBorder(new EmptyBorder(0, 18, 0, 18));
        wrapper.add(body, BorderLayout.CENTER);

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 0));
        footer.setOpaque(false);
        footer.setBorder(new EmptyBorder(0, 18, 16, 18));

        JButton btnCancel = createSecondaryButton("Cancel");
        btnCancel.addActionListener(e -> {
            confirmed[0] = false;
            dialog.dispose();
        });

        ClarityButton btnConfirm = new ClarityButton(confirmLabel, ORANGE, Color.WHITE, ORANGE, 13);
        btnConfirm.setPreferredSize(new Dimension(150, 42));
        btnConfirm.addActionListener(e -> {
            confirmed[0] = true;
            dialog.dispose();
        });

        footer.add(btnCancel);
        footer.add(btnConfirm);

        dialog.getContentPane().add(wrapper, BorderLayout.CENTER);
        dialog.getContentPane().add(footer, BorderLayout.SOUTH);
        dialog.setVisible(true);
        return confirmed[0];
    }

    private static String escapeHtml(String text) {
        if (text == null) {
            return "";
        }
        return text
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\n", "<br>");
    }
}
