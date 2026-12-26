package com.billsplitter.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class Models {
    private Models() {}

    public enum Category { RENT, ELECTRICITY, WATER, GAS, INTERNET, GROCERIES, OTHER }
    public enum SplitType { EQUAL, WEIGHTED }

    public record Flatmate(int id, String name, String email) {}

    public record Share(int flatmateId, String name, BigDecimal weight, BigDecimal amount) {}

    public record Bill(int id, String title, Category category, BigDecimal total, String paidBy, int paidById,
                       LocalDate date, SplitType splitType, List<Share> shares) {}

    /** net > 0 : the flat owes this person.  net < 0 : this person owes the flat. */
    public record Balance(int flatmateId, String name, BigDecimal paid, BigDecimal owed,
                          BigDecimal sent, BigDecimal received) {
        public BigDecimal net() { return paid.subtract(owed).add(sent).subtract(received); }
    }

    public record Transfer(int fromId, String from, int toId, String to, BigDecimal amount) {}
}
