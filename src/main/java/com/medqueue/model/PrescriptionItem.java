package com.medqueue.model;

import jakarta.persistence.*;
import java.time.*;

@Entity
@Table(name = "prescription_item")
public class PrescriptionItem {
  @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
  public Long id;
  public Long consultationId;
  @Column(length = 100) public String medicineName;
  @Column(length = 60) public String dose;
  @Column(length = 80) public String frequency;
  @Column(length = 10) public String days;
  public int unitPrice;
  public boolean taken = true;
}
