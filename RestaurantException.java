/** Base class of all business-rule errors in the restaurant system (a checked exception). */
public class RestaurantException extends Exception {
    public RestaurantException(String message) {
        super(message);
    }
}
