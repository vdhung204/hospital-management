package com.hospital.hospitalmis;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@EnabledIfEnvironmentVariable(named = "HM16_PORT", matches = "[0-9]{4,5}")
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:mysql://127.0.0.1:${HM16_PORT}/hm174_test?allowPublicKeyRetrieval=true&useSSL=false",
    "spring.datasource.username=root", "spring.datasource.password=${HM16_PASSWORD}",
    "spring.jpa.hibernate.ddl-auto=update"
})
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
class LoginAttemptIT {
    @Autowired JdbcTemplate db;
    @Autowired PasswordEncoder encoder;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    private final String username = "test_" + UUID.randomUUID();
    private final String password = "test-only-password-236";

    private int login(String value) throws Exception {
        return mvc.perform(post("/api/auth/login").contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("username", username, "password", value))))
                .andReturn().getResponse().getStatus();
    }

    private int failures() {
        return db.queryForObject("SELECT failed_login_attempts FROM user_account WHERE username=?",
                Integer.class, username);
    }

    // Không dùng @Transactional trên test. Mỗi request cần commit riêng.
    @Test void simultaneousFailuresAndRecovery() throws Exception {
        db.update("INSERT INTO user_account(username,password_hash,is_active,activation_pending) VALUES(?,?,1,0)",
                username, encoder.encode(password));
        try {
            assertEquals(200, login(password));
            assertEquals(401, login("wrong"));
            assertEquals(1, failures());
            db.update("UPDATE user_account SET login_window_started_at=UTC_TIMESTAMP()-INTERVAL 16 MINUTE WHERE username=?", username);
            assertEquals(401, login("wrong"));
            assertEquals(1, failures());
            for (int i = 2; i <= 4; i++) {
                assertEquals(401, login("wrong"));
                assertEquals(i, failures());
            }

            try (var pool = Executors.newFixedThreadPool(2)) {
                var barrier = new CyclicBarrier(2);
                java.util.concurrent.Callable<Integer> attempt = () -> {
                    barrier.await(5, TimeUnit.SECONDS);
                    return login("wrong");
                };
                var first = pool.submit(attempt);
                var second = pool.submit(attempt);
                assertEquals(401, first.get(15, TimeUnit.SECONDS));
                assertEquals(401, second.get(15, TimeUnit.SECONDS));
            }
            assertEquals(5, failures());
            String sql = "SELECT login_locked_until FROM user_account WHERE username=?";
            var until = db.queryForObject(sql, java.sql.Timestamp.class, username);
            assertNotNull(until);
            assertEquals(401, login(password));
            assertEquals(until, db.queryForObject(sql, java.sql.Timestamp.class, username));
            db.update("UPDATE user_account SET login_locked_until=UTC_TIMESTAMP()-INTERVAL 1 MINUTE WHERE username=?", username);
            assertEquals(200, login(password));
            assertEquals(0, failures());
            assertNull(db.queryForObject(sql, java.sql.Timestamp.class, username));
        } finally {
            db.update("DELETE FROM user_account WHERE username=?", username);
        }
    }
}
