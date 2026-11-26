package com.medqueue.model;

import jakarta.persistence.*;
import java.time.*;

@Entity
@Table(name = "department")
public class Department {
  @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
  public Long id;
  @Column(length = 80) public String name;
  @Column(unique = true, length = 20) public String code;
  @Column(length = 20) public String type;
  public int defaultFee;
  public int avgServiceMinutes;
  public int staffAvailable;
  public int staffNormal;
  public int currentDelayMinutes;
  @Column(length = 60) public String room;
}
