package com.medqueue.config;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

/** One place for "now" so the whole system uses hospital time. */
public final class Tm {
  public static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

  private Tm() {}

  public static LocalDateTime now() { return LocalDateTime.now(ZONE).withNano(0); }
  public static LocalDate today() { return LocalDate.now(ZONE); }
  public static LocalDateTime startOfToday() { return today().atStartOfDay(); }
}
