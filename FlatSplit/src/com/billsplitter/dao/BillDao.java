package com.billsplitter.dao;

import com.billsplitter.db.Db;
import com.billsplitter.model.Models.*;
import java.math.BigDecimal;
import java.sql.*;
import java.time.LocalDate;
import java.util.*;

public class BillDao {

    /** Inserts the bill and all its shares in ONE transaction: either everything is saved or nothing. */
    public int insert(String title, Category cat, BigDecimal total, int paidBy, LocalDate date,
                      SplitType type, Map<Integer, BigDecimal> weights, Map<Integer, BigDecimal> amounts) throws SQLException {
        String billSql  = "INSERT INTO bill(title, category, total, paid_by, bill_date, split_type) VALUES (?,?,?,?,?,?)";
        String shareSql = "INSERT INTO bill_share(bill_id, flatmate_id, weight, amount) VALUES (?,?,?,?)";
        try (Connection c = Db.get()) {
            c.setAutoCommit(false);
            try (PreparedStatement bp = c.prepareStatement(billSql, Statement.RETURN_GENERATED_KEYS);
                 PreparedStatement sp = c.prepareStatement(shareSql)) {
                bp.setString(1, title);
                bp.setString(2, cat.name());
                bp.setBigDecimal(3, total);
                bp.setInt(4, paidBy);
                bp.setDate(5, java.sql.Date.valueOf(date));
                bp.setString(6, type.name());
                bp.executeUpdate();
                int billId;
                try (ResultSet rs = bp.getGeneratedKeys()) { rs.next(); billId = rs.getInt(1); }

                for (var e : amounts.entrySet()) {
                    sp.setInt(1, billId);
                    sp.setInt(2, e.getKey());
                    sp.setBigDecimal(3, weights.get(e.getKey()));
                    sp.setBigDecimal(4, e.getValue());
                    sp.addBatch();
                }
                sp.executeBatch();
                c.commit();
                return billId;
            } catch (SQLException ex) {
                c.rollback();
                throw ex;
            }
        }
    }

    public List<Bill> listAll() throws SQLException {
        String billSql = """
            SELECT b.id, b.title, b.category, b.total, f.name, b.bill_date, b.split_type, b.paid_by
            FROM bill b JOIN flatmate f ON f.id = b.paid_by
            ORDER BY b.bill_date, b.id""";
        String shareSql = """
            SELECT s.flatmate_id, f.name, s.weight, s.amount
            FROM bill_share s JOIN flatmate f ON f.id = s.flatmate_id
            WHERE s.bill_id = ? ORDER BY f.id""";
        List<Bill> out = new ArrayList<>();
        try (Connection c = Db.get(); Statement st = c.createStatement();
             ResultSet rs = st.executeQuery(billSql);
             PreparedStatement sp = c.prepareStatement(shareSql)) {
            while (rs.next()) {
                int id = rs.getInt(1);
                List<Share> shares = new ArrayList<>();
                sp.setInt(1, id);
                try (ResultSet sr = sp.executeQuery()) {
                    while (sr.next()) shares.add(new Share(sr.getInt(1), sr.getString(2), sr.getBigDecimal(3), sr.getBigDecimal(4)));
                }
                out.add(new Bill(id, rs.getString(2), Category.valueOf(rs.getString(3)), rs.getBigDecimal(4),
                        rs.getString(5), rs.getInt(8), rs.getDate(6).toLocalDate(), SplitType.valueOf(rs.getString(7)), shares));
            }
        }
        return out;
    }

    public int delete(int id) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement("DELETE FROM bill WHERE id = ?")) {
            ps.setInt(1, id);
            return ps.executeUpdate();   // bill_share rows go with it (ON DELETE CASCADE)
        }
    }

    /** Deletes every payment and every bill (shares go with their bills) in one transaction. Flatmates are kept. */
    public void clearAll() throws SQLException {
        try (Connection c = Db.get()) {
            c.setAutoCommit(false);
            try (Statement st = c.createStatement()) {
                st.executeUpdate("DELETE FROM settlement");
                st.executeUpdate("DELETE FROM bill");     // bill_share rows cascade
                c.commit();
            } catch (SQLException ex) {
                c.rollback();
                throw ex;
            }
        }
    }

    /**
     * UPDATE: change a bill and recalculate its shares, all in ONE transaction.
     * Steps: UPDATE the bill row, DELETE its old shares, INSERT the new shares, COMMIT (or ROLLBACK on any error).
     * Returns false when the bill does not exist.
     */
    public boolean update(int id, String title, Category cat, BigDecimal total, int paidBy, LocalDate date,
                          SplitType type, Map<Integer, BigDecimal> weights, Map<Integer, BigDecimal> amounts) throws SQLException {
        String billSql  = "UPDATE bill SET title = ?, category = ?, total = ?, paid_by = ?, bill_date = ?, split_type = ? WHERE id = ?";
        String delSql   = "DELETE FROM bill_share WHERE bill_id = ?";
        String shareSql = "INSERT INTO bill_share(bill_id, flatmate_id, weight, amount) VALUES (?,?,?,?)";
        try (Connection c = Db.get()) {
            c.setAutoCommit(false);
            try (PreparedStatement bp = c.prepareStatement(billSql);
                 PreparedStatement dp = c.prepareStatement(delSql);
                 PreparedStatement sp = c.prepareStatement(shareSql)) {
                bp.setString(1, title);
                bp.setString(2, cat.name());
                bp.setBigDecimal(3, total);
                bp.setInt(4, paidBy);
                bp.setDate(5, java.sql.Date.valueOf(date));
                bp.setString(6, type.name());
                bp.setInt(7, id);
                if (bp.executeUpdate() == 0) { c.rollback(); return false; }

                dp.setInt(1, id);
                dp.executeUpdate();
                for (var e : amounts.entrySet()) {
                    sp.setInt(1, id);
                    sp.setInt(2, e.getKey());
                    sp.setBigDecimal(3, weights.get(e.getKey()));
                    sp.setBigDecimal(4, e.getValue());
                    sp.addBatch();
                }
                sp.executeBatch();
                c.commit();
                return true;
            } catch (SQLException ex) {
                c.rollback();
                throw ex;
            }
        }
    }

    /** True when the payer or anyone in the bill has been removed (soft deleted). Such a bill must not be edited. */
    public boolean hasRemovedParticipant(int id) throws SQLException {
        String sql = """
            SELECT COUNT(*) FROM (SELECT paid_by AS fid FROM bill WHERE id = ?
                                  UNION SELECT flatmate_id FROM bill_share WHERE bill_id = ?) x
            JOIN flatmate f ON f.id = x.fid WHERE f.active = 0""";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, id);
            ps.setInt(2, id);
            try (ResultSet rs = ps.executeQuery()) { rs.next(); return rs.getInt(1) > 0; }
        }
    }
}
