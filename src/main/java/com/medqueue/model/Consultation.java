package com.medqueue.model;

import jakarta.persistence.*;
import java.time.*;

@Entity
@Table(name = "consultation")
public class Consultation {
  @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
  public Long id;
  public Long visitId;
  public Long doctorId;
  @Column(length = 2000) public String advice;
  @Column(length = 40) public String followUp;
  public LocalDateTime consultedAt;
}
