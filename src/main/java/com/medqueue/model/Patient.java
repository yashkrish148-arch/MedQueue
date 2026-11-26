package com.medqueue.model;

import jakarta.persistence.*;
import java.time.*;

@Entity
@Table(name = "patient")
public class Patient {
  @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
  public Long id;
  public Long accountId;
  @Column(length = 80) public String name;
  public Integer age;
  @Column(length = 30) public String relation;
}
