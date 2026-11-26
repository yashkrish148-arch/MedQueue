package com.medqueue.repo;

import com.medqueue.model.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.time.*;
import java.util.*;

public interface ReportRepo extends JpaRepository<Report, Long> {
  Optional<Report> findByLabOrderId(Long labOrderId);
}
