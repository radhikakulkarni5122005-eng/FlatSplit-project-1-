package com.billsplitter.web;

import com.billsplitter.dao.*;
import com.billsplitter.db.Db;
import com.billsplitter.model.Models.*;
import com.billsplitter.service.*;
import com.sun.net.httpserver.*;
import java.io.*;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.concurrent.Executors;

/** REST API (/api/...) plus static hosting of the frontend, using only the JDK's built-in HTTP server. */
public class WebApp {
    private static final FlatmateDao flatmates = new FlatmateDao();
    private static final BillDao bills = new BillDao();
    private static final SettlementDao settlements = new SettlementDao();
    private static final BillService svc = new BillService();

    private static final ThreadLocal<Integer> STATUS = ThreadLocal.withInitial(() -> 200);

    static final class ApiException extends RuntimeException {
        final int status;
        ApiException(int status, String msg) { super(msg); this.status = status; }
    }

    public static void main(String[] args) throws Exception {
        Db.initSchema();
        int port = Integer.parseInt(System.getenv().getOrDefault("PORT", "8080"));
        Path web = Path.of(System.getenv().getOrDefault("FRONTEND_DIR", "frontend")).toAbsolutePath().normalize();
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/api", WebApp::api);
        server.createContext("/", ex -> serveStatic(ex, web));
        server.setExecutor(Executors.newFixedThreadPool(8));
        server.start();
        String url = "http://localhost:" + port;
        System.out.println("FlatSplit running ->  " + url + "   (frontend: " + web + ")");
        openBrowser(url);
    }

