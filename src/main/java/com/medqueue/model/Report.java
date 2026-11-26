package com.medqueue.model;

import jakarta.persistence.*;
import java.time.*;

@Entity
@Table(name = "report")
public class Report {
  @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
  public Long id;
  public Long labOrderId;
  @Column(length = 4000) public String resultText;
  public Long publishedBy;
  public LocalDateTime publishedAt;
}
