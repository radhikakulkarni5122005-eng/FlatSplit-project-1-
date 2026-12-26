import com.billsplitter.model.Models.*;
import com.billsplitter.service.*;
import com.billsplitter.web.Json;
import java.math.BigDecimal;
import java.util.*;

/** No-database checks of the money logic. Run: ./run.sh test */
public class SelfTest {
    public static void main(String[] a) {
        // 100.00 split 3 ways must be 33.34 + 33.33 + 33.33 (nothing lost)
        var s = SplitCalculator.split(new BigDecimal("100.00"), SplitCalculator.equalWeights(List.of(1, 2, 3)));
        check(s.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add).compareTo(new BigDecimal("100.00")) == 0, "equal split sums to total");
        check(s.get(1).compareTo(new BigDecimal("33.34")) == 0, "leftover paisa goes to first person");

        // weighted: 3240.50 by 30/30/20/30 always sums back exactly
        var w = new LinkedHashMap<Integer, BigDecimal>();
        w.put(1, bd("30")); w.put(2, bd("30")); w.put(3, bd("20")); w.put(4, bd("30"));
        var ws = SplitCalculator.split(new BigDecimal("3240.50"), w);
        check(ws.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add).compareTo(new BigDecimal("3240.50")) == 0, "weighted split sums to total");

        // settle-up: A is owed 90, B owes 60, C owes 30 -> two payments
        var plan = SettleUp.plan(List.of(
            new Balance(1, "A", bd("90"), bd("0"), bd("0"), bd("0")),
            new Balance(2, "B", bd("0"), bd("60"), bd("0"), bd("0")),
            new Balance(3, "C", bd("0"), bd("30"), bd("0"), bd("0"))));
        check(plan.size() == 2, "settle-up uses 2 payments");

        try { SplitCalculator.split(bd("-5"), w); check(false, "negative total rejected"); }
        catch (IllegalArgumentException e) { check(true, "negative total rejected"); }
        // JSON: round trip keeps exact money and escapes text
        Object o = Json.parse("{\"t\":\"a\\\"b\",\"n\":12.50,\"l\":[1,true,null],\"m\":{\"x\":\"\\u20b9\"}}");
        String back = Json.write(o);
        check(back.equals("{\"t\":\"a\\\"b\",\"n\":12.50,\"l\":[1,true,null],\"m\":{\"x\":\"\u20b9\"}}"), "json round trip");
        try { Json.parse("{bad"); check(false, "bad json rejected"); } catch (IllegalArgumentException e) { check(true, "bad json rejected"); }
        System.out.println("All tests passed.");
    }
    static BigDecimal bd(String s) { return new BigDecimal(s); }
    static void check(boolean ok, String name) {
        System.out.println((ok ? "  PASS  " : "  FAIL  ") + name);
        if (!ok) System.exit(1);
    }
}
