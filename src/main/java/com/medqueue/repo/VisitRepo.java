package com.medqueue.repo;

import com.medqueue.model.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.time.*;
import java.util.*;

public interface VisitRepo extends JpaRepository<Visit, Long> {
  List<Visit> findByPatientIdOrderByIdDesc(Long patientId);
  List<Visit> findByPatientIdAndStatusIn(Long patientId, Collection<String> statuses);
  List<Visit> findByDoctorIdAndVisitDateAndStatusIn(Long doctorId, LocalDate visitDate, Collection<String> statuses);
  List<Visit> findByVisitDate(LocalDate visitDate);
  List<Visit> findByStatusAndCreatedAtBefore(String status, LocalDateTime before);
  long countByVisitDate(LocalDate visitDate);
  long countByDoctorIdAndVisitDateAndStatusNotIn(Long doctorId, LocalDate visitDate, Collection<String> statuses);
}
