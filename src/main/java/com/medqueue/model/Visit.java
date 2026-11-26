package com.medqueue.model;

import jakarta.persistence.*;
import java.time.*;

@Entity
@Table(name = "visit", uniqueConstraints = @UniqueConstraint(columnNames = {"token", "visit_date"}))
public class Visit {
  @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
  public Long id;
  @Column(name = "token", length = 20) public String token;
  @Column(name = "visit_date") public LocalDate visitDate;
  public Long patientId;
  public Long accountId;
  public Long departmentId;
  public Long doctorId;
  @Column(length = 20) public String bookingType;
  @Column(length = 5) public String slotTime;
  @Column(length = 20) public String status;
  @Column(length = 20) public String presence;
  public LocalDateTime createdAt;
  public LocalDateTime completedAt;
}
