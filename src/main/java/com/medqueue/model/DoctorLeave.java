package com.medqueue.model;

import jakarta.persistence.*;
import java.time.*;

@Entity
@Table(name = "doctor_leave")
public class DoctorLeave {
  @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
  public Long id;
  public Long doctorId;
  public LocalDate leaveDate;
  public LocalDateTime createdAt;
}
