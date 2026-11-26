package com.medqueue.config;

/** Status, stage and role names used across the system. */
public final class St {
  private St() {}

  // stages
  public static final String DOCTOR = "DOCTOR";
  public static final String LAB = "LAB";
  public static final String PHARMACY = "PHARMACY";

  // queue entry states
  public static final String PAYMENT_DUE = "PAYMENT_DUE";
  public static final String WAITING = "WAITING";
  public static final String CALLED = "CALLED";
  public static final String IN_SERVICE = "IN_SERVICE";
  public static final String STAGE_DONE = "STAGE_DONE";
  public static final String SKIPPED = "SKIPPED";
  public static final String EXPIRED = "EXPIRED";
  public static final String CANCELLED = "CANCELLED";

  // visit states
  public static final String BOOKED = "BOOKED";
  public static final String ACTIVE = "ACTIVE";
  public static final String COMPLETED = "COMPLETED";

  // presence
  public static final String HOME = "HOME";
  public static final String ON_THE_WAY = "ON_THE_WAY";
  public static final String REACHED = "REACHED";

  // payments
  public static final String DUE = "DUE";
  public static final String PAID = "PAID";
  public static final String REFUNDED = "REFUNDED";
  public static final String VOID = "VOID";
  public static final String APP = "APP";
  public static final String DESK = "DESK";

  // lab orders
  public static final String ORDERED = "ORDERED";
  public static final String COLLECTED = "COLLECTED";
  public static final String DONE = "DONE";
  public static final String DEFERRED = "DEFERRED";
  public static final String SKIPPED_TEST = "SKIPPED";

  // roles
  public static final String PATIENT = "PATIENT";
  public static final String RECEPTION = "RECEPTION";
  public static final String DOCTOR_ROLE = "DOCTOR";
  public static final String LAB_ROLE = "LAB";
  public static final String PHARMACY_ROLE = "PHARMACY";
  public static final String ADMIN = "ADMIN";
}
