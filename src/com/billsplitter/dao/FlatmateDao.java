package com.billsplitter.dao;

import com.billsplitter.db.Db;
import com.billsplitter.model.Models.Flatmate;
import java.sql.*;
import java.util.*;

public class FlatmateDao {

    public int add(String name, String email) throws SQLException {
        String sql = "INSERT INTO flatmate(name, email) VALUES (?, ?)";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, name);
            ps.setString(2, email);
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) { rs.next(); return rs.getInt(1); }
        }
    }

    public List<Flatmate> listActive() throws SQLException {
        List<Flatmate> out = new ArrayList<>();
        try (Connection c = Db.get(); Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT id, name, email FROM flatmate WHERE active = 1 ORDER BY id")) {
            while (rs.next()) out.add(new Flatmate(rs.getInt(1), rs.getString(2), rs.getString(3)));
        }
        return out;
    }

    public Optional<Flatmate> findByName(String name) throws SQLException {
        String sql = "SELECT id, name, email FROM flatmate WHERE LOWER(name) = LOWER(?) AND active = 1";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, name);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(new Flatmate(rs.getInt(1), rs.getString(2), rs.getString(3)))
                                 : Optional.empty();
            }
        }
    }

    /** Soft delete: past bills stay intact so balances remain correct. */
    public void deactivate(int id) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement("UPDATE flatmate SET active = 0 WHERE id = ?")) {
            ps.setInt(1, id);
            ps.executeUpdate();
        }
    }

    /** UPDATE: change a flatmate's name and email. Returns the number of rows changed (0 = not found). */
    public int update(int id, String name, String email) throws SQLException {
        String sql = "UPDATE flatmate SET name = ?, email = ? WHERE id = ? AND active = 1";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, name);
            ps.setString(2, email);
            ps.setInt(3, id);
            return ps.executeUpdate();
        }
    }
}
