package com.rewardpay.data;

import java.sql.PreparedStatement;
import java.sql.Statement;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;

final class Sql {
    private Sql() {
    }

    /** INSERT karke auto-increment id lautata hai. */
    static long insert(JdbcTemplate db, String sql, Object... args) {
        GeneratedKeyHolder key = new GeneratedKeyHolder();
        db.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < args.length; i++) {
                ps.setObject(i + 1, args[i]);
            }
            return ps;
        }, key);
        return key.getKey().longValue();
    }

    static String cut(String text) {
        return text == null || text.length() <= 255 ? text : text.substring(0, 255);
    }
}