    /** Opens the app in the default browser. Set OPEN_BROWSER=false to turn this off. Never stops the server if it fails. */
    private static void openBrowser(String url) {
        if ("false".equalsIgnoreCase(System.getenv("OPEN_BROWSER"))) return;
        try {
            if (!java.awt.GraphicsEnvironment.isHeadless() && java.awt.Desktop.isDesktopSupported()
                    && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.BROWSE)) {
                java.awt.Desktop.getDesktop().browse(java.net.URI.create(url));
                return;
            }
            String os = System.getProperty("os.name").toLowerCase();
            if (os.contains("win")) new ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", url).start();
            else if (os.contains("mac")) new ProcessBuilder("open", url).start();
            else new ProcessBuilder("xdg-open", url).start();
        } catch (Exception e) {
            System.out.println("Could not open the browser automatically. Please open this address yourself: " + url);
        }
    }

    // ------------------------------------------------------------------ plumbing
    private static void api(HttpExchange ex) throws IOException {
        STATUS.set(200);
        int status = 200;
        Object body;
        try {
            body = route(ex);
            status = STATUS.get();
        } catch (ApiException e) {
            status = e.status; body = map("error", e.getMessage());
        } catch (IllegalArgumentException | ArithmeticException | DateTimeParseException | ClassCastException e) {
            status = 400; body = map("error", e.getMessage() == null ? "Bad request" : e.getMessage());
        } catch (SQLIntegrityConstraintViolationException e) {
            status = 409; body = map("error", "That value already exists or refers to a missing record.");
        } catch (SQLException e) {
            status = 500; body = map("error", "Database error: " + e.getMessage());
        } catch (Exception e) {
            status = 500; body = map("error", "Server error: " + e);
        }
        System.out.printf("%s %s -> %d%n", ex.getRequestMethod(), ex.getRequestURI().getPath(), status);
        byte[] out = Json.write(body).getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(status, out.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(out); }
    }

    private static Object route(HttpExchange ex) throws Exception {
        String m = ex.getRequestMethod();
        String[] seg = ex.getRequestURI().getPath().split("/");   // "", "api", resource, id?
        String res = seg.length > 2 ? seg[2] : "";
        Integer id = seg.length > 3 ? Integer.valueOf(seg[3]) : null;
        return switch (res) {
            case "flatmates" -> flatmatesRoute(m, id, ex);
            case "bills" -> billsRoute(m, id, ex);
            case "payments" -> paymentsRoute(m, id, ex);
            case "balances" -> { only(m, "GET"); yield balancesJson(); }
            case "settle-plan" -> {
                only(m, "GET");
                List<Object> l = new ArrayList<>();
                for (Transfer t : svc.settlePlan())
                    l.add(map("fromId", t.fromId(), "from", t.from(), "toId", t.toId(), "to", t.to(), "amount", t.amount()));
                yield l;
            }
            case "reset" -> { only(m, "POST"); bills.clearAll(); yield map("ok", true); }
            default -> throw new ApiException(404, "Unknown endpoint");
        };
    }

    private static void only(String actual, String expected) {
        if (!actual.equals(expected)) throw new ApiException(405, "Method not allowed");
    }

    // ------------------------------------------------------------------ resources
    private static Object flatmatesRoute(String m, Integer id, HttpExchange ex) throws Exception {
        switch (m) {
            case "GET":
                return flatmates.listActive().stream().map(f -> map("id", f.id(), "name", f.name(), "email", f.email())).toList();
            case "POST": {
                Map<String, Object> j = json(ex);
                String name = req(j, "name", 60), email = req(j, "email", 120).toLowerCase();
                if (!email.contains("@")) throw new ApiException(400, "Enter a valid email address");
                if (flatmates.findByName(name).isPresent()) throw new ApiException(409, "A flatmate named " + name + " already exists");
                int nid = flatmates.add(name, email);
                STATUS.set(201);
                return map("id", nid, "name", name, "email", email);
            }
            case "PUT": {   // UPDATE a flatmate's name and email
                if (id == null) throw new ApiException(400, "Missing id");
                Map<String, Object> j = json(ex);
                String name = req(j, "name", 60), email = req(j, "email", 120).toLowerCase();
                if (!email.contains("@")) throw new ApiException(400, "Enter a valid email address");
                var same = flatmates.findByName(name);
                if (same.isPresent() && same.get().id() != id) throw new ApiException(409, "A flatmate named " + name + " already exists");
                if (flatmates.update(id, name, email) == 0) throw new ApiException(404, "Flatmate not found");
                return map("id", id, "name", name, "email", email);
            }
            case "DELETE": {
                if (id == null) throw new ApiException(400, "Missing id");
                Balance b = svc.balances().stream().filter(x -> x.flatmateId() == id).findFirst()
                        .orElseThrow(() -> new ApiException(404, "Flatmate not found"));
                if (b.net().signum() != 0)
                    throw new ApiException(409, b.name() + " still has a balance of ₹" + b.net().abs().toPlainString() + ". Settle up first.");
                flatmates.deactivate(id);
                return map("ok", true);
            }
            default: throw new ApiException(405, "Method not allowed");
        }
    }

    private static Object billsRoute(String m, Integer id, HttpExchange ex) throws Exception {
        switch (m) {
            case "GET": {
                List<Object> out = new ArrayList<>();
                for (Bill b : svc.allBills()) {
                    List<Object> shares = new ArrayList<>();
                    for (Share s : b.shares())
                        shares.add(map("flatmateId", s.flatmateId(), "name", s.name(), "weight", s.weight(), "amount", s.amount()));
                    out.add(map("id", b.id(), "title", b.title(), "category", b.category(), "total", b.total(),
                            "paidBy", b.paidBy(), "paidById", b.paidById(), "date", b.date(), "splitType", b.splitType(), "shares", shares));
                }
                return out;
            }
            case "POST": {
                Map<String, Object> j = json(ex);
                BillInput in = parseBill(j);
                int nid = svc.addBill(in.title(), in.cat(), in.total(), in.paidBy(), in.date(), in.weights(), in.parts());
                STATUS.set(201);
                return map("id", nid);
            }
            case "PUT": {   // UPDATE a bill: the form sends the same JSON as when adding
                if (id == null) throw new ApiException(400, "Missing id");
                if (bills.hasRemovedParticipant(id))
                    throw new ApiException(409, "This bill involves a flatmate who was removed, so it cannot be edited. Delete it and add it again.");
                BillInput in = parseBill(json(ex));
                if (!svc.updateBill(id, in.title(), in.cat(), in.total(), in.paidBy(), in.date(), in.weights(), in.parts()))
                    throw new ApiException(404, "Bill not found");
                return map("ok", true);
            }
            case "DELETE": {
                if (id == null) throw new ApiException(400, "Missing id");
                if (bills.delete(id) == 0) throw new ApiException(404, "Bill not found");
                return map("ok", true);
            }
            default: throw new ApiException(405, "Method not allowed");
        }
    }

    private record BillInput(String title, Category cat, BigDecimal total, int paidBy, LocalDate date,
                             Map<Integer, BigDecimal> weights, List<Integer> parts) {}

    /** Reads and checks the JSON of a bill (used by both POST = create and PUT = update). */
    private static BillInput parseBill(Map<String, Object> j) throws SQLException {
        String title = req(j, "title", 100);
                Category cat;
                try { cat = Category.valueOf(req(j, "category", 20).toUpperCase()); }
                catch (IllegalArgumentException e) { throw new ApiException(400, "Unknown category. Use one of " + Arrays.toString(Category.values())); }
                BigDecimal total = money(j, "total");
                int paidBy = intOf(j, "paidBy");
                LocalDate date = j.get("date") == null || j.get("date").toString().isBlank() ? LocalDate.now() : LocalDate.parse(j.get("date").toString());
                Set<Integer> active = new TreeSet<>();
                flatmates.listActive().forEach(f -> active.add(f.id()));
                if (!active.contains(paidBy)) throw new ApiException(400, "Payer is not an active flatmate");

                Map<Integer, BigDecimal> weights = null;
                List<Integer> parts = new ArrayList<>();
                if ("WEIGHTED".equalsIgnoreCase(String.valueOf(j.get("splitType")))) {
                    if (!(j.get("weights") instanceof Map<?, ?> wm)) throw new ApiException(400, "weights are required for a weighted split");
                    weights = new TreeMap<>();
                    for (var e : wm.entrySet()) {
                        int pid = Integer.parseInt(e.getKey().toString());
                        BigDecimal w = (BigDecimal) e.getValue();
                        if (w.signum() <= 0) continue;
                        if (!active.contains(pid)) throw new ApiException(400, "Unknown flatmate " + pid);
                        weights.put(pid, w);
                    }
                    if (weights.isEmpty()) throw new ApiException(400, "Give at least one flatmate a weight above zero");
                } else {
                    if (j.get("participants") instanceof List<?> l && !l.isEmpty()) {
                        for (Object o : l) parts.add(((BigDecimal) o).intValueExact());
                    } else parts.addAll(active);
                    for (int p : parts) if (!active.contains(p)) throw new ApiException(400, "Unknown flatmate " + p);
                    Collections.sort(parts);
                }
        return new BillInput(title, cat, total, paidBy, date, weights, parts);
    }

    private static Object paymentsRoute(String m, Integer id, HttpExchange ex) throws Exception {
        switch (m) {
            case "GET": return settlements.list();
            case "POST": {
                Map<String, Object> j = json(ex);
                int from = intOf(j, "from"), to = intOf(j, "to");
                BigDecimal amount = money(j, "amount");
                Set<Integer> active = new HashSet<>();
                flatmates.listActive().forEach(f -> active.add(f.id()));
                if (!active.contains(from) || !active.contains(to)) throw new ApiException(400, "Unknown flatmate");
                svc.recordPayment(from, to, amount);
                STATUS.set(201);
                return map("ok", true);
            }
            case "DELETE": {
                if (id == null) throw new ApiException(400, "Missing id");
                if (settlements.delete(id) == 0) throw new ApiException(404, "Payment not found");
                return map("ok", true);
            }
            default: throw new ApiException(405, "Method not allowed");
        }
    }

    private static List<Object> balancesJson() throws SQLException {
        List<Object> l = new ArrayList<>();
        for (Balance b : svc.balances())
            l.add(map("flatmateId", b.flatmateId(), "name", b.name(), "paid", b.paid(), "owed", b.owed(),
                    "settled", b.sent().subtract(b.received()), "net", b.net()));
        return l;
    }

    // ------------------------------------------------------------------ helpers
    private static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> json(HttpExchange ex) throws IOException {
        String s = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        if (s.isBlank()) return new LinkedHashMap<>();
        Object o = Json.parse(s);
        if (!(o instanceof Map)) throw new ApiException(400, "Expected a JSON object");
        return (Map<String, Object>) o;
    }

    private static String req(Map<String, Object> j, String k, int max) {
        Object o = j.get(k);
        if (o == null || o.toString().isBlank()) throw new ApiException(400, k + " is required");
        String s = o.toString().trim();
        if (s.length() > max) throw new ApiException(400, k + " is too long (max " + max + ")");
        return s;
    }

    private static int intOf(Map<String, Object> j, String k) {
        if (!(j.get(k) instanceof BigDecimal b)) throw new ApiException(400, k + " must be a number");
        return b.intValueExact();
    }

    private static BigDecimal money(Map<String, Object> j, String k) {
        if (!(j.get(k) instanceof BigDecimal b)) throw new ApiException(400, k + " must be a number");
        if (b.signum() <= 0) throw new ApiException(400, k + " must be greater than zero");
        if (b.stripTrailingZeros().scale() > 2) throw new ApiException(400, k + " can have at most 2 decimal places");
        if (b.compareTo(new BigDecimal("99999999.99")) > 0) throw new ApiException(400, k + " is too large");
        return b.setScale(2);
    }

    // ------------------------------------------------------------------ static frontend
    private static final Map<String, String> TYPES = Map.of(
            "html", "text/html; charset=utf-8", "css", "text/css; charset=utf-8",
            "js", "text/javascript; charset=utf-8", "svg", "image/svg+xml", "png", "image/png", "ico", "image/x-icon");

    private static void serveStatic(HttpExchange ex, Path web) throws IOException {
        String p = ex.getRequestURI().getPath();
        if (p.equals("/")) p = "/index.html";
        Path f = web.resolve(p.substring(1)).normalize();
        if (!f.startsWith(web) || !Files.isRegularFile(f)) {
            byte[] nf = "404 Not found".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(404, nf.length);
            try (OutputStream os = ex.getResponseBody()) { os.write(nf); }
            return;
        }
        String name = f.getFileName().toString();
        String ext = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1) : "";
        byte[] b = Files.readAllBytes(f);
        ex.getResponseHeaders().set("Content-Type", TYPES.getOrDefault(ext, "application/octet-stream"));
        ex.getResponseHeaders().set("Cache-Control", "no-cache");
        ex.sendResponseHeaders(200, b.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(b); }
    }
}
