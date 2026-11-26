package com.medqueue.repo;

import com.medqueue.model.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.time.*;
import java.util.*;

public interface DepartmentRepo extends JpaRepository<Department, Long> {
  Optional<Department> findByCode(String code);
  List<Department> findByTypeOrderById(String type);
}
