package com.rewardpay.service;

import com.rewardpay.core.BusinessException;
import com.rewardpay.core.Model.Admin;
import com.rewardpay.core.Secrets;
import com.rewardpay.data.AdminRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.logging.Logger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.stereotype.Service;

/** Admin login, session aur lockout. Session token ka sirf hash database mein rehta hai. */
@Service
public class AdminAuth implements InitializingBean {
    public static final int SESSION_HOURS = 8;
    private static final int MAX_FAILURES = 5;
    private static final int LOCK_MINUTES = 15;
    private static final Logger LOG = Logger.getLogger(AdminAuth.class.getName());
    /** Unknown username par bhi utna hi time lage, isliye dummy hash. */
    private static final String DUMMY = Secrets.hashPassword(Secrets.hexToken(8));

    private final AdminRepository admins;
    private final Clock clock;
    private final String firstUsername;
    private final String firstPassword;

    public AdminAuth(AdminRepository admins, Clock clock,
                     @Value("${reward.admin.username:admin}") String firstUsername,
                     @Value("${reward.admin.password:}") String firstPassword) {
        this.admins = admins;
        this.clock = clock;
        this.firstUsername = firstUsername;
        this.firstPassword = firstPassword;
    }

    /** Pehli baar start hone par ek admin banata hai. */
    @Override
    public void afterPropertiesSet() {
        if (!admins.noAdmins()) {
            return;
        }
        String password = firstPassword;
        if (password.isBlank()) {
            password = Secrets.readable(14);
            LOG.warning("First admin created. username=" + firstUsername + " password=" + password);
        } else if (password.length() < 10) {
            throw new IllegalStateException("ADMIN_PASSWORD must be at least 10 characters");
        }
        admins.insert(firstUsername, Secrets.hashPassword(password));
    }

    public String login(String username, String password) {
        LocalDateTime now = LocalDateTime.now(clock);
        Admin admin = admins.byUsername(username == null ? "" : username.trim()).orElse(null);
        if (admin != null && admin.lockedUntil() != null && admin.lockedUntil().isAfter(now)) {
            throw BusinessException.tooMany("Too many wrong attempts. Try again in " + LOCK_MINUTES + " minutes.");
        }
        boolean ok = Secrets.checkPassword(password == null ? "" : password, admin == null ? DUMMY : admin.passwordHash());
        if (admin == null || !ok) {
            if (admin != null) {
                admins.loginFailed(admin.id(), MAX_FAILURES, now.plusMinutes(LOCK_MINUTES));
            }
            throw new BusinessException(401, "Wrong username or password.");
        }
        admins.loginOk(admin.id());
        String token = Secrets.hexToken(32);
        admins.openSession(Secrets.sha256(token), admin.id(), now, now.plusHours(SESSION_HOURS));
        return token;
    }

    public String require(String token) {
        if (token != null && !token.isEmpty()) {
            Admin admin = admins.bySession(Secrets.sha256(token), LocalDateTime.now(clock)).orElse(null);
            if (admin != null) {
                return admin.username();
            }
        }
        throw new BusinessException(401, "Please sign in.");
    }

    public void logout(String token) {
        admins.closeSession(Secrets.sha256(token));
    }
}
