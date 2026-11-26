package com.medqueue.service;

import com.medqueue.config.Tm;
import com.medqueue.model.Notification;
import com.medqueue.repo.NotificationRepo;
import org.springframework.stereotype.Service;

/** Stores the short updates a patient sees in the app. A real SMS or push provider can be added here. */
@Service
public class NotificationService {
  private final NotificationRepo repo;

  public NotificationService(NotificationRepo repo) {
    this.repo = repo;
  }

  public void add(Long patientId, String message) {
    Notification n = new Notification();
    n.patientId = patientId;
    n.message = message.length() > 480 ? message.substring(0, 480) : message;
    n.createdAt = Tm.now();
    repo.save(n);
  }
}
