package com.medqueue.config;

/** The logged-in person, taken from the JWT. role is PATIENT or a staff role. */
public record AuthUser(String role, Long id, Long accountId, Long doctorId, String name) {}
