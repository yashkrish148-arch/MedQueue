package com.medqueue.model;

import jakarta.persistence.*;
import java.time.*;

@Entity
@Table(name = "queue_entry")
public class QueueEntry {
  @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
  public Long id;
  public Long visitId;
  @Column(length = 20) public String stage;
  @Column(length = 20) public String queueKey;
  @Column(length = 30) public String tokenLabel;
  @Column(length = 20) public String status;
  public boolean nextDay;
  public LocalDateTime createdAt;
  public LocalDateTime enteredAt;
  public LocalDateTime calledAt;
  public LocalDateTime startedAt;
  public LocalDateTime doneAt;
}
