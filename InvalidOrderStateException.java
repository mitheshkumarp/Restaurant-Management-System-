/** Thrown when an order is not in the status that an action needs (for example paying before serving). */
public class InvalidOrderStateException extends RestaurantException {
    private final int orderId;

    public InvalidOrderStateException(int orderId, String requiredStatus, String actualStatus) {
        super("Order #" + orderId + " must be " + requiredStatus + " first (it is " + actualStatus + ")");
        this.orderId = orderId;
    }

    public int getOrderId() {
        return orderId;
    }
}
