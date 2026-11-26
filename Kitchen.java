import java.util.concurrent.*;

/** A pool of chef threads. Each chef repeatedly claims and cooks one order, so orders cook in parallel. */
public class Kitchen {
    private final RestaurantService svc;
    private final int chefs;
    private final double speed;
    private final ExecutorService pool;
    private volatile boolean running = true;

    public Kitchen(RestaurantService svc, int chefs, double speed) {
        this.svc = svc;
        this.chefs = chefs;
        this.speed = speed;
        this.pool = Executors.newFixedThreadPool(chefs);
    }

    public void start() {
        for (int i = 1; i <= chefs; i++) {
            final int chef = i;
            pool.submit(() -> work(chef));
        }
    }

    private void work(int chef) {
        while (running) {
            try {
                Integer oid = svc.claimNext(chef);
                if (oid == null) { Thread.sleep(500); continue; }
                int secs = svc.prepSeconds(oid);
                log("Chef " + chef + " started order #" + oid + " (" + secs + "s of work)");
                Thread.sleep((long) (secs * 1000 / speed));
                svc.transition(oid, "PREPARING", "READY");
                log("Chef " + chef + " finished order #" + oid + " -> READY");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception e) {
                log("Chef " + chef + " error: " + e.getMessage());
                try { Thread.sleep(1000); } catch (InterruptedException ie) { return; }
            }
        }
    }

    private static synchronized void log(String msg) {
        System.out.println("\n[KITCHEN] " + msg);
    }

    public void stop() {
        running = false;
        pool.shutdownNow();
    }
}
