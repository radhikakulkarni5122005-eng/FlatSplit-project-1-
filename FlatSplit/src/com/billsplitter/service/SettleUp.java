package com.billsplitter.service;

import com.billsplitter.model.Models.*;
import java.math.BigDecimal;
import java.util.*;

/** Turns balances into the smallest practical set of payments (greedy: biggest debtor pays biggest creditor). */
public final class SettleUp {
    private SettleUp() {}

    public static List<Transfer> plan(List<Balance> balances) {
        record Slot(int id, String name, BigDecimal[] amt) {}
        List<Slot> creditors = new ArrayList<>(), debtors = new ArrayList<>();
        for (Balance b : balances) {
            BigDecimal n = b.net();
            if (n.signum() > 0) creditors.add(new Slot(b.flatmateId(), b.name(), new BigDecimal[]{n}));
            else if (n.signum() < 0) debtors.add(new Slot(b.flatmateId(), b.name(), new BigDecimal[]{n.negate()}));
        }
        Comparator<Slot> big = (a, b) -> b.amt()[0].compareTo(a.amt()[0]);
        List<Transfer> out = new ArrayList<>();
        while (!creditors.isEmpty() && !debtors.isEmpty()) {
            creditors.sort(big);
            debtors.sort(big);
            Slot c = creditors.get(0), d = debtors.get(0);
            BigDecimal pay = c.amt()[0].min(d.amt()[0]);
            out.add(new Transfer(d.id(), d.name(), c.id(), c.name(), pay));
            c.amt()[0] = c.amt()[0].subtract(pay);
            d.amt()[0] = d.amt()[0].subtract(pay);
            if (c.amt()[0].signum() == 0) creditors.remove(c);
            if (d.amt()[0].signum() == 0) debtors.remove(d);
        }
        return out;
    }
}
