package com.billsplitter.dao;

import com.billsplitter.db.Db;
import com.billsplitter.model.Models.Balance;
import java.math.BigDecimal;
import java.sql.*;
import java.time.LocalDate;
import java.util.*;

public class SettlementDao {

    /** One SQL statement computes everyone's running position from bills, shares and payments. */
    public List<Balance> balances() throws SQLException {
        String sql = """
            SELECT f.id, f.name,
              COALESCE((SELECT SUM(total)  FROM bill       WHERE paid_by     = f.id), 0) AS paid,
              COALESCE((SELECT SUM(amount) FROM bill_share WHERE flatmate_id = f.id), 0) AS owed,
              COALESCE((SELECT SUM(amount) FROM settlement WHERE from_id     = f.id), 0) AS sent,
              COALESCE((SELECT SUM(amount) FROM settlement WHERE to_id       = f.id), 0) AS received
            FROM flatmate f WHERE f.active = 1 ORDER BY f.id""";
        List<Balance> out = new ArrayList<>();
        try (Connection c = Db.get(); Statement st = c.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            while (rs.next())
                out.add(new Balance(rs.getInt(1), rs.getString(2), rs.getBigDecimal(3), rs.getBigDecimal(4),
                        rs.getBigDecimal(5), rs.getBigDecimal(6)));
        }
        return out;
    }

    public void record(int fromId, int toId, BigDecimal amount, LocalDate on) throws SQLException {
        String sql = "INSERT INTO settlement(from_id, to_id, amount, settled_on) VALUES (?,?,?,?)";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, fromId);
            ps.setInt(2, toId);
            ps.setBigDecimal(3, amount);
            ps.setDate(4, java.sql.Date.valueOf(on));
            ps.executeUpdate();
        }
    }

    /** Payment history, newest first. */
    public List<Map<String, Object>> list() throws SQLException {
        String sql = """
            SELECT s.id, s.from_id, a.name, s.to_id, b.name, s.amount, s.settled_on
            FROM settlement s JOIN flatmate a ON a.id = s.from_id JOIN flatmate b ON b.id = s.to_id
            ORDER BY s.id DESC""";
        List<Map<String, Object>> out = new ArrayList<>();
        try (Connection c = Db.get(); Statement st = c.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("id", rs.getInt(1));
                m.put("fromId", rs.getInt(2));
                m.put("from", rs.getString(3));
                m.put("toId", rs.getInt(4));
                m.put("to", rs.getString(5));
                m.put("amount", rs.getBigDecimal(6));
                m.put("date", rs.getDate(7).toLocalDate());
                out.add(m);
            }
        }
        return out;
    }

    public int delete(int id) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement("DELETE FROM settlement WHERE id = ?")) {
            ps.setInt(1, id);
            return ps.executeUpdate();
        }
    }
}
