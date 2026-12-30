package com.rewardpay.data;

import com.rewardpay.core.Model.Campaign;
import com.rewardpay.core.Model.OtpChallenge;
import com.rewardpay.core.Model.RewardCode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/** Campaign, reward code aur OTP tables. */
@Repository
public class RewardRepository {
    private static final RowMapper<Campaign> CAMPAIGN = (rs, i) -> new Campaign(rs.getLong("id"), rs.getString("name"),
            rs.getObject("starts_on", LocalDate.class), rs.getObject("ends_on", LocalDate.class),
            rs.getInt("max_per_mobile"), rs.getBoolean("active"));
    private static final RowMapper<RewardCode> CODE = (rs, i) -> new RewardCode(rs.getLong("id"),
            rs.getLong("campaign_id"), rs.getString("code"), rs.getLong("amount_paise"), rs.getBoolean("used"));
    private static final RowMapper<OtpChallenge> OTP = (rs, i) -> new OtpChallenge(rs.getString("id"),
            rs.getLong("code_id"), rs.getString("mobile"), rs.getString("otp_hash"),
            rs.getObject("expires_at", LocalDateTime.class));

    private final JdbcTemplate db;

    public RewardRepository(JdbcTemplate db) {
        this.db = db;
    }

    private static <T> Optional<T> first(List<T> rows) {
        return rows.stream().findFirst();
    }

    // ---- campaigns ----
    public long insertCampaign(String name, LocalDate from, LocalDate to, int maxPerMobile, LocalDateTime now) {
        return Sql.insert(db, "INSERT INTO campaign (name, starts_on, ends_on, max_per_mobile, active, created_at) "
                + "VALUES (?,?,?,?,TRUE,?)", name, from, to, maxPerMobile, now);
    }

    public Optional<Campaign> campaign(long id) {
        return first(db.query("SELECT * FROM campaign WHERE id=?", CAMPAIGN, id));
    }

    public Optional<Campaign> lockCampaign(long id) {
        return first(db.query("SELECT * FROM campaign WHERE id=? FOR UPDATE", CAMPAIGN, id));
    }

    public void setCampaignActive(long id, boolean active) {
        db.update("UPDATE campaign SET active=? WHERE id=?", active, id);
    }

    public List<Map<String, Object>> campaignList() {
        return db.query("SELECT c.*, COUNT(r.id) codes, COALESCE(SUM(r.used),0) used_codes, "
                + "COALESCE(SUM(r.amount_paise),0) budget FROM campaign c "
                + "LEFT JOIN reward_code r ON r.campaign_id=c.id GROUP BY c.id ORDER BY c.id DESC",
                (rs, i) -> Map.<String, Object>of(
                        "id", rs.getLong("id"), "name", rs.getString("name"),
                        "startsOn", rs.getString("starts_on"), "endsOn", rs.getString("ends_on"),
                        "maxPerMobile", rs.getInt("max_per_mobile"), "active", rs.getBoolean("active"),
                        "codes", rs.getLong("codes"), "usedCodes", rs.getLong("used_codes"),
                        "budgetPaise", rs.getLong("budget")));
    }

    // ---- codes ----
    public void insertCodes(long campaignId, List<String> codes, long amountPaise, LocalDateTime now) {
        List<Object[]> rows = new ArrayList<>();
        for (String code : codes) {
            rows.add(new Object[] {campaignId, code, amountPaise, now});
        }
        db.batchUpdate("INSERT INTO reward_code (campaign_id, code, amount_paise, used, created_at) "
                + "VALUES (?,?,?,FALSE,?)", rows);
    }

    public Optional<RewardCode> codeByValue(String code) {
        return first(db.query("SELECT * FROM reward_code WHERE code=?", CODE, code));
    }

    public Optional<RewardCode> code(long id) {
        return first(db.query("SELECT * FROM reward_code WHERE id=?", CODE, id));
    }

    public Optional<RewardCode> lockCode(long id) {
        return first(db.query("SELECT * FROM reward_code WHERE id=? FOR UPDATE", CODE, id));
    }

    public void markUsed(long codeId) {
        db.update("UPDATE reward_code SET used=TRUE WHERE id=?", codeId);
    }

    public List<RewardCode> codes(long campaignId) {
        return db.query("SELECT * FROM reward_code WHERE campaign_id=? ORDER BY id", CODE, campaignId);
    }

    // ---- otp ----
    public int otpCountForMobile(String mobile, LocalDateTime since) {
        return db.queryForObject("SELECT COUNT(*) FROM otp_challenge WHERE mobile=? AND created_at>?",
                Integer.class, mobile, since);
    }

    public int otpCountForCode(long codeId, LocalDateTime since) {
        return db.queryForObject("SELECT COUNT(*) FROM otp_challenge WHERE code_id=? AND created_at>?",
                Integer.class, codeId, since);
    }

    public void insertOtp(String id, long codeId, String mobile, String hash, LocalDateTime now, LocalDateTime expires) {
        db.update("INSERT INTO otp_challenge (id, code_id, mobile, otp_hash, attempts, created_at, expires_at) "
                + "VALUES (?,?,?,?,0,?,?)", id, codeId, mobile, hash, now, expires);
    }

    /** Attempt pehle count hota hai, isliye parallel guesses limit paar nahi kar sakte. */
    public boolean takeOtpAttempt(String id, int max, LocalDateTime now) {
        return db.update("UPDATE otp_challenge SET attempts=attempts+1 WHERE id=? AND attempts<? "
                + "AND expires_at>? AND claim_token_hash IS NULL", id, max, now) == 1;
    }

    public Optional<OtpChallenge> otp(String id) {
        return first(db.query("SELECT * FROM otp_challenge WHERE id=?", OTP, id));
    }

    public boolean setClaimToken(String id, String tokenHash, LocalDateTime expires) {
        return db.update("UPDATE otp_challenge SET claim_token_hash=?, expires_at=? "
                + "WHERE id=? AND claim_token_hash IS NULL", tokenHash, expires, id) == 1;
    }

    public Optional<OtpChallenge> otpByClaimToken(String tokenHash) {
        return first(db.query("SELECT * FROM otp_challenge WHERE claim_token_hash=?", OTP, tokenHash));
    }
}
