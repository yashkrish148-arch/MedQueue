package com.medqueue.model;

import jakarta.persistence.*;
import java.time.*;

@Entity
@Table(name = "lab_test")
public class LabTest {
  @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
  public Long id;
  @Column(length = 80) public String name;
  @Column(length = 30) public String sampleType;
  public int fastingHours;
  public boolean waterAllowed = true;
  public int price;
  @Column(length = 500) public String instructions;
  public boolean active = true;
}
