package com.rewardpay.data;

import com.rewardpay.core.ClaimStatus;
import com.rewardpay.core.Model.Claim;
import com.rewardpay.core.Model.Payout;
import com.rewardpay.payout.PayoutGateway.Result;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/** Claim aur payout tables. Status sirf conditional UPDATE se badalta hai. */
@Repository
public class ClaimRepository {
    private static final String SELECT = "SELECT c.*, g.name campaign_name, "
            + "(SELECT p.utr FROM payout p WHERE p.claim_id=c.id ORDER BY p.id DESC LIMIT 1) utr "
            + "FROM claim c JOIN campaign g ON g.id=c.campaign_id ";
    private static final RowMapper<Claim> CLAIM = (rs, i) -> new Claim(rs.getLong("id"), rs.getString("reference"),
            rs.getLong("code_id"), rs.getLong("campaign_id"), rs.getString("campaign_name"), rs.getString("mobile"),
            rs.getString("name"), rs.getString("upi_id"), rs.getLong("amount_paise"),
            ClaimStatus.valueOf(rs.getString("status")), rs.getString("note"), rs.getString("utr"),
            rs.getObject("created_at", LocalDateTime.class), rs.getObject("updated_at", LocalDateTime.class));
    private static final RowMapper<Payout> PAYOUT = (rs, i) -> new Payout(rs.getLong("id"), rs.getLong("claim_id"),
            rs.getString("idempotency_key"), rs.getString("gateway_id"));

    private final JdbcTemplate db;

    public ClaimRepository(JdbcTemplate db) {
        this.db = db;
    }

    public void insert(String reference, long codeId, long campaignId, String mobile, String name, String upi,
                       long amountPaise, LocalDateTime now) {
        db.update("INSERT INTO claim (reference, code_id, campaign_id, mobile, name, upi_id, amount_paise, status, "
                + "created_at, updated_at) VALUES (?,?,?,?,?,?,?,'PENDING',?,?)",
                reference, codeId, campaignId, mobile, name, upi, amountPaise, now, now);
    }

    public int countForMobile(long campaignId, String mobile) {
        return db.queryForObject("SELECT COUNT(*) FROM claim WHERE campaign_id=? AND mobile=? AND status<>'REJECTED'",
                Integer.class, campaignId, mobile);
    }

    public Optional<Claim> byId(long id) {
        return db.query(SELECT + "WHERE c.id=?", CLAIM, id).stream().findFirst();
    }

    public Optional<Claim> byReference(String reference, String mobile) {
        return db.query(SELECT + "WHERE c.reference=? AND c.mobile=?", CLAIM, reference, mobile).stream().findFirst();
    }

    public List<Claim> search(ClaimStatus status, String query, int limit, int offset) {
        List<Object> args = new ArrayList<>();
        String sql = SELECT + where(status, query, args) + " ORDER BY c.id DESC LIMIT ? OFFSET ?";
        args.add(limit);
        args.add(offset);
        return db.query(sql, CLAIM, args.toArray());
    }

    public long count(ClaimStatus status, String query) {
        List<Object> args = new ArrayList<>();
        String sql = "SELECT COUNT(*) FROM claim c " + where(status, query, args);
        return db.queryForObject(sql, Long.class, args.toArray());
    }

    private static String where(ClaimStatus status, String query, List<Object> args) {
        StringBuilder sql = new StringBuilder("WHERE 1=1");
        if (status != null) {
            sql.append(" AND c.status=?");
            args.add(status.name());
        }
        if (query != null && !query.isBlank()) {
            String like = query.trim().replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
            sql.append(" AND (c.reference LIKE ? ESCAPE '!' OR c.mobile LIKE ? ESCAPE '!' OR c.name LIKE ? ESCAPE '!')");
            args.add(like);
            args.add(like);
            args.add(like);
        }
        return sql.toString();
    }

    public Map<String, Map<String, Long>> totals() {
        Map<String, Map<String, Long>> out = new LinkedHashMap<>();
        for (ClaimStatus s : ClaimStatus.values()) {
            out.put(s.name(), Map.of("count", 0L, "amountPaise", 0L));
        }
        db.query("SELECT status, COUNT(*) n, SUM(amount_paise) amt FROM claim GROUP BY status", (rs, i) ->
                out.put(rs.getString("status"), Map.of("count", rs.getLong("n"), "amountPaise", rs.getLong("amt"))));
        return out;
    }

    /** true tabhi jab claim abhi bhi expected status mein tha. Do admin ek saath click karein to ek hi jeetega. */
    public boolean move(long id, ClaimStatus from, ClaimStatus to, String note, LocalDateTime now) {
        return db.update("UPDATE claim SET status=?, note=?, updated_at=? WHERE id=? AND status=?",
                to.name(), Sql.cut(note), now, id, from.name()) == 1;
    }

    public boolean changeUpi(long id, String upi, LocalDateTime now) {
        return db.update("UPDATE claim SET upi_id=?, updated_at=? WHERE id=? AND status IN ('PENDING','FAILED')",
                upi, now, id) == 1;
    }

    // ---- payouts ----
    public void insertPayout(long claimId, String key, String gateway, LocalDateTime now) {
        db.update("INSERT INTO payout (claim_id, idempotency_key, gateway, state, created_at, updated_at) "
                + "VALUES (?,?,?,'PROCESSING',?,?)", claimId, key, gateway, now, now);
    }

    public Optional<Payout> latestPayout(long claimId) {
        return db.query("SELECT * FROM payout WHERE claim_id=? ORDER BY id DESC LIMIT 1", PAYOUT, claimId)
                .stream().findFirst();
    }

    public void savePayout(long payoutId, Result r, LocalDateTime now) {
        db.update("UPDATE payout SET state=?, gateway_id=COALESCE(?,gateway_id), utr=COALESCE(?,utr), message=?, "
                + "updated_at=? WHERE id=?", r.state().name(), r.gatewayId(), r.utr(), Sql.cut(r.message()), now, payoutId);
    }
}
