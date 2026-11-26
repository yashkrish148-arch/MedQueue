package com.medqueue.repo;

import com.medqueue.model.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.time.*;
import java.util.*;

public interface PatientRepo extends JpaRepository<Patient, Long> {
  List<Patient> findByAccountIdOrderById(Long accountId);
}
