package com.medqueue.repo;

import com.medqueue.model.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.time.*;
import java.util.*;

public interface DoctorLeaveRepo extends JpaRepository<DoctorLeave, Long> {
  List<DoctorLeave> findByDoctorIdAndLeaveDate(Long doctorId, LocalDate leaveDate);
  boolean existsByDoctorIdAndLeaveDate(Long doctorId, LocalDate leaveDate);
}
