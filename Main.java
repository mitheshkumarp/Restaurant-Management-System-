import java.util.*;

public class Main {
    public static void main(String[] args) throws Exception {
        int chefs = args.length > 0 ? Integer.parseInt(args[0]) : 3;
        double speed = args.length > 1 ? Double.parseDouble(args[1]) : 1.0;

        Database.init();
        RestaurantService svc = new RestaurantService();
        svc.addListener(new ConsoleLogListener());
        Kitchen kitchen = new Kitchen(svc, chefs, speed);
        kitchen.start();

        Scanner in = new Scanner(System.in);
        while (true) {
            System.out.println("\n1 Menu  2 Add category  3 Add item  4 Place order  5 Orders");
            System.out.println("6 Mark served  7 Bill & pay  8 Cancel order  9 Revenue  0 Exit");
            System.out.print("> ");
            String choice = in.nextLine().trim();
            try {
                switch (choice) {
                    case "1" -> svc.printMenu();
                    case "2" -> {
                        System.out.print("Category name: ");
                        svc.addCategory(in.nextLine().trim());
                    }
                    case "3" -> {
                        System.out.print("Category id: ");   int cat = Integer.parseInt(in.nextLine().trim());
                        System.out.print("Item name: ");     String name = in.nextLine().trim();
                        System.out.print("Price: ");         double price = Double.parseDouble(in.nextLine().trim());
                        System.out.print("Prep seconds: ");  int prep = Integer.parseInt(in.nextLine().trim());
                        svc.addItem(cat, name, price, prep);
                    }
                    case "4" -> {
                        System.out.print("Table number: ");
                        int table = Integer.parseInt(in.nextLine().trim());
                        System.out.print("Items as id:qty,id:qty (e.g. 3:2,6:1): ");
                        Map<Integer, Integer> cart = new LinkedHashMap<>();
                        for (String part : in.nextLine().split(",")) {
                            String[] kv = part.trim().split(":");
                            cart.merge(Integer.parseInt(kv[0]), Integer.parseInt(kv[1]), Integer::sum);
                        }
                        System.out.println("Order #" + svc.placeOrder(table, cart) + " placed.");
                    }
                    case "5" -> svc.printOrders();
                    case "6" -> {
                        int id = askId(in);
                        System.out.println(svc.transition(id, "READY", "SERVED") ? "Marked SERVED." : "Order is not READY.");
                    }
                    case "7" -> {
                        int id = askId(in);
                        System.out.print("Payment method CASH / CARD / UPI (Enter = cash, no tip): ");
                        String method = in.nextLine().trim();
                        if (method.isEmpty()) {
                            svc.payBill(id);
                        } else {
                            Payment pay = Payment.of(method);
                            System.out.print("Tip % (0, 5, 10, 15): ");
                            double tip = Double.parseDouble(in.nextLine().trim());
                            double total = svc.payBill(id, pay, tip);
                            System.out.printf("Paid by %s. TOTAL $%.2f%n", pay.describe(), total);
                        }
                    }
                    case "8" -> {
                        int id = askId(in);
                        System.out.println(svc.transition(id, "PLACED", "CANCELLED") ? "Cancelled." : "Only PLACED orders can be cancelled.");
                    }
                    case "9" -> System.out.printf("Total revenue: $%.2f%n", svc.revenue());
                    case "0" -> { kitchen.stop(); return; }
                    default -> System.out.println("Unknown option.");
                }
            } catch (Exception e) {
                System.out.println("Error: " + e.getMessage());
            }
        }
    }

    private static int askId(Scanner in) {
        System.out.print("Order id: ");
        return Integer.parseInt(in.nextLine().trim());
    }
}
