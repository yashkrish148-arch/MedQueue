package com.medqueue.repo;

import com.medqueue.model.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.time.*;
import java.util.*;

public interface PaymentRepo extends JpaRepository<Payment, Long> {
  List<Payment> findByVisitIdOrderById(Long visitId);
  List<Payment> findByStatus(String status);
}
