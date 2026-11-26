import java.sql.*;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

public class RestaurantService {
    static final double TAX = 0.08;

    private final List<OrderListener> listeners = new CopyOnWriteArrayList<>();

    // ---------- Events ----------
    public void addListener(OrderListener l) {
        listeners.add(l);
    }

    /** Tells every listener that an order changed status. A failing listener never stops the others. */
    private void fire(int orderId, String oldStatus, String newStatus) {
        for (OrderListener l : listeners) {
            try {
                l.onStatusChanged(orderId, oldStatus, newStatus);
            } catch (RuntimeException e) {
                System.err.println("Listener failed: " + e);
            }
        }
    }

    // ---------- Categories & menu ----------
    public void addCategory(String name) throws SQLException {
        try (Connection c = Database.connect();
             PreparedStatement p = c.prepareStatement("INSERT INTO categories(name) VALUES(?)")) {
            p.setString(1, name);
            p.executeUpdate();
        }
    }

    public void addItem(int categoryId, String name, double price, int prepSeconds) throws SQLException {
        try (Connection c = Database.connect();
             PreparedStatement p = c.prepareStatement(
                 "INSERT INTO menu_items(category_id,name,price,prep_seconds) VALUES(?,?,?,?)")) {
            p.setInt(1, categoryId);
            p.setString(2, name);
            p.setDouble(3, price);
            p.setInt(4, prepSeconds);
            p.executeUpdate();
        }
    }

    public void deleteItem(int id) throws SQLException, MenuItemInUseException {
        try (Connection c = Database.connect()) {
            if (count(c, "SELECT COUNT(*) FROM order_items WHERE item_id=?", id) > 0)
                throw new MenuItemInUseException("This dish");
            try (PreparedStatement p = c.prepareStatement("DELETE FROM menu_items WHERE id=?")) {
                p.setInt(1, id);
                p.executeUpdate();
            }
        }
    }

    public void deleteCategory(int id) throws SQLException, MenuItemInUseException {
        try (Connection c = Database.connect()) {
            if (count(c, "SELECT COUNT(*) FROM order_items oi JOIN menu_items m ON m.id=oi.item_id "
                       + "WHERE m.category_id=?", id) > 0)
                throw new MenuItemInUseException("A dish in this category");
            try (PreparedStatement p = c.prepareStatement("DELETE FROM categories WHERE id=?")) {
                p.setInt(1, id);
                p.executeUpdate();
            }
        }
    }

    private int count(Connection c, String sql, int id) throws SQLException {
        try (PreparedStatement p = c.prepareStatement(sql)) {
            p.setInt(1, id);
            try (ResultSet r = p.executeQuery()) {
                r.next();
                return r.getInt(1);
            }
        }
    }

    public void printMenu() throws SQLException {
        String q = "SELECT c.id cid, c.name cat, m.id, m.name, m.price, m.prep_seconds "
                 + "FROM categories c LEFT JOIN menu_items m ON m.category_id=c.id ORDER BY c.id, m.id";
        try (Connection c = Database.connect(); Statement s = c.createStatement(); ResultSet r = s.executeQuery(q)) {
            int last = -1;
            while (r.next()) {
                if (r.getInt("cid") != last) {
                    last = r.getInt("cid");
                    System.out.println("\n[" + last + "] " + r.getString("cat"));
                }
                if (r.getString("name") != null)
                    System.out.printf("   #%d %-20s $%.2f  (%ds)%n", r.getInt("id"), r.getString("name"),
                            r.getDouble("price"), r.getInt("prep_seconds"));
            }
        }
    }

    // ---------- Orders ----------
    /** Inserts the order and its lines in one transaction. */
    public int placeOrder(int table, Map<Integer, Integer> cart) throws SQLException {
        int oid;
        try (Connection c = Database.connect()) {
            c.setAutoCommit(false);
            try {
                try (PreparedStatement p = c.prepareStatement(
                        "INSERT INTO orders(table_no) VALUES(?)", Statement.RETURN_GENERATED_KEYS)) {
                    p.setInt(1, table);
                    p.executeUpdate();
                    try (ResultSet k = p.getGeneratedKeys()) { k.next(); oid = k.getInt(1); }
                }
                try (PreparedStatement p = c.prepareStatement(
                        "INSERT INTO order_items(order_id,item_id,qty,unit_price) "
                      + "SELECT ?,id,?,price FROM menu_items WHERE id=?")) {
                    for (var e : cart.entrySet()) {
                        p.setInt(1, oid);
                        p.setInt(2, e.getValue());
                        p.setInt(3, e.getKey());
                        if (p.executeUpdate() == 0) throw new SQLException("Unknown item id " + e.getKey());
                    }
                }
                c.commit();
            } catch (SQLException e) {
                c.rollback();
                throw e;
            }
        }
        fire(oid, null, "PLACED");
        return oid;
    }

    /**
     * Atomically claims the oldest PLACED order for a chef. The UPDATE only succeeds
     * if the order is still PLACED, so two chefs can never take the same order.
     */
    public Integer claimNext(int chef) throws SQLException {
        Integer id = null;
        try (Connection c = Database.connect()) {
            try (Statement s = c.createStatement();
                 ResultSet r = s.executeQuery("SELECT id FROM orders WHERE status='PLACED' ORDER BY id LIMIT 1")) {
                if (r.next()) id = r.getInt(1);
            }
            if (id == null) return null;
            try (PreparedStatement p = c.prepareStatement(
                    "UPDATE orders SET status='PREPARING', chef=?, updated_at=CURRENT_TIMESTAMP "
                  + "WHERE id=? AND status='PLACED'")) {
                p.setInt(1, chef);
                p.setInt(2, id);
                if (p.executeUpdate() != 1) return null;
            }
        }
        fire(id, "PLACED", "PREPARING");
        return id;
    }

