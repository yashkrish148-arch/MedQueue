package com.medqueue.repo;

import com.medqueue.model.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.time.*;
import java.util.*;

public interface PredictionRepo extends JpaRepository<Prediction, Long> {
  Optional<Prediction> findByQueueEntryId(Long queueEntryId);
  List<Prediction> findTop200ByActualMinutesNotNullOrderByIdDesc();
}
