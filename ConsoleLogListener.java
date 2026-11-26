/** Listener that prints every order event on the console. */
public class ConsoleLogListener implements OrderListener {
    @Override
    public void onStatusChanged(int orderId, String oldStatus, String newStatus) {
        System.out.println("[EVENT] Order #" + orderId + ": " + (oldStatus == null ? "NEW" : oldStatus) + " -> " + newStatus);
    }
}
