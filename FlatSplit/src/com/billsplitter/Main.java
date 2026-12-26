package com.billsplitter;

import com.billsplitter.dao.FlatmateDao;
import com.billsplitter.db.Db;
import com.billsplitter.model.Models.*;
import com.billsplitter.service.BillService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

public class Main {
    private static final FlatmateDao flatmates = new FlatmateDao();
    private static final BillService service = new BillService();
    private static final Scanner in = new Scanner(System.in);

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].equals("demo")) { Db.reset(); Db.initSchema(); Demo.run(flatmates, service); return; }
        Db.initSchema();
        while (true) {
            System.out.println("""

                ===== Flatmate Bill Splitter =====
                1) Add flatmate        5) Show balances
                2) List flatmates      6) Settle-up plan
                3) Add bill            7) Record a payment
                4) List bills          0) Exit""");
            System.out.print("> ");
            try {
                switch (in.nextLine().trim()) {
                    case "1" -> addFlatmate();
                    case "2" -> flatmates.listActive().forEach(f -> System.out.printf("  #%d %s <%s>%n", f.id(), f.name(), f.email()));
                    case "3" -> addBill();
                    case "4" -> Print.bills(service.allBills());
                    case "5" -> Print.balances(service.balances());
                    case "6" -> Print.plan(service.settlePlan());
                    case "7" -> recordPayment();
                    case "0" -> { return; }
                    default -> System.out.println("Unknown option");
                }
            } catch (Exception e) {
                System.out.println("Error: " + e.getMessage());
            }
        }
    }

    private static String ask(String q) { System.out.print(q + ": "); return in.nextLine().trim(); }

    private static void addFlatmate() throws Exception {
        int id = flatmates.add(ask("Name"), ask("Email"));
        System.out.println("Added flatmate #" + id);
    }

    private static int idOf(String name) throws Exception {
        return flatmates.findByName(name).orElseThrow(() -> new IllegalArgumentException("No flatmate named " + name)).id();
    }

    private static void addBill() throws Exception {
        String title = ask("Title");
        Category cat = Category.valueOf(ask("Category " + Arrays.toString(Category.values())).toUpperCase());
        BigDecimal total = new BigDecimal(ask("Total amount"));
        int paidBy = idOf(ask("Paid by (name)"));
        String mode = ask("Split (E)qual or (W)eighted").toUpperCase();
        List<Flatmate> all = flatmates.listActive();
        int id;
        if (mode.startsWith("W")) {
            Map<Integer, BigDecimal> w = new LinkedHashMap<>();
            for (Flatmate f : all) {
                String s = ask("  weight for " + f.name() + " (blank = not part of this bill)");
                if (!s.isEmpty()) w.put(f.id(), new BigDecimal(s));
            }
            id = service.addBill(title, cat, total, paidBy, LocalDate.now(), w, w.keySet());
        } else {
            id = service.addBill(title, cat, total, paidBy, LocalDate.now(), null, all.stream().map(Flatmate::id).toList());
        }
        System.out.println("Saved bill #" + id);
    }

    private static void recordPayment() throws Exception {
        int from = idOf(ask("Who paid"));
        int to = idOf(ask("Paid to"));
        service.recordPayment(from, to, new BigDecimal(ask("Amount")));
        System.out.println("Payment recorded.");
    }
}
