/** Base class for the ways a customer can pay. Each subclass decides its own fee. */
public abstract class Payment {
    private final String method;

    protected Payment(String method) {
        this.method = method;
    }

    public String getMethod() {
        return method;
    }

    /** Extra charge added by this payment type to the given amount. */
    public abstract double fee(double amount);

    /** Short text for receipts and messages. */
    public abstract String describe();

    /** Creates the right subclass from the code sent by the screen (CASH, CARD or UPI). */
    public static Payment of(String code) {
        return switch (code.trim().toUpperCase()) {
            case "CASH" -> new CashPayment();
            case "CARD" -> new CardPayment();
            case "UPI" -> new UpiPayment();
            default -> throw new IllegalArgumentException("Unknown payment method: " + code);
        };
    }
}
