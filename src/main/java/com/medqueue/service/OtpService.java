package com.medqueue.service;

import com.medqueue.config.ApiException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * One-time passwords kept in memory (good for one server). For several servers, move this map
 * to Redis or a database table, as the SRS scalability note says.
 */
@Service
public class OtpService {
  private static class Entry {
    String code;
    Instant expires;
    Instant sentAt;
    int attempts;
  }

  private final Map<String, Entry> store = new ConcurrentHashMap<>();
  private final SecureRandom random = new SecureRandom();
  private final SmsSender sms;
  private final long minutesValid;
  private final int maxAttempts;
  private final boolean devEcho;

  public OtpService(SmsSender sms,
                    @Value("${medqueue.otp.minutes-valid:5}") long minutesValid,
                    @Value("${medqueue.otp.max-attempts:5}") int maxAttempts,
                    @Value("${medqueue.otp.dev-echo:false}") boolean devEcho) {
    this.sms = sms;
    this.minutesValid = minutesValid;
    this.maxAttempts = maxAttempts;
    this.devEcho = devEcho;
  }

  /** Creates and sends a code. Returns the code only when dev-echo is on. */
  public String request(String mobile) {
    Entry old = store.get(mobile);
    if (old != null && old.sentAt.plusSeconds(20).isAfter(Instant.now())) {
      throw new ApiException(429, "Please wait a few seconds before asking for another code.");
    }
    Entry e = new Entry();
    e.code = String.format("%06d", random.nextInt(1_000_000));
    e.sentAt = Instant.now();
    e.expires = e.sentAt.plusSeconds(minutesValid * 60);
    store.put(mobile, e);
    sms.send(mobile, "Your MedQueue code is " + e.code + ". It is valid for " + minutesValid + " minutes.");
    return devEcho ? e.code : null;
  }

  /** Checks the code. Wrong tries are limited; a correct code can be used once. */
  public void verify(String mobile, String code) {
    Entry e = store.get(mobile);
    if (e == null || e.expires.isBefore(Instant.now())) {
      store.remove(mobile);
      throw new ApiException(400, "The code has expired. Ask for a new one.");
    }
    if (e.attempts >= maxAttempts) {
      store.remove(mobile);
      throw new ApiException(429, "Too many wrong tries. Ask for a new code.");
    }
    if (code == null || !e.code.equals(code.trim())) {
      e.attempts++;
      throw new ApiException(400, "That code does not match.");
    }
    store.remove(mobile);
  }
}
