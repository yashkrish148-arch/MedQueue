package com.medqueue.model;

import jakarta.persistence.*;
import java.time.*;

@Entity
@Table(name = "payment")
public class Payment {
  @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
  public Long id;
  public Long visitId;
  public Long queueEntryId;
  @Column(length = 20) public String stage;
  @Column(length = 120) public String label;
  public int amount;
  @Column(length = 10) public String method;
  @Column(length = 10) public String channel;
  @Column(length = 10) public String status;
  @Column(length = 30) public String receiptNo;
  public LocalDateTime paidAt;
  public Long recordedBy;
  public LocalDateTime createdAt;
}
