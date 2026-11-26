package com.medqueue.model;

import jakarta.persistence.*;
import java.time.*;

@Entity
@Table(name = "account")
public class Account {
  @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
  public Long id;
  @Column(unique = true, length = 15) public String mobile;
  public LocalDateTime createdAt;
}
