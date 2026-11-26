package com.medqueue.repo;

import com.medqueue.model.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.time.*;
import java.util.*;

public interface QueueEntryRepo extends JpaRepository<QueueEntry, Long> {
  List<QueueEntry> findByVisitIdOrderById(Long visitId);
  @Query("select q from QueueEntry q where q.queueKey = :k and q.status = :s and q.createdAt >= :t order by q.enteredAt, q.id")
  List<QueueEntry> waiting(@Param("k") String k, @Param("s") String s, @Param("t") LocalDateTime t);
  @Query("select q from QueueEntry q where q.queueKey = :k and q.status in (:s) and q.createdAt >= :t order by q.id")
  List<QueueEntry> inStates(@Param("k") String k, @Param("s") Collection<String> s, @Param("t") LocalDateTime t);
  @Query("select q from QueueEntry q where q.status in (:s)")
  List<QueueEntry> withStatus(@Param("s") Collection<String> s);
  @Query("select count(q) from QueueEntry q where q.createdAt >= :t and q.stage = :stage")
  long countSince(@Param("t") LocalDateTime t, @Param("stage") String stage);
}
