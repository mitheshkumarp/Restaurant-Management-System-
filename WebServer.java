import com.sun.net.httpserver.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.sql.*;
import java.util.*;
import java.util.concurrent.Executors;

/** Web front end: a small HTTP server (built into the JDK) + JSON API on top of RestaurantService. */
public class WebServer {
    static final RestaurantService svc = new RestaurantService();
    static final ActivityLog activity = new ActivityLog();
    static double speed = 1.0;

    interface Handler { String handle(HttpExchange ex, String body) throws Exception; }

    public static void main(String[] args) throws Exception {
        int chefs = args.length > 0 ? Integer.parseInt(args[0]) : 3;
        speed = args.length > 1 ? Double.parseDouble(args[1]) : 1.0;
        int port = args.length > 2 ? Integer.parseInt(args[2]) : 8080;

        Database.init();
        svc.addListener(new ConsoleLogListener());
        svc.addListener(activity);
        new Kitchen(svc, chefs, speed).start();

        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/", WebServer::serveIndex);
        api(server, "/api/menu", (ex, b) -> menuJson());
        api(server, "/api/orders", WebServer::orders);
        api(server, "/api/categories", (ex, b) -> {
            svc.addCategory(form(b).get("name").trim());
            return "{\"ok\":true}";
        });
        api(server, "/api/items", (ex, b) -> {
            Map<String, String> f = form(b);
            svc.addItem(Integer.parseInt(f.get("cat")), f.get("name").trim(),
                    Double.parseDouble(f.get("price")), Integer.parseInt(f.get("prep")));
            return "{\"ok\":true}";
        });
        api(server, "/api/delete", (ex, b) -> {
            Map<String, String> f = form(b);
            int id = Integer.parseInt(f.get("id"));
            if ("item".equals(f.get("type"))) svc.deleteItem(id); else svc.deleteCategory(id);
            return "{\"ok\":true}";
        });
        api(server, "/api/stats", (ex, b) -> statsJson());
        api(server, "/api/activity", (ex, b) -> activity.json());
        server.setExecutor(Executors.newFixedThreadPool(8)); // requests are handled concurrently
        server.start();
        System.out.println("Restaurant website running: http://localhost:" + port);
        try { // open the app in the default browser, like a desktop program
            if (java.awt.Desktop.isDesktopSupported())
                java.awt.Desktop.getDesktop().browse(new URI("http://localhost:" + port));
        } catch (Exception ignored) { }
    }

    // ---------- routing helpers ----------
    static void api(HttpServer s, String path, Handler h) {
        s.createContext(path, ex -> {
            int code = 200;
            String out;
            try {
                String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                out = h.handle(ex, body);
            } catch (Exception e) {
                code = 400;
                out = "{\"error\":\"" + esc(String.valueOf(e.getMessage())) + "\"}";
            }
            send(ex, code, "application/json", out);
        });
    }

    static void send(HttpExchange ex, int code, String type, String text) throws IOException {
        byte[] b = text.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", type + "; charset=utf-8");
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(code, b.length);
        try (OutputStream o = ex.getResponseBody()) { o.write(b); }
    }

    static final Map<String, String[]> STATIC = Map.of(
        "/", new String[]{"index.html", "text/html; charset=utf-8"},
        "/index.html", new String[]{"index.html", "text/html; charset=utf-8"},
        "/manifest.json", new String[]{"manifest.json", "application/manifest+json"},
        "/sw.js", new String[]{"sw.js", "text/javascript"},
        "/icon-192.png", new String[]{"icon-192.png", "image/png"},
        "/icon-512.png", new String[]{"icon-512.png", "image/png"});

    static void serveIndex(HttpExchange ex) throws IOException {
        String[] f = STATIC.get(ex.getRequestURI().getPath());
        if (f == null || !Files.exists(Path.of(f[0]))) { send(ex, 404, "text/plain", "Not found"); return; }
        byte[] b = Files.readAllBytes(Path.of(f[0]));
        ex.getResponseHeaders().set("Content-Type", f[1]);
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(200, b.length);
        try (OutputStream o = ex.getResponseBody()) { o.write(b); }
    }

