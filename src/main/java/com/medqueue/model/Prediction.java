package com.medqueue.model;

import jakarta.persistence.*;
import java.time.*;

@Entity
@Table(name = "prediction")
public class Prediction {
  @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
  public Long id;
  public Long queueEntryId;
  public int predictedMinutes;
  public int baselineMinutes;
  public Integer actualMinutes;
  @Column(length = 500) public String factors;
  public LocalDateTime createdAt;
}
