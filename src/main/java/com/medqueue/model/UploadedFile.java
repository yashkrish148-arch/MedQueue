package com.medqueue.model;

import jakarta.persistence.*;
import java.time.*;

@Entity
@Table(name = "uploaded_file")
public class UploadedFile {
  @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
  public Long id;
  public Long patientId;
  @Column(length = 200) public String fileName;
  @Column(length = 80) public String storedName;
  @Column(length = 100) public String contentType;
  public long sizeBytes;
  public LocalDateTime uploadedAt;
}
