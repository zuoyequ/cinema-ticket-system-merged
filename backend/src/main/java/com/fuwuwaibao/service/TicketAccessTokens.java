package com.fuwuwaibao.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

@Service
public class TicketAccessTokens {
    public record Account(int id, int type) {}

    private final JdbcTemplate jdbc;
    private final SecureRandom random = new SecureRandom();

    public TicketAccessTokens(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public String issue(Account account) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        jdbc.update("DELETE FROM ticket_access_token WHERE expires_at <= CURRENT_TIMESTAMP");
        jdbc.update("INSERT INTO ticket_access_token(token_hash,user_id,user_type,expires_at) VALUES (?,?,?,?)",
                digest(token), account.id(), account.type(), Timestamp.from(Instant.now().plus(Duration.ofHours(8))));
        return token;
    }

    public Optional<Account> find(String token) {
        if (token == null || !token.matches("[A-Za-z0-9_-]{43}")) return Optional.empty();
        return jdbc.query("SELECT user_id,user_type FROM ticket_access_token WHERE token_hash=? AND expires_at>CURRENT_TIMESTAMP",
                (rs, row) -> new Account(rs.getInt(1), rs.getInt(2)), digest(token)).stream().findFirst();
    }

    private String digest(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }
}
