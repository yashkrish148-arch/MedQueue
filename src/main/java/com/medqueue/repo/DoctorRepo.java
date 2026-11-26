package com.medqueue.repo;

import com.medqueue.model.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.time.*;
import java.util.*;

public interface DoctorRepo extends JpaRepository<Doctor, Long> {
  List<Doctor> findByDepartmentIdAndActiveTrueOrderById(Long departmentId);
  List<Doctor> findByDepartmentIdOrderById(Long departmentId);
  List<Doctor> findAllByOrderById();
}