    static Map<String, String> form(String body) {
        Map<String, String> m = new HashMap<>();
        for (String kv : body.split("&")) {
            int i = kv.indexOf('=');
            if (i > 0) m.put(URLDecoder.decode(kv.substring(0, i), StandardCharsets.UTF_8),
                             URLDecoder.decode(kv.substring(i + 1), StandardCharsets.UTF_8));
        }
        return m;
    }

    static String esc(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ").replace("\r", " ");
    }

    static String num(double d) { return String.format(Locale.ROOT, "%.2f", d); }

    // ---------- /api/orders ----------
    static String orders(HttpExchange ex, String body) throws Exception {
        String path = ex.getRequestURI().getPath();
        if (path.equals("/api/orders")) {
            if (ex.getRequestMethod().equals("POST")) {
                Map<String, String> f = form(body);
                int table = Integer.parseInt(f.get("table").trim());
                Map<Integer, Integer> cart = new LinkedHashMap<>();
                for (String part : f.get("items").split(",")) {
                    String[] kv = part.trim().split(":");
                    cart.merge(Integer.parseInt(kv[0]), Integer.parseInt(kv[1]), Integer::sum);
                }
                return "{\"id\":" + svc.placeOrder(table, cart) + "}";
            }
            return ordersJson();
        }
        String[] p = path.split("/"); // "", api, orders, {id}, {action}
        int id = Integer.parseInt(p[3]);
        String action = p.length > 4 ? p[4] : "";
        switch (action) {
            case "serve" -> svc.move(id, "READY", "SERVED");
            case "cancel" -> svc.move(id, "PLACED", "CANCELLED");
            case "pay" -> {
                Map<String, String> f = form(body);
                svc.payBill(id, Payment.of(f.getOrDefault("method", "CASH")),
                        Double.parseDouble(f.getOrDefault("tip", "0")));
            }
            default -> throw new Exception("Unknown action");
        }
        return "{\"ok\":true}";
    }

    static String ordersJson() throws SQLException {
        String q = "SELECT o.id, o.table_no, o.status, o.chef, "
                 + "group_concat(oi.qty || 'x ' || m.name, ', ') AS items, "
                 + "SUM(oi.qty*oi.unit_price) AS sub, SUM(oi.qty*m.prep_seconds) AS prep, "
                 + "(julianday('now') - julianday(o.updated_at)) * 86400.0 AS elapsed, "
                 + "b.payment_method AS method, b.tip AS btip, b.fee AS bfee, b.total AS paid "
                 + "FROM orders o JOIN order_items oi ON oi.order_id=o.id "
                 + "JOIN menu_items m ON m.id=oi.item_id LEFT JOIN bills b ON b.order_id=o.id "
                 + "GROUP BY o.id ORDER BY o.id DESC LIMIT 60";
        StringBuilder sb = new StringBuilder("{\"revenue\":" + num(svc.revenue()) + ",\"orders\":[");
        try (Connection c = Database.connect(); Statement s = c.createStatement(); ResultSet r = s.executeQuery(q)) {
            boolean first = true;
            while (r.next()) {
                if (!first) sb.append(',');
                first = false;
                double sub = r.getDouble("sub"), tax = sub * RestaurantService.TAX;
                int chef = r.getInt("chef");
                boolean noChef = r.wasNull();
                String status = r.getString("status");
                String method = r.getString("method");
                double btip = r.getDouble("btip"), bfee = r.getDouble("bfee"), paid = r.getDouble("paid");
                double prog = 0;
                if (status.equals("PREPARING"))
                    prog = Math.min(1.0, r.getDouble("elapsed") * speed / Math.max(r.getInt("prep"), 1));
                sb.append("{\"id\":").append(r.getInt("id"))
                  .append(",\"table\":").append(r.getInt("table_no"))
                  .append(",\"status\":\"").append(status).append('"')
                  .append(",\"chef\":").append(noChef ? "null" : String.valueOf(chef))
                  .append(",\"items\":\"").append(esc(r.getString("items"))).append('"')
                  .append(",\"subtotal\":").append(num(sub))
                  .append(",\"tax\":").append(num(tax))
                  .append(",\"total\":").append(num(sub + tax))
                  .append(",\"progress\":").append(String.format(Locale.ROOT, "%.3f", prog))
                  .append(",\"method\":").append(method == null ? "null" : "\"" + method + "\"")
                  .append(",\"tip\":").append(num(btip))
                  .append(",\"fee\":").append(num(bfee))
                  .append(",\"paid\":").append(num(paid)).append('}');
            }
        }
        return sb.append("]}").toString();
    }

