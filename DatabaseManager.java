
import java.sql.*;
import java.util.*;
import javax.swing.JOptionPane;

public class DatabaseManager {

    private static final String URL
            = "jdbc:mysql://localhost:3306/vango_kiosk?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Manila";
    private static final String USER = "root";
    private static final String PASS = "";

    private static Connection getConnection() throws SQLException {
        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
        } catch (ClassNotFoundException ignored) {
            try {
                Class.forName("org.mariadb.jdbc.Driver");
            } catch (ClassNotFoundException ex) {
                throw new SQLException("No MySQL or MariaDB JDBC driver found in lib/ folder.", ex);
            }
        }
        return DriverManager.getConnection(URL, USER, PASS);
    }

    private static void showDbError(String title, Exception ex) {
        String msg = (ex.getMessage() != null && !ex.getMessage().isEmpty())
                ? ex.getMessage()
                : ex.toString();
        JOptionPane.showMessageDialog(null, msg, title, JOptionPane.ERROR_MESSAGE);
    }

    public static boolean hasExistingData() {
        String sql = "SELECT COUNT(*) FROM drivers";
        try (Connection conn = getConnection(); Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            if (rs.next()) {
                return rs.getInt(1) > 0;
            }
        } catch (SQLException ex) {
            showDbError("Database Check Failed", ex);
        }
        return false;
    }

    public static void saveAll(
            List<VanGoKiosk.Driver> drivers,
            List<VanGoKiosk.Van> vans,
            Map<String, Double> stopFares,
            List<VanGoKiosk.Schedule> schedules,
            VanGoKiosk.DriverQueue driverQueue,
            Map<String, String> queueDates,
            Map<String, VanGoKiosk.Booking> bookings
    ) {
        try (Connection conn = getConnection()) {
            conn.setAutoCommit(false);

            try {
                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO drivers (id, name, license_no, phone) VALUES (?, ?, ?, ?) "
                        + "ON DUPLICATE KEY UPDATE name=VALUES(name), license_no=VALUES(license_no), phone=VALUES(phone)")) {
                    for (VanGoKiosk.Driver d : drivers) {
                        ps.setString(1, d.getId());
                        ps.setString(2, d.getName());
                        ps.setString(3, d.getLicenseNo());
                        ps.setString(4, d.getPhone());
                        ps.addBatch();
                    }
                    ps.executeBatch();
                }

                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO vans (id, model, plate_number, capacity, driver_id, image_path, trips_completed_today) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?) "
                        + "ON DUPLICATE KEY UPDATE model=VALUES(model), plate_number=VALUES(plate_number), "
                        + "capacity=VALUES(capacity), driver_id=VALUES(driver_id), image_path=VALUES(image_path), "
                        + "trips_completed_today=VALUES(trips_completed_today)")) {
                    for (VanGoKiosk.Van v : vans) {
                        ps.setString(1, v.getId());
                        ps.setString(2, v.getModel());
                        ps.setString(3, v.getPlateNumber());
                        ps.setInt(4, v.getCapacity());
                        ps.setString(5, v.getDriver() != null ? v.getDriver().getId() : null);
                        ps.setString(6, v.getLayoutImagePath());
                        ps.setInt(7, v.getTripsCompleted());
                        ps.addBatch();
                    }
                    ps.executeBatch();
                }

                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO stop_fares (stop_name, fare) VALUES (?, ?) "
                        + "ON DUPLICATE KEY UPDATE fare=VALUES(fare)")) {
                    for (Map.Entry<String, Double> e : stopFares.entrySet()) {
                        ps.setString(1, e.getKey());
                        ps.setDouble(2, e.getValue());
                        ps.addBatch();
                    }
                    ps.executeBatch();
                }

                try (PreparedStatement psSched = conn.prepareStatement(
                        "INSERT INTO schedules (id, destination, departure_time, fare, van_id, state, "
                        + "driver_departure_requested, rejection_reason, dispatched_at, chosen_route) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) "
                        + "ON DUPLICATE KEY UPDATE destination=VALUES(destination), departure_time=VALUES(departure_time), "
                        + "fare=VALUES(fare), van_id=VALUES(van_id), state=VALUES(state), "
                        + "driver_departure_requested=VALUES(driver_departure_requested), "
                        + "rejection_reason=VALUES(rejection_reason), dispatched_at=VALUES(dispatched_at), "
                        + "chosen_route=VALUES(chosen_route)"); PreparedStatement delSeats = conn.prepareStatement("DELETE FROM booked_seats WHERE schedule_id=?"); PreparedStatement insSeat = conn.prepareStatement("INSERT INTO booked_seats (schedule_id, seat_number) VALUES (?, ?)")) {

                    for (VanGoKiosk.Schedule s : schedules) {
                        String routeCsv = s.getChosenRoute() != null ? String.join("|", s.getChosenRoute()) : "";
                        psSched.setString(1, s.getId());
                        psSched.setString(2, s.getDestination());
                        psSched.setString(3, s.getDepartureTime());
                        psSched.setDouble(4, s.getFare());
                        psSched.setString(5, s.getVan().getId());
                        psSched.setString(6, s.getState().name());
                        psSched.setBoolean(7, s.getDriverDepartureRequested());
                        psSched.setString(8, s.getRejectionReason() != null ? s.getRejectionReason() : "");
                        psSched.setString(9, s.getDispatchedAt() != null ? s.getDispatchedAt() : "");
                        psSched.setString(10, routeCsv);
                        psSched.addBatch();

                        delSeats.setString(1, s.getId());
                        delSeats.executeUpdate();

                        for (int seat = 1; seat <= s.getCapacity(); seat++) {
                            if (s.isSeatBooked(seat)) {
                                insSeat.setString(1, s.getId());
                                insSeat.setInt(2, seat);
                                insSeat.addBatch();
                            }
                        }
                    }
                    psSched.executeBatch();
                    insSeat.executeBatch();
                }

                try (Statement st = conn.createStatement(); PreparedStatement psQ = conn.prepareStatement(
                        "INSERT INTO driver_queue (destination, queue_order, van_id, queue_date) VALUES (?, ?, ?, ?)")) {
                    st.executeUpdate("DELETE FROM driver_queue");
                    for (Map.Entry<String, Deque<VanGoKiosk.Van>> entry : driverQueue.getAllQueues().entrySet()) {
                        String dest = entry.getKey();
                        int order = 1;
                        for (VanGoKiosk.Van v : entry.getValue()) {
                            String qDate = queueDates.getOrDefault(dest + "|" + v.getId(), "");
                            psQ.setString(1, dest);
                            psQ.setInt(2, order++);
                            psQ.setString(3, v.getId());
                            psQ.setString(4, qDate);
                            psQ.addBatch();
                        }
                    }
                    psQ.executeBatch();
                }

                try (PreparedStatement psB = conn.prepareStatement(
                        "INSERT INTO bookings (reference_no, schedule_id, selected_seats, passenger_name, "
                        + "passenger_contact, total_amount, status) VALUES (?, ?, ?, ?, ?, ?, ?) "
                        + "ON DUPLICATE KEY UPDATE status=VALUES(status), total_amount=VALUES(total_amount)")) {
                    for (VanGoKiosk.Booking b : bookings.values()) {
                        String seatsStr = b.getSelectedSeats().toString();
                        psB.setString(1, b.getReferenceNo());
                        psB.setString(2, b.getSchedule().getId());
                        psB.setString(3, seatsStr);
                        psB.setString(4, b.getPassengerName());
                        psB.setString(5, b.getPassengerContact());
                        psB.setDouble(6, b.getTotalAmount());
                        psB.setString(7, b.getStatus());
                        psB.addBatch();
                    }
                    psB.executeBatch();
                }

                conn.commit();
            } catch (SQLException ex) {
                conn.rollback();
                showDbError("Failed Saving to Database", ex);
            } finally {
                conn.setAutoCommit(true);
            }
        } catch (SQLException ex) {
            showDbError("Database Connection Error on Save", ex);
        }
    }

    public static void loadAll(
            List<VanGoKiosk.Driver> drivers,
            List<VanGoKiosk.Van> vans,
            Map<String, Double> stopFares,
            List<VanGoKiosk.Schedule> schedules,
            VanGoKiosk.DriverQueue driverQueue,
            Map<String, String> queueDates,
            Map<String, VanGoKiosk.Booking> bookings
    ) {
        drivers.clear();
        vans.clear();
        stopFares.clear();
        schedules.clear();
        driverQueue.getAllQueues().clear();
        queueDates.clear();
        bookings.clear();

        Map<String, VanGoKiosk.Driver> driverMap = new LinkedHashMap<>();
        Map<String, VanGoKiosk.Van> vanMap = new LinkedHashMap<>();
        Map<String, VanGoKiosk.Schedule> scheduleMap = new LinkedHashMap<>();

        try (Connection conn = getConnection()) {
            try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery("SELECT id, name, license_no, phone FROM drivers")) {
                while (rs.next()) {
                    VanGoKiosk.Driver d = new VanGoKiosk.Driver(
                            rs.getString("id"), rs.getString("name"),
                            rs.getString("license_no"), rs.getString("phone"));
                    drivers.add(d);
                    driverMap.put(d.getId(), d);
                }
            }

            try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(
                    "SELECT id, model, plate_number, capacity, driver_id, image_path, trips_completed_today FROM vans")) {
                while (rs.next()) {
                    VanGoKiosk.Driver d = driverMap.get(rs.getString("driver_id"));
                    VanGoKiosk.Van v = new VanGoKiosk.Van(
                            rs.getString("id"), rs.getString("model"), rs.getString("plate_number"),
                            rs.getInt("capacity"), d, rs.getString("image_path"));
                    for (int i = 0; i < rs.getInt("trips_completed_today"); i++) {
                        v.incrementTripsCompleted();
                    }
                    vans.add(v);
                    vanMap.put(v.getId(), v);
                }
            }

            try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery("SELECT stop_name, fare FROM stop_fares")) {
                while (rs.next()) {
                    stopFares.put(rs.getString("stop_name"), rs.getDouble("fare"));
                }
            }

            try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(
                    "SELECT id, destination, departure_time, fare, van_id, state, "
                    + "driver_departure_requested, rejection_reason, dispatched_at, chosen_route FROM schedules")) {
                while (rs.next()) {
                    VanGoKiosk.Van v = vanMap.get(rs.getString("van_id"));
                    if (v == null) {
                        continue;
                    }
                    VanGoKiosk.Schedule s = new VanGoKiosk.Schedule(
                            rs.getString("id"), rs.getString("destination"),
                            rs.getString("departure_time"), rs.getDouble("fare"), v);
                    String rawRoute = rs.getString("chosen_route");
                    if (rawRoute != null && !rawRoute.isEmpty()) {
                        s.setChosenRoute(Arrays.asList(rawRoute.split("\\|")));
                    }
                    boolean dispatched = "DISPATCHED".equalsIgnoreCase(rs.getString("state"));
                    s.setDispatched(dispatched);
                    s.setDriverDepartureRequested(rs.getBoolean("driver_departure_requested"));
                    if (!dispatched && !s.getDriverDepartureRequested()) {
                        s.setState(VanGoKiosk.Schedule.DispatchState.SCHEDULED);
                    }
                    s.setRejectionReason(rs.getString("rejection_reason"));
                    s.setDispatchedAt(rs.getString("dispatched_at"));
                    schedules.add(s);
                    scheduleMap.put(s.getId(), s);
                }
            }

            try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery("SELECT schedule_id, seat_number FROM booked_seats")) {
                while (rs.next()) {
                    VanGoKiosk.Schedule s = scheduleMap.get(rs.getString("schedule_id"));
                    if (s != null) {
                        s.bookSeat(rs.getInt("seat_number"));
                    }
                }
            }

            try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(
                    "SELECT destination, van_id, queue_date FROM driver_queue ORDER BY destination, queue_order ASC")) {
                while (rs.next()) {
                    String dest = rs.getString("destination");
                    VanGoKiosk.Van v = vanMap.get(rs.getString("van_id"));
                    String qDate = rs.getString("queue_date");
                    if (v != null) {
                        driverQueue.enqueueIfAbsent(dest, v);
                        if (qDate != null && !qDate.isEmpty()) {
                            queueDates.put(dest + "|" + v.getId(), qDate);
                        }
                    }
                }
            }

            try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(
                    "SELECT reference_no, schedule_id, selected_seats, passenger_name, "
                    + "passenger_contact, total_amount, status FROM bookings")) {
                while (rs.next()) {
                    VanGoKiosk.Schedule s = scheduleMap.get(rs.getString("schedule_id"));
                    if (s == null) {
                        continue;
                    }
                    List<Integer> seats = new ArrayList<>();
                    String cleaned = rs.getString("selected_seats").replace("[", "").replace("]", "").trim();
                    if (!cleaned.isEmpty()) {
                        for (String part : cleaned.split(",")) {
                            seats.add(Integer.parseInt(part.trim()));
                        }
                    }
                    VanGoKiosk.Booking b = new VanGoKiosk.Booking(
                            rs.getString("reference_no"), s, seats,
                            rs.getString("passenger_name"), rs.getString("passenger_contact"),
                            rs.getDouble("total_amount"));
                    b.setStatus(rs.getString("status"));
                    bookings.put(b.getReferenceNo(), b);
                }
            }
        } catch (SQLException ex) {
            showDbError("Database Load Error", ex);
        }
    }

    public static void recordDispatchAndDequeue(String scheduleId, String queueDate, String route,
            String vanPlate, String driverName, int seatsBooked, int capacity) {
        String insertLog = "INSERT INTO dispatch_logs "
                + "(schedule_id, queue_date, route, van_plate, driver_name, seats_booked, capacity, dispatched_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, NOW())";
        String deleteQueue = "DELETE FROM driver_queue WHERE schedule_id = ? AND queue_date = ?";
        String markSchedule = "UPDATE schedules SET status = 'DISPATCHED' WHERE id = ?";

        try (Connection conn = getConnection()) {
            conn.setAutoCommit(false);
            try (PreparedStatement logPs = conn.prepareStatement(insertLog); PreparedStatement qPs = conn.prepareStatement(deleteQueue); PreparedStatement sPs = conn.prepareStatement(markSchedule)) {
                logPs.setString(1, scheduleId);
                logPs.setString(2, queueDate);
                logPs.setString(3, route);
                logPs.setString(4, vanPlate);
                logPs.setString(5, driverName);
                logPs.setInt(6, seatsBooked);
                logPs.setInt(7, capacity);
                logPs.executeUpdate();

                qPs.setString(1, scheduleId);
                qPs.setString(2, queueDate);
                qPs.executeUpdate();

                sPs.setString(1, scheduleId);
                sPs.executeUpdate();
                conn.commit();
            } catch (SQLException ex) {
                conn.rollback();
                throw ex;
            } finally {
                conn.setAutoCommit(true);
            }
        } catch (SQLException ex) {
            showDbError("Dispatch Log / Dequeue Failed", ex);
        }
    }
}
