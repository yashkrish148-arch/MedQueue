package com.medqueue.repo;

import com.medqueue.model.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.time.*;
import java.util.*;

public interface StaffUserRepo extends JpaRepository<StaffUser, Long> {
  Optional<StaffUser> findByLoginId(String loginId);
}
