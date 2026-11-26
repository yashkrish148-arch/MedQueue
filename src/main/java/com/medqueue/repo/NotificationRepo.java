package com.medqueue.repo;

import com.medqueue.model.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.time.*;
import java.util.*;

public interface NotificationRepo extends JpaRepository<Notification, Long> {
  List<Notification> findTop30ByPatientIdOrderByIdDesc(Long patientId);
}
