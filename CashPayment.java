public class CashPayment extends Payment {
    public CashPayment() {
        super("CASH");
    }

    @Override
    public double fee(double amount) {
        return 0;
    }

    @Override
    public String describe() {
        return "Cash";
    }
}
