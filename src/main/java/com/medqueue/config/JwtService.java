package com.medqueue.config;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class JwtService {
  private final SecretKey key;
  private final long hours;

  public JwtService(@Value("${medqueue.jwt.secret}") String secret,
                    @Value("${medqueue.jwt.hours:12}") long hours) {
    if (secret.getBytes(StandardCharsets.UTF_8).length < 32) {
      throw new IllegalStateException("medqueue.jwt.secret must be at least 32 characters");
    }
    this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    this.hours = hours;
  }

  public String issue(AuthUser u) {
    var b = Jwts.builder()
        .subject(String.valueOf(u.id()))
        .claim("role", u.role())
        .claim("name", u.name())
        .issuedAt(new Date())
        .expiration(new Date(System.currentTimeMillis() + hours * 3600_000L));
    if (u.accountId() != null) b.claim("acc", u.accountId());
    if (u.doctorId() != null) b.claim("doc", u.doctorId());
    return b.signWith(key).compact();
  }

  public AuthUser parse(String token) {
    Claims c = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
    Number acc = (Number) c.get("acc");
    Number doc = (Number) c.get("doc");
    return new AuthUser(
        (String) c.get("role"),
        Long.valueOf(c.getSubject()),
        acc == null ? null : acc.longValue(),
        doc == null ? null : doc.longValue(),
        (String) c.get("name"));
  }
}
