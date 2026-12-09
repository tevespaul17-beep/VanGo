import java.util.*;

/**
 * Canonical road corridors for VanGo terminal trips.
 * Origin is always Ormoc City (terminal hub).
 * Order matters: index 0 is Ormoc, last index is the destination.
 */
public final class RouteCorridor {

    private static final String HUB = "Ormoc City";

    private static final Map<String, List<String>> CORRIDORS = new LinkedHashMap<>();
    // Alternative corridors (driver may pick) - optional
    private static final Map<String, Map<String, List<String>>> ALTERNATIVES = new LinkedHashMap<>();

    static {
        // 1. Ormoc to Maasin
        add("Maasin City",          "Ormoc City", "Albuera", "Baybay City", "Inopacan", "Hindang", "Hilongos", "Bato", "Matalom", "Maasin City");
        add("Bato",                 "Ormoc City", "Albuera", "Baybay City", "Inopacan", "Hindang", "Hilongos", "Bato");
        add("Hilongos",             "Ormoc City", "Albuera", "Baybay City", "Inopacan", "Hindang", "Hilongos");
        add("Hindang",              "Ormoc City", "Albuera", "Baybay City", "Inopacan", "Hindang");
        add("Inopacan",             "Ormoc City", "Albuera", "Baybay City", "Inopacan");
        add("Baybay City",          "Ormoc City", "Albuera", "Baybay City");
        add("Matalom",              "Ormoc City", "Albuera", "Baybay City", "Inopacan", "Hindang", "Hilongos", "Bato", "Matalom");
        add("Albuera",              "Ormoc City", "Albuera");

        // 2. Ormoc to Tacloban
        add("Tacloban City",        "Ormoc City", "Kananga", "Capoocan", "Carigara", "Tunga", "Jaro", "Alangalang", "Santa Fe", "Palo", "Tacloban City");
        add("Palo",                 "Ormoc City", "Kananga", "Capoocan", "Carigara", "Tunga", "Jaro", "Alangalang", "Santa Fe", "Palo");
        add("Tanauan",              "Ormoc City", "Kananga", "Capoocan", "Carigara", "Tunga", "Jaro", "Alangalang", "Santa Fe", "Palo", "Tanauan");

        // 3. Ormoc to Naval
        add("Naval",                "Ormoc City", "Kananga", "Capoocan", "Leyte", "Biliran", "Naval");
        add("Palompon",             "Ormoc City", "Merida", "Isabel", "Palompon");

        // 4. Ormoc to Sogod (Southern Leyte corridor)
        add("Sogod",                "Ormoc City", "Albuera", "Baybay City", "Inopacan", "Hindang", "Hilongos", "Bato", "Bontoc", "Sogod");
        add("Sogod (So. Leyte)",    "Ormoc City", "Albuera", "Baybay City", "Inopacan", "Hindang", "Hilongos", "Bato", "Bontoc", "Sogod");
        add("Libagon",              "Ormoc City", "Albuera", "Baybay City", "Inopacan", "Hindang", "Hilongos", "Bato", "Bontoc", "Sogod", "Libagon");
        add("Saint Bernard",        "Ormoc City", "Albuera", "Baybay City", "Inopacan", "Hindang", "Hilongos", "Bato", "Bontoc", "Sogod", "Libagon", "Saint Bernard");
        add("San Juan (So. Leyte)", "Ormoc City", "Albuera", "Baybay City", "Inopacan", "Hindang", "Hilongos", "Bato", "Bontoc", "Sogod", "Libagon", "Saint Bernard", "San Juan");
        add("Hinundayan",           "Ormoc City", "Albuera", "Baybay City", "Inopacan", "Hindang", "Hilongos", "Bato", "Bontoc", "Sogod", "Libagon", "Saint Bernard", "San Juan", "Hinundayan");
        add("Hinunangan",           "Ormoc City", "Albuera", "Baybay City", "Inopacan", "Hindang", "Hilongos", "Bato", "Bontoc", "Sogod", "Libagon", "Saint Bernard", "San Juan", "Hinundayan", "Hinunangan");
    }

