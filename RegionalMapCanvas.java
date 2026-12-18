import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.io.File;
import java.net.URL;
import java.util.List;
import java.util.function.Consumer;
import javafx.application.Platform;
import javafx.concurrent.Worker;
import javafx.embed.swing.JFXPanel;
import javafx.scene.Scene;
import javafx.scene.web.WebEngine;
import javafx.scene.web.WebView;
import javax.swing.SwingUtilities;
import netscape.javascript.JSObject;

public class RegionalMapCanvas extends JFXPanel {

    private final Consumer<String> onDestinationPicked;
    private WebEngine webEngine;
    private JSObject bridge;
    private volatile boolean initialized = false;
    private volatile boolean disposed = false;

    private String pendingDest = "";
    private String pendingWaypoint = "";
    private List<String> pendingCorridor = null;

    public RegionalMapCanvas(Consumer<String> onDestinationPicked) {
        this.onDestinationPicked = onDestinationPicked;

        addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                refreshMapLayout();
            }

            @Override
            public void componentShown(ComponentEvent e) {
                refreshMapLayout();
            }
        });

        Platform.runLater(() -> {
            if (disposed) return;
            WebView webView = new WebView();
            webEngine = webView.getEngine();
            setScene(new Scene(webView));
            webEngine.setJavaScriptEnabled(true);

            webEngine.getLoadWorker().stateProperty().addListener((obs, oldState, newState) -> {
                if (disposed) return;
                if (newState == Worker.State.SUCCEEDED) {
                    try {
                        Object win = webEngine.executeScript("window");
                        if (win instanceof JSObject jsWin) {
                            bridge = jsWin;
                            bridge.setMember("javaBridge", new JavaBridge());
                        }
                    } catch (Exception ex) {
                        System.err.println("Bridge binding failed: " + ex.getMessage());
                    }
                    initialized = true;
                    flushPendingRoute();
                    runJs("if (window.syncMapSize) window.syncMapSize();");
                }
            });

            loadMapHtml();
        });
    }

    private void loadMapHtml() {
        URL resourceUrl = RegionalMapCanvas.class.getResource("/map2.html");
        if (resourceUrl != null) {
            webEngine.load(resourceUrl.toExternalForm());
            return;
        }
        File[] candidates = {
            new File("map2.html"),
            new File("VanGo", "map2.html"),
            new File("out", "map2.html")
        };
        for (File f : candidates) {
            if (f.exists() && f.isFile()) {
                webEngine.load(f.toURI().toString());
                return;
            }
        }
        webEngine.loadContent("<html><body style='font-family:sans-serif;padding:20px;color:#b91c1c;'><h3>Unable to locate map2.html</h3></body></html>");
    }

    public void setCorridorAndWaypoint(String dest, String waypoint) {
        pendingDest = dest != null ? dest : "";
        pendingWaypoint = (waypoint != null && !waypoint.equalsIgnoreCase("Ormoc City")) ? waypoint : "";
        pendingCorridor = RouteCorridor.getCanonicalRoute(pendingDest);
        if (initialized && !disposed) {
            applyRouteNow();
        }
    }

    public void refreshMapLayout() {
        if (!initialized || disposed) return;
        runJs("if (window.syncMapSize) window.syncMapSize();");
        flushPendingRoute();
    }

    public void disposeMap() {
        disposed = true;
        initialized = false;
        Platform.runLater(() -> {
            if (webEngine != null) {
                try {
                    webEngine.getLoadWorker().cancel();
                    webEngine.load(null);
                } catch (Exception ignored) {
                }
            }
        });
    }

    private void flushPendingRoute() {
        if (!pendingDest.isEmpty()) {
            applyRouteNow();
        }
    }

    private void applyRouteNow() {
        if (pendingDest.isBlank()) return;
        List<String> fullRoute = (pendingCorridor != null && !pendingCorridor.isEmpty())
                ? pendingCorridor
                : RouteCorridor.getCanonicalRoute(pendingDest);
        List<String> trimmed = RouteCorridor.trimCorridorToWaypoint(fullRoute, pendingWaypoint);

        runJs("if (window.updateCorridorRoute) {"
                + "  window.updateCorridorRoute('" + js(pendingDest) + "', '" + js(pendingWaypoint) + "', "
                + toJsArray(fullRoute) + ", " + toJsArray(trimmed) + ");"
                + "} else if (window.previewCustomRoute) {"
                + "  window.previewCustomRoute(" + toJsArray(trimmed) + ");"
                + "}");
    }

    private void runJs(String script) {
        if (disposed) return;
        Platform.runLater(() -> {
            if (disposed || webEngine == null || webEngine.getLoadWorker().getState() != Worker.State.SUCCEEDED) return;
            try {
                webEngine.executeScript(script);
            } catch (Exception ex) {
                System.err.println("Map JS error: " + ex.getMessage());
            }
        });
    }

    private static String toJsArray(List<String> stops) {
        StringBuilder sb = new StringBuilder("[");
        if (stops != null) {
            for (int i = 0; i < stops.size(); i++) {
                if (i > 0) sb.append(",");
                sb.append("'").append(js(stops.get(i))).append("'");
            }
        }
        return sb.append("]").toString();
    }

    private static String js(String value) {
        return value == null ? "" : value.replace("\\", "\\\\").replace("'", "\\'");
    }

    public class JavaBridge {
        public void onDestinationPicked(String name) {
            if (disposed || name == null || name.isBlank()
                    || name.equalsIgnoreCase("Ormoc City") || name.equalsIgnoreCase("Ormoc")) {
                return;
            }
            if (onDestinationPicked != null) {
                SwingUtilities.invokeLater(() -> onDestinationPicked.accept(name.trim()));
            }
        }
    }
}