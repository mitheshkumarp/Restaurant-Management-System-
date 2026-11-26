public class UpiPayment extends Payment {
    public UpiPayment() {
        super("UPI");
    }

    @Override
    public double fee(double amount) {
        return 0;
    }

    @Override
    public String describe() {
        return "UPI (no fee)";
    }
}
