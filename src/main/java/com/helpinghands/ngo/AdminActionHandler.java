package com.helpinghands.ngo;

import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Map;

public final class AdminActionHandler {
    private AdminActionHandler() {}

    public static void handle(HttpExchange exchange) throws IOException {
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            Web.text(exchange, 405, "Admin actions must use POST."); return;
        }
        LoginHandler.Session session = LoginHandler.getSession(exchange);
        if (session == null) { Web.redirect(exchange, "/#login"); return; }
        if (!"ADMIN".equals(session.role)) { Web.text(exchange, 403, "Administrator access is required."); return; }
        Map<String, String> form;
        try { form = Web.readForm(exchange); }
        catch (IllegalArgumentException ex) { Web.text(exchange, 413, ex.getMessage()); return; }
        if (!LoginHandler.validCsrf(session, form.get("csrf"))) {
            Web.text(exchange, 403, "Security check failed. Refresh the admin page and try again."); return;
        }
        String action = Web.value(form, "action");
        try {
            switch (action) {
                case "campaign_create" -> createCampaign(form);
                case "campaign_status" -> updateCampaignStatus(form);
                case "donation_status" -> updateDonationStatus(form);
                case "resource_create" -> createResource(form);
                case "beneficiary_create" -> createBeneficiary(form);
                case "distribution_create" -> createDistribution(form);
                default -> { Web.text(exchange, 400, "Unknown admin action."); return; }
            }
            Web.redirect(exchange, "/admin");
        } catch (IllegalArgumentException ex) {
            Web.text(exchange, 400, ex.getMessage());
        } catch (SQLException ex) {
            ex.printStackTrace(); Web.text(exchange, 500, "Database operation failed. Check the server terminal for details.");
        }
    }

    private static void createCampaign(Map<String, String> f) throws SQLException {
        String name = Web.value(f, "campaign_name");
        String description = Web.value(f, "description");
        String targetText = Web.value(f, "target_amount");
        if (name.isEmpty() || name.length() > 150 || description.length() > 10000) throw new IllegalArgumentException("Enter a campaign name and a shorter description.");
        BigDecimal target = null;
        if (!targetText.isEmpty()) {
            try { target = new BigDecimal(targetText); }
            catch (NumberFormatException ex) { throw new IllegalArgumentException("Enter a valid target amount."); }
            if (target.compareTo(BigDecimal.ZERO) <= 0 || target.compareTo(new BigDecimal("99999999")) > 0 || target.scale() > 2)
                throw new IllegalArgumentException("Target amount must be positive and have no more than two decimal places.");
        }
        Date start = parseDate(Web.value(f, "start_date"));
        Date end = parseDate(Web.value(f, "end_date"));
        if (start != null && end != null && end.before(start)) throw new IllegalArgumentException("End date cannot be before start date.");
        String sql = "INSERT INTO campaigns (campaign_name,description,target_amount,start_date,end_date,status) VALUES (?,?,?,?,?,'ACTIVE')";
        try (Connection con = DBConnection.getConnection(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, name); ps.setString(2, description);
            if (target == null) ps.setNull(3, java.sql.Types.DECIMAL); else ps.setBigDecimal(3, target);
            if (start == null) ps.setNull(4, java.sql.Types.DATE); else ps.setDate(4, start);
            if (end == null) ps.setNull(5, java.sql.Types.DATE); else ps.setDate(5, end);
            ps.executeUpdate();
        }
    }

    private static void updateCampaignStatus(Map<String, String> f) throws SQLException {
        int id = positiveInt(Web.value(f, "campaign_id"), "campaign");
        String status = Web.value(f, "status");
        if (!(status.equals("ACTIVE") || status.equals("COMPLETED") || status.equals("CANCELLED"))) throw new IllegalArgumentException("Invalid campaign status.");
        try (Connection con = DBConnection.getConnection(); PreparedStatement ps = con.prepareStatement("UPDATE campaigns SET status=? WHERE campaign_id=?")) {
            ps.setString(1, status); ps.setInt(2, id);
            if (ps.executeUpdate() == 0) throw new IllegalArgumentException("Campaign not found.");
        }
    }

    private static void updateDonationStatus(Map<String, String> f) throws SQLException {
        int id = positiveInt(Web.value(f, "donation_id"), "donation");
        String newStatus = Web.value(f, "status");
        if (!(newStatus.equals("SUCCESS") || newStatus.equals("FAILED"))) throw new IllegalArgumentException("Invalid donation status.");
        try (Connection con = DBConnection.getConnection()) {
            con.setAutoCommit(false);
            try {
                BigDecimal amount;
                int campaignId;
                String oldStatus;
                try (PreparedStatement ps = con.prepareStatement("SELECT amount,campaign_id,status FROM donations WHERE donation_id=? FOR UPDATE")) {
                    ps.setInt(1, id);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) throw new IllegalArgumentException("Donation not found.");
                        amount = rs.getBigDecimal("amount"); campaignId = rs.getInt("campaign_id");
                        oldStatus = rs.getString("status");
                        if (rs.wasNull()) campaignId = 0;
                    }
                }
                if (!newStatus.equals(oldStatus)) {
                    try (PreparedStatement ps = con.prepareStatement("UPDATE donations SET status=? WHERE donation_id=?")) {
                        ps.setString(1, newStatus); ps.setInt(2, id); ps.executeUpdate();
                    }
                    if (campaignId > 0 && amount != null) {
                        BigDecimal delta = BigDecimal.ZERO;
                        if ("SUCCESS".equals(newStatus) && !"SUCCESS".equals(oldStatus)) delta = amount;
                        if (!"SUCCESS".equals(newStatus) && "SUCCESS".equals(oldStatus)) delta = amount.negate();
                        if (delta.compareTo(BigDecimal.ZERO) != 0) {
                            try (PreparedStatement ps = con.prepareStatement("UPDATE campaigns SET collected_amount=GREATEST(0, COALESCE(collected_amount,0)+?) WHERE campaign_id=?")) {
                                ps.setBigDecimal(1, delta); ps.setInt(2, campaignId); ps.executeUpdate();
                            }
                        }
                    }
                }
                con.commit();
            } catch (Exception ex) {
                con.rollback();
                if (ex instanceof SQLException sqlEx) throw sqlEx;
                if (ex instanceof IllegalArgumentException argEx) throw argEx;
                throw new SQLException("Unable to update donation.", ex);
            } finally {
                con.setAutoCommit(true);
            }
        }
    }

    private static void createResource(Map<String, String> f) throws SQLException {
        String name = Web.value(f, "resource_name");
        String category = Web.value(f, "category");
        String unit = Web.value(f, "unit");
        String description = Web.value(f, "description");
        if (name.isEmpty() || name.length() > 100 || category.length() > 50 || unit.length() > 30 || description.length() > 10000)
            throw new IllegalArgumentException("Enter a resource name and check the field lengths.");
        int quantity = positiveInt(Web.value(f, "quantity"), "quantity");
        Date received = parseDate(Web.value(f, "received_date"));
        String sql = "INSERT INTO resources (resource_name,category,quantity,unit,description,received_date,status) VALUES (?,?,?,?,?,?,'AVAILABLE')";
        try (Connection con = DBConnection.getConnection(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, name); setNullable(ps, 2, category); ps.setInt(3, quantity);
            setNullable(ps, 4, unit); setNullable(ps, 5, description);
            if (received == null) ps.setNull(6, java.sql.Types.DATE); else ps.setDate(6, received);
            ps.executeUpdate();
        }
    }

    private static void createBeneficiary(Map<String, String> f) throws SQLException {
        String name = Web.value(f, "full_name");
        String phone = Web.value(f, "phone");
        String address = Web.value(f, "address");
        String assistance = Web.value(f, "assistance_type");
        if (name.isEmpty() || name.length() > 100 || phone.length() > 15 || assistance.length() > 100 || address.length() > 10000)
            throw new IllegalArgumentException("Enter a beneficiary name and check the field lengths.");
        String sql = "INSERT INTO beneficiaries (full_name,phone,address,assistance_type) VALUES (?,?,?,?)";
        try (Connection con = DBConnection.getConnection(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, name); setNullable(ps, 2, phone); setNullable(ps, 3, address); setNullable(ps, 4, assistance); ps.executeUpdate();
        }
    }

    private static void createDistribution(Map<String, String> f) throws SQLException {
        int resourceId = positiveInt(Web.value(f, "resource_id"), "resource");
        int beneficiaryId = positiveInt(Web.value(f, "beneficiary_id"), "beneficiary");
        int quantity = positiveInt(Web.value(f, "quantity"), "quantity");
        Date date = parseDate(Web.value(f, "distribution_date"));
        String notes = Web.value(f, "notes");
        if (notes.length() > 10000) throw new IllegalArgumentException("Distribution notes are too long.");

        try (Connection con = DBConnection.getConnection()) {
            con.setAutoCommit(false);
            try {
                int available;
                String status;
                try (PreparedStatement ps = con.prepareStatement("SELECT quantity,status FROM resources WHERE resource_id=? FOR UPDATE")) {
                    ps.setInt(1, resourceId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) throw new IllegalArgumentException("Resource not found.");
                        available = rs.getInt("quantity"); status = rs.getString("status");
                    }
                }
                if (!"AVAILABLE".equals(status) || quantity > available) throw new IllegalArgumentException("The selected resource does not have enough available quantity.");
                try (PreparedStatement ps = con.prepareStatement("SELECT beneficiary_id FROM beneficiaries WHERE beneficiary_id=?")) {
                    ps.setInt(1, beneficiaryId);
                    try (ResultSet rs = ps.executeQuery()) { if (!rs.next()) throw new IllegalArgumentException("Beneficiary not found."); }
                }
                String insert = "INSERT INTO distributions (resource_id,beneficiary_id,quantity,distribution_date,notes) VALUES (?,?,?,?,?)";
                try (PreparedStatement ps = con.prepareStatement(insert)) {
                    ps.setInt(1, resourceId); ps.setInt(2, beneficiaryId); ps.setInt(3, quantity);
                    if (date == null) ps.setDate(4, new Date(System.currentTimeMillis())); else ps.setDate(4, date);
                    setNullable(ps, 5, notes); ps.executeUpdate();
                }
                int left = available - quantity;
                try (PreparedStatement ps = con.prepareStatement("UPDATE resources SET quantity=?,status=? WHERE resource_id=?")) {
                    ps.setInt(1, left); ps.setString(2, left == 0 ? "DISTRIBUTED" : "AVAILABLE"); ps.setInt(3, resourceId); ps.executeUpdate();
                }
                con.commit();
            } catch (Exception ex) {
                con.rollback();
                if (ex instanceof SQLException sqlEx) throw sqlEx;
                if (ex instanceof IllegalArgumentException argEx) throw argEx;
                throw new SQLException("Unable to save distribution.", ex);
            } finally {
                con.setAutoCommit(true);
            }
        }
    }

    private static Date parseDate(String value) {
        if (value == null || value.isBlank()) return null;
        try { return Date.valueOf(value); }
        catch (IllegalArgumentException ex) { throw new IllegalArgumentException("Enter a valid date."); }
    }
    private static int positiveInt(String value, String field) {
        try { int number = Integer.parseInt(value); if (number <= 0) throw new NumberFormatException(); return number; }
        catch (NumberFormatException ex) { throw new IllegalArgumentException("Enter a valid " + field + " value."); }
    }
    private static void setNullable(PreparedStatement ps, int index, String value) throws SQLException {
        if (value == null || value.isBlank()) ps.setNull(index, java.sql.Types.VARCHAR); else ps.setString(index, value);
    }
}
