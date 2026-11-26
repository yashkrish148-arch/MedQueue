package com.medqueue.model;

import jakarta.persistence.*;
import java.time.*;

@Entity
@Table(name = "staff_user")
public class StaffUser {
  @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
  public Long id;
  @Column(unique = true, length = 40) public String loginId;
  @Column(length = 100) public String passwordHash;
  @Column(length = 80) public String name;
  @Column(length = 20) public String role;
  public Long doctorId;
  public boolean active = true;
}
