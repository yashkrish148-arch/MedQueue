package com.medqueue.model;

import jakarta.persistence.*;
import java.time.*;

@Entity
@Table(name = "doctor")
public class Doctor {
  @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
  public Long id;
  public Long departmentId;
  @Column(length = 80) public String name;
  @Column(length = 80) public String specialization;
  public int consultationFee;
  public int maxPerDay;
  @Column(length = 5) public String opdStart;
  @Column(length = 5) public String opdEnd;
  public boolean active = true;
  @Column(length = 60) public String room;
}