    // ---------- /api/stats ----------
    static String statsJson() throws SQLException {
        StringBuilder sb = new StringBuilder("{");
        try (Connection c = Database.connect(); Statement s = c.createStatement()) {
            try (ResultSet r = s.executeQuery("SELECT COUNT(*), COALESCE(SUM(total),0) FROM bills")) {
                r.next();
                sb.append("\"paid\":").append(r.getInt(1)).append(",\"revenue\":").append(num(r.getDouble(2)));
            }
            try (ResultSet r = s.executeQuery("SELECT COUNT(*) FROM orders WHERE status NOT IN ('PAID','CANCELLED')")) {
                r.next();
                sb.append(",\"active\":").append(r.getInt(1));
            }
            sb.append(",\"top\":[");
            try (ResultSet r = s.executeQuery(
                    "SELECT m.name, SUM(oi.qty) q FROM order_items oi JOIN menu_items m ON m.id=oi.item_id "
                  + "JOIN orders o ON o.id=oi.order_id WHERE o.status!='CANCELLED' GROUP BY m.id ORDER BY q DESC LIMIT 6")) {
                boolean f = true;
                while (r.next()) {
                    if (!f) sb.append(',');
                    f = false;
                    sb.append("{\"name\":\"").append(esc(r.getString(1))).append("\",\"qty\":").append(r.getInt(2)).append('}');
                }
            }
            sb.append("],\"byMethod\":[");
            try (ResultSet r = s.executeQuery(
                    "SELECT COALESCE(payment_method,'CASH'), COUNT(*), COALESCE(SUM(total),0) FROM bills GROUP BY 1")) {
                boolean f = true;
                while (r.next()) {
                    if (!f) sb.append(',');
                    f = false;
                    sb.append("{\"method\":\"").append(esc(r.getString(1))).append("\",\"count\":").append(r.getInt(2))
                      .append(",\"total\":").append(num(r.getDouble(3))).append('}');
                }
            }
        }
        return sb.append("]}").toString();
    }

    // ---------- /api/menu ----------
    static String menuJson() throws SQLException {
        StringBuilder sb = new StringBuilder("{\"categories\":[");
        try (Connection c = Database.connect(); Statement s = c.createStatement();
             ResultSet r = s.executeQuery("SELECT id, name FROM categories ORDER BY id")) {
            boolean first = true;
            while (r.next()) {
                if (!first) sb.append(',');
                first = false;
                int cid = r.getInt(1);
                sb.append("{\"id\":").append(cid).append(",\"name\":\"").append(esc(r.getString(2))).append("\",\"items\":[");
                try (PreparedStatement p = c.prepareStatement(
                        "SELECT id, name, price, prep_seconds FROM menu_items WHERE category_id=? ORDER BY id")) {
                    p.setInt(1, cid);
                    try (ResultSet ir = p.executeQuery()) {
                        boolean f2 = true;
                        while (ir.next()) {
                            if (!f2) sb.append(',');
                            f2 = false;
                            sb.append("{\"id\":").append(ir.getInt(1))
                              .append(",\"name\":\"").append(esc(ir.getString(2))).append('"')
                              .append(",\"price\":").append(num(ir.getDouble(3)))
                              .append(",\"prep\":").append(ir.getInt(4)).append('}');
                        }
                    }
                }
                sb.append("]}");
            }
        }
        return sb.append("]}").toString();
    }
}
