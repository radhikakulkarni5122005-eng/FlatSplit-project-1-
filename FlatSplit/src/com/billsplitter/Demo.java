package com.billsplitter;

import com.billsplitter.dao.FlatmateDao;
import com.billsplitter.model.Models.*;
import com.billsplitter.service.BillService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/** Scripted walkthrough of the whole system. Run with:  ./run.sh demo */
final class Demo {
    private Demo() {}

    static void run(FlatmateDao fm, BillService svc) throws Exception {
        step("1. Add four flatmates (rows inserted into MySQL `flatmate`)");
        int aarav = fm.add("Aarav", "aarav@flat.in"), meera = fm.add("Meera", "meera@flat.in");
        int dev = fm.add("Dev", "dev@flat.in"), isha = fm.add("Isha", "isha@flat.in");
        fm.listActive().forEach(f -> System.out.printf("  #%d %s <%s>%n", f.id(), f.name(), f.email()));
        List<Integer> everyone = List.of(aarav, meera, dev, isha);
        LocalDate d = LocalDate.of(2026, 12, 1);

        step("2. Add bills (each bill + its shares saved in one JDBC transaction)");
        svc.addBill("December rent", Category.RENT, new BigDecimal("48000"), aarav, d, null, everyone);
        // Dev was away 10 of 30 days -> pays 20/30 of the electricity weight
        svc.addBill("BESCOM electricity", Category.ELECTRICITY, new BigDecimal("3240.50"), meera, d.plusDays(4),
                new LinkedHashMap<>(Map.of(aarav, bd("30"), meera, bd("30"), dev, bd("20"), isha, bd("30"))), null);
        svc.addBill("ACT Fibernet Wi-Fi", Category.INTERNET, new BigDecimal("1179"), dev, d.plusDays(6), null, everyone);
        svc.addBill("Cauvery water tanker", Category.WATER, new BigDecimal("640"), isha, d.plusDays(8), null, everyone);
        // Dev doesn't cook, so he's left out of the gas cylinder
        svc.addBill("LPG cylinder", Category.GAS, new BigDecimal("1100"), aarav, d.plusDays(10), null, List.of(aarav, meera, isha));
        Print.bills(svc.allBills());

        step("3. Balances (one SQL query combining bills, shares and payments)");
        Print.balances(svc.balances());

        step("4. Settle-up plan: fewest payments that clear everything");
        List<Transfer> plan = svc.settlePlan();
        Print.plan(plan);

        step("5. Two flatmates pay up -> payments recorded in `settlement`");
        for (int i = 0; i < Math.min(2, plan.size()); i++) {
            Transfer t = plan.get(i);
            svc.recordPayment(t.fromId(), t.toId(), t.amount());
            System.out.printf("  recorded: %s paid ₹%s to %s%n", t.from(), t.amount(), t.to());
        }
        Print.balances(svc.balances());
        System.out.println("\n  Remaining:");
        Print.plan(svc.settlePlan());
        System.out.println();
    }

    private static BigDecimal bd(String s) { return new BigDecimal(s); }
    private static void step(String s) { System.out.println("\n=== " + s + " ==="); }
}
