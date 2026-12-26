package com.billsplitter;

import com.billsplitter.model.Models.*;
import java.util.List;

final class Print {
    private Print() {}

    static void bills(List<Bill> bills) {
        if (bills.isEmpty()) { System.out.println("  (no bills yet)"); return; }
        for (Bill b : bills) {
            System.out.printf("%n#%d  %s  [%s]  ₹%s  paid by %s on %s  (%s split)%n",
                    b.id(), b.title(), b.category(), b.total(), b.paidBy(), b.date(), b.splitType());
            for (Share s : b.shares())
                System.out.printf("      %-8s owes ₹%9s%n", s.name(), s.amount());
        }
    }

    static void balances(List<Balance> list) {
        System.out.printf("%n  %-8s %11s %11s %11s %13s%n", "Name", "Paid", "Share", "Settled", "NET");
        for (Balance b : list) {
            var settled = b.sent().subtract(b.received());
            String net = b.net().signum() >= 0 ? "gets ₹" + b.net() : "owes ₹" + b.net().negate();
            System.out.printf("  %-8s %11s %11s %11s   %s%n", b.name(), b.paid(), b.owed(), settled, net);
        }
    }

    static void plan(List<Transfer> plan) {
        if (plan.isEmpty()) { System.out.println("  Everyone is settled up!"); return; }
        System.out.println();
        for (Transfer t : plan) System.out.printf("  %s  ->  pays ₹%s to  %s%n", t.from(), t.amount(), t.to());
    }
}
