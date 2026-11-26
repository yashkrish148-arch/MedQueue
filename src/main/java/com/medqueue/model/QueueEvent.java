package com.medqueue.model;

import jakarta.persistence.*;
import java.time.*;

@Entity
@Table(name = "queue_event")
public class QueueEvent {
  @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
  public Long id;
  public Long queueEntryId;
  @Column(length = 30) public String type;
  @Column(length = 300) public String note;
  public LocalDateTime createdAt;
}
