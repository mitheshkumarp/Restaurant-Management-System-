import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.Deque;

/** Listener that keeps the latest order events so the web page can show a live activity feed. */
public class ActivityLog implements OrderListener {
    private static final int MAX = 30;
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("HH:mm:ss");
    private final Deque<String> events = new ArrayDeque<>();

    @Override
    public synchronized void onStatusChanged(int orderId, String oldStatus, String newStatus) {
        events.addFirst(LocalTime.now().format(FMT) + "  Order #" + orderId + "  "
                + (oldStatus == null ? "NEW" : oldStatus) + " -> " + newStatus);
        while (events.size() > MAX) events.removeLast();
    }

    public synchronized String json() {
        StringBuilder sb = new StringBuilder("{\"events\":[");
        boolean first = true;
        for (String e : events) {
            if (!first) sb.append(',');
            first = false;
            sb.append('"').append(e.replace("\\", "\\\\").replace("\"", "\\\"")).append('"');
        }
        return sb.append("]}").toString();
    }
}
