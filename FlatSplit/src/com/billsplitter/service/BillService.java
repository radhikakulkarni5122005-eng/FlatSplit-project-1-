package com.billsplitter.service;

import com.billsplitter.dao.*;
import com.billsplitter.model.Models.*;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.*;

public class BillService {
    private final BillDao bills = new BillDao();
    private final SettlementDao settlements = new SettlementDao();

    /** weights == null  -> split equally among participantIds; otherwise weighted split. */
    public int addBill(String title, Category cat, BigDecimal total, int paidBy, LocalDate date,
                       Map<Integer, BigDecimal> weights, Collection<Integer> participantIds) throws SQLException {
        SplitType type = weights == null ? SplitType.EQUAL : SplitType.WEIGHTED;
        Map<Integer, BigDecimal> w = weights != null ? weights : SplitCalculator.equalWeights(participantIds);
        Map<Integer, BigDecimal> amounts = SplitCalculator.split(total, w);
        return bills.insert(title, cat, total, paidBy, date, type, w, amounts);
    }

    /** Same split rules as addBill, but changes an existing bill. Returns false if the bill does not exist. */
    public boolean updateBill(int id, String title, Category cat, BigDecimal total, int paidBy, LocalDate date,
                              Map<Integer, BigDecimal> weights, Collection<Integer> participantIds) throws SQLException {
        SplitType type = weights == null ? SplitType.EQUAL : SplitType.WEIGHTED;
        Map<Integer, BigDecimal> w = weights != null ? weights : SplitCalculator.equalWeights(participantIds);
        Map<Integer, BigDecimal> amounts = SplitCalculator.split(total, w);
        return bills.update(id, title, cat, total, paidBy, date, type, w, amounts);
    }

    public List<Bill> allBills() throws SQLException { return bills.listAll(); }

    public List<Balance> balances() throws SQLException { return settlements.balances(); }

    public List<Transfer> settlePlan() throws SQLException { return SettleUp.plan(settlements.balances()); }

    public void recordPayment(int from, int to, BigDecimal amount) throws SQLException {
        if (from == to) throw new IllegalArgumentException("Cannot pay yourself");
        settlements.record(from, to, amount, LocalDate.now());
    }
}
