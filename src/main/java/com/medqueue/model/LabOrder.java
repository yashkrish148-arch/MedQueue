package com.medqueue.model;

import jakarta.persistence.*;
import java.time.*;

@Entity
@Table(name = "lab_order")
public class LabOrder {
  @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
  public Long id;
  public Long visitId;
  public Long labTestId;
  public Long paymentId;
  public Long queueEntryId;
  @Column(length = 20) public String status;
  public boolean selected = true;
  @Column(length = 1000) public String prepRules;
  public LocalDate scheduledFor;
  public LocalDate validUntil;
  public LocalDateTime createdAt;
}
