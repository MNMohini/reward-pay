package com.rewardpay.data;

import com.rewardpay.core.Model.Admin;
import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/** Admin users, sessions aur audit log. */
@Repository
public class AdminRepository {
    private static final RowMapper<Admin> ADMIN = (rs, i) -> new Admin(rs.getLong("id"), rs.getString("username"),
            rs.getString("password_hash"), rs.getObject("locked_until", LocalDateTime.class));

    private final JdbcTemplate db;

    public AdminRepository(JdbcTemplate db) {
        this.db = db;
    }

    public boolean noAdmins() {
        return db.queryForObject("SELECT COUNT(*) FROM admin_user", Integer.class) == 0;
    }

    public void insert(String username, String hash) {
        db.update("INSERT INTO admin_user (username, password_hash, failed_logins) VALUES (?,?,0)", username, hash);
    }

    public Optional<Admin> byUsername(String username) {
        return db.query("SELECT * FROM admin_user WHERE username=?", ADMIN, username).stream().findFirst();
    }

    /** MySQL SET left-to-right chalta hai: locked_until pehle, counter baad mein. */
    public void loginFailed(long id, int max, LocalDateTime lockUntil) {
        db.update("UPDATE admin_user SET locked_until=IF(failed_logins+1>=?, ?, locked_until), "
                + "failed_logins=IF(failed_logins+1>=?, 0, failed_logins+1) WHERE id=?", max, lockUntil, max, id);
    }

    public void loginOk(long id) {
        db.update("UPDATE admin_user SET failed_logins=0, locked_until=NULL WHERE id=?", id);
    }

    public void openSession(String tokenHash, long adminId, LocalDateTime now, LocalDateTime expires) {
        db.update("DELETE FROM admin_session WHERE expires_at<?", now);
        db.update("INSERT INTO admin_session (token_hash, admin_id, expires_at) VALUES (?,?,?)",
                tokenHash, adminId, expires);
    }

    public Optional<Admin> bySession(String tokenHash, LocalDateTime now) {
        return db.query("SELECT a.* FROM admin_session s JOIN admin_user a ON a.id=s.admin_id "
                + "WHERE s.token_hash=? AND s.expires_at>?", ADMIN, tokenHash, now).stream().findFirst();
    }

    public void closeSession(String tokenHash) {
        db.update("DELETE FROM admin_session WHERE token_hash=?", tokenHash);
    }

    public void audit(String username, String action, String target, String detail, LocalDateTime now) {
        db.update("INSERT INTO audit_log (username, action, target, detail, created_at) VALUES (?,?,?,?,?)",
                username, action, target, Sql.cut(detail), now);
    }
}