    public boolean transition(int orderId, String from, String to) throws SQLException {
        boolean changed;
        try (Connection c = Database.connect();
             PreparedStatement p = c.prepareStatement(
                 "UPDATE orders SET status=?, updated_at=CURRENT_TIMESTAMP WHERE id=? AND status=?")) {
            p.setString(1, to);
            p.setInt(2, orderId);
            p.setString(3, from);
            changed = p.executeUpdate() == 1;
        }
        if (changed) fire(orderId, from, to);
        return changed;
    }

    /** Like transition(), but reports a wrong status with an exception that says what the status really is. */
    public void move(int orderId, String from, String to) throws SQLException, InvalidOrderStateException {
        if (!transition(orderId, from, to)) {
            try (Connection c = Database.connect()) {
                throw new InvalidOrderStateException(orderId, from, statusOf(c, orderId));
            }
        }
    }

    private String statusOf(Connection c, int orderId) throws SQLException {
        try (PreparedStatement p = c.prepareStatement("SELECT status FROM orders WHERE id=?")) {
            p.setInt(1, orderId);
            try (ResultSet r = p.executeQuery()) {
                return r.next() ? r.getString(1) : "not found";
            }
        }
    }

    public int prepSeconds(int orderId) throws SQLException {
        try (Connection c = Database.connect();
             PreparedStatement p = c.prepareStatement(
                 "SELECT COALESCE(SUM(m.prep_seconds*oi.qty),1) FROM order_items oi "
               + "JOIN menu_items m ON m.id=oi.item_id WHERE oi.order_id=?")) {
            p.setInt(1, orderId);
            try (ResultSet r = p.executeQuery()) { r.next(); return r.getInt(1); }
        }
    }

    public void printOrders() throws SQLException {
        String q = "SELECT o.id, o.table_no, o.status, o.chef, "
                 + "group_concat(oi.qty || 'x ' || m.name, ', ') AS items "
                 + "FROM orders o JOIN order_items oi ON oi.order_id=o.id "
                 + "JOIN menu_items m ON m.id=oi.item_id GROUP BY o.id ORDER BY o.id DESC LIMIT 20";
        try (Connection c = Database.connect(); Statement s = c.createStatement(); ResultSet r = s.executeQuery(q)) {
            System.out.println("\nOrder | Table | Status     | Chef | Items");
            while (r.next()) {
                int chef = r.getInt("chef");
                System.out.printf("#%-4d | %-5d | %-10s | %-4s | %s%n", r.getInt("id"), r.getInt("table_no"),
                        r.getString("status"), r.wasNull() ? "-" : String.valueOf(chef), r.getString("items"));
            }
        }
    }

    // ---------- Billing ----------
    /**
     * Creates the bill and marks the order PAID in one transaction. Only SERVED orders can be paid.
     * The payment object decides the extra fee (polymorphism). Returns the total that was collected.
     */
    public double payBill(int orderId, Payment payment, double tipPct)
            throws SQLException, InvalidOrderStateException {
        double total = 0;
        try (Connection c = Database.connect()) {
            c.setAutoCommit(false);
            try {
                String status = statusOf(c, orderId);
                if (!"SERVED".equals(status)) throw new InvalidOrderStateException(orderId, "SERVED", status);
                double sub;
                try (PreparedStatement p = c.prepareStatement(
                        "SELECT SUM(qty*unit_price) FROM order_items WHERE order_id=?")) {
                    p.setInt(1, orderId);
                    try (ResultSet r = p.executeQuery()) { r.next(); sub = r.getDouble(1); }
                }
                double tax = sub * TAX, tip = sub * tipPct / 100.0;
                double fee = payment.fee(sub + tax + tip);
                total = sub + tax + tip + fee;
                try (PreparedStatement p = c.prepareStatement(
                        "INSERT INTO bills(order_id,subtotal,tax,total,payment_method,tip,fee) VALUES(?,?,?,?,?,?,?)")) {
                    p.setInt(1, orderId); p.setDouble(2, sub); p.setDouble(3, tax); p.setDouble(4, total);
                    p.setString(5, payment.getMethod()); p.setDouble(6, tip); p.setDouble(7, fee);
                    p.executeUpdate();
                }
                try (PreparedStatement p = c.prepareStatement(
                        "UPDATE orders SET status='PAID', updated_at=CURRENT_TIMESTAMP WHERE id=?")) {
                    p.setInt(1, orderId);
                    p.executeUpdate();
                }
                c.commit();
            } catch (SQLException | InvalidOrderStateException e) {
                c.rollback();
                throw e;
            }
        }
        fire(orderId, "SERVED", "PAID");
        return total;
    }

    /** Overloaded version: quick cash payment with no tip. */
    public void payBill(int orderId) throws SQLException, InvalidOrderStateException {
        double total = payBill(orderId, new CashPayment(), 0);
        System.out.printf("%nOrder #%d paid in cash. TOTAL $%.2f%n", orderId, total);
    }

    public double revenue() throws SQLException {
        try (Connection c = Database.connect(); Statement s = c.createStatement();
             ResultSet r = s.executeQuery("SELECT COALESCE(SUM(total),0) FROM bills")) {
            r.next();
            return r.getDouble(1);
        }
    }
}
