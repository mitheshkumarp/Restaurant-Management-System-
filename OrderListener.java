/** Event listener: the service calls this every time an order changes status (observer pattern). */
public interface OrderListener {
    /** oldStatus is null when the order has just been created. */
    void onStatusChanged(int orderId, String oldStatus, String newStatus);
}