    private static void add(String destination, String... path) {
        CORRIDORS.put(destination, Collections.unmodifiableList(Arrays.asList(path)));
    }

    private static List<String> findCorridorIgnoreCase(String destination) {
        if (destination == null) {
            return null;
        }
        String trimmed = destination.trim();
        if (CORRIDORS.containsKey(trimmed)) {
            return CORRIDORS.get(trimmed);
        }
        for (Map.Entry<String, List<String>> entry : CORRIDORS.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(trimmed)) {
                return entry.getValue();
            }
        }
        return null;
    }

    /** Returns the canonical ordered corridor from Ormoc to destination. */
    public static List<String> getCanonicalRoute(String destination) {
        if (destination == null || destination.trim().isEmpty()) {
            return Collections.singletonList(HUB);
        }
        List<String> c = findCorridorIgnoreCase(destination);
        if (c != null) {
            return new ArrayList<>(c);
        }
        // Fallback: Ormoc -> destination
        return new ArrayList<>(Arrays.asList(HUB, destination.trim()));
    }

    /** Trims an ordered corridor to stop at the selected drop-off waypoint. */
    public static List<String> trimCorridorToWaypoint(List<String> corridor, String waypoint) {
        if (corridor == null || corridor.isEmpty()) {
            return Collections.emptyList();
        }
        if (waypoint == null || waypoint.trim().isEmpty()
                || waypoint.equalsIgnoreCase(HUB)
                || waypoint.equalsIgnoreCase("Ormoc")) {
            return new ArrayList<>(corridor);
        }

        String target = waypoint.trim();
        String normalizedTarget = shortName(target);
        int matchIdx = -1;

        for (int i = 0; i < corridor.size(); i++) {
            String stop = corridor.get(i);
            if (stop.equalsIgnoreCase(target) || shortName(stop).equalsIgnoreCase(normalizedTarget)) {
                matchIdx = i;
                break;
            }
        }

        if (matchIdx >= 0) {
            return new ArrayList<>(corridor.subList(0, matchIdx + 1));
        }

        List<String> appended = new ArrayList<>(corridor);
        appended.add(target);
        return appended;
    }

    /** True if the destination has a predefined corridor. */
    public static boolean hasCorridor(String destination) {
        return findCorridorIgnoreCase(destination) != null;
    }

    /** All destinations that have corridors (for the dropdown). */
    public static Set<String> getKnownDestinations() {
        return Collections.unmodifiableSet(CORRIDORS.keySet());
    }

    /**
     * Driver-facing option list: canonical first, then detour variants if any.
     */
    public static List<String> getRouteOptionsForDriver(String destination) {
        List<String> opts = new ArrayList<>();
        opts.add("Suggested Corridor");
        Map<String, List<String>> alts = ALTERNATIVES.get(destination);
        if (alts != null) {
            opts.addAll(alts.keySet());
        }
        opts.add("Custom");
        return opts;
    }

    /** Look up an alternative corridor by name, or null. */
    public static List<String> getAlternativeRoute(String destination, String optionName) {
        Map<String, List<String>> alts = ALTERNATIVES.get(destination);
        if (alts == null) {
            return null;
        }
        return alts.get(optionName);
    }

    /** Breadcrumb string, e.g. "Ormoc › Albuera › Baybay › …". */
    public static String breadcrumb(String destination) {
        List<String> path = getCanonicalRoute(destination);
        return breadcrumb(path);
    }

    /** Breadcrumb for an explicit route list. */
    public static String breadcrumb(List<String> route) {
        if (route == null || route.isEmpty()) {
            return "(no route)";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < route.size(); i++) {
            if (i > 0) {
                sb.append(" › ");
            }
            sb.append(shortName(route.get(i)));
        }
        return sb.toString();
    }

    private static String shortName(String name) {
        if (name == null) {
            return "";
        }
        return name.replace(" City", "").replace(" (So. Leyte)", "").trim();
    }

    private RouteCorridor() {}
}