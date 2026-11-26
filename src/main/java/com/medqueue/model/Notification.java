package com.medqueue.model;

import jakarta.persistence.*;
import java.time.*;

@Entity
@Table(name = "notification")
public class Notification {
  @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
  public Long id;
  public Long patientId;
  @Column(length = 500) public String message;
  public LocalDateTime createdAt;
}
