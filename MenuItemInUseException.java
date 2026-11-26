/** Thrown when a dish or category cannot be deleted because past orders use it. */
public class MenuItemInUseException extends RestaurantException {
    public MenuItemInUseException(String what) {
        super(what + " is used in past orders, so it cannot be deleted");
    }
}
