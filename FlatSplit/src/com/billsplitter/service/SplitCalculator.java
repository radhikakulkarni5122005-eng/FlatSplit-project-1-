package com.billsplitter.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/** Pure maths, no database. Splits a total by weights to the paisa, with no money lost or invented. */
public final class SplitCalculator {
    private SplitCalculator() {}

    public static Map<Integer, BigDecimal> split(BigDecimal total, Map<Integer, BigDecimal> weights) {
        if (total == null || total.signum() <= 0) throw new IllegalArgumentException("Total must be positive");
        if (weights.isEmpty()) throw new IllegalArgumentException("Pick at least one flatmate");
        weights.values().forEach(w -> { if (w.signum() <= 0) throw new IllegalArgumentException("Weights must be positive"); });

        BigDecimal sum = weights.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        Map<Integer, BigDecimal> out = new LinkedHashMap<>();
        BigDecimal assigned = BigDecimal.ZERO;
        for (var e : weights.entrySet()) {
            BigDecimal share = total.multiply(e.getValue()).divide(sum, 2, RoundingMode.DOWN); // round DOWN first
            out.put(e.getKey(), share);
            assigned = assigned.add(share);
        }
        // hand out the leftover paise one at a time so the shares add up exactly to the total
        long leftover = total.setScale(2, RoundingMode.HALF_UP).subtract(assigned).movePointRight(2).longValueExact();
        List<Integer> ids = new ArrayList<>(out.keySet());
        for (int i = 0; i < leftover; i++) {
            Integer id = ids.get(i % ids.size());
            out.merge(id, new BigDecimal("0.01"), BigDecimal::add);
        }
        return out;
    }

    public static Map<Integer, BigDecimal> equalWeights(Collection<Integer> ids) {
        Map<Integer, BigDecimal> m = new LinkedHashMap<>();
        ids.forEach(i -> m.put(i, BigDecimal.ONE));
        return m;
    }
}
