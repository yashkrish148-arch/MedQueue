package com.medqueue.repo;

import com.medqueue.model.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.time.*;
import java.util.*;

public interface LabOrderRepo extends JpaRepository<LabOrder, Long> {
  List<LabOrder> findByVisitIdOrderById(Long visitId);
  List<LabOrder> findByQueueEntryId(Long queueEntryId);
  List<LabOrder> findByStatus(String status);
}
