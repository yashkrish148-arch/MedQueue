package com.medqueue.repo;

import com.medqueue.model.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.time.*;
import java.util.*;

public interface MedicineRepo extends JpaRepository<Medicine, Long> {
  Optional<Medicine> findByNameIgnoreCase(String name);
  List<Medicine> findAllByOrderByName();
}
