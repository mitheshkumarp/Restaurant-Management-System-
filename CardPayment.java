public class CardPayment extends Payment {
    private static final double RATE = 0.02; // 2% card processing fee

    public CardPayment() {
        super("CARD");
    }

    @Override
    public double fee(double amount) {
        return amount * RATE;
    }

    @Override
    public String describe() {
        return "Card (2% fee)";
    }
}
