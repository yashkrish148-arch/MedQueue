package com.medqueue.web;

import com.medqueue.config.*;
import com.medqueue.model.*;
import com.medqueue.repo.*;
import com.medqueue.service.AdminService;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/a")
public class AdminController {
  public record DoctorUpdate(Integer maxPerDay, Integer fee, Boolean active) {}
  public record LeaveReq(Boolean on) {}
  public record DeptUpdate(Integer avgServiceMinutes, Integer staffAvailable, Integer currentDelayMinutes) {}
  public record TestSave(String name, String sampleType, Integer fastingHours, Boolean waterAllowed, Integer price, String instructions) {}
  public record StaffCreate(String loginId, String password, String name, String role, Long doctorId) {}

  private final AdminService admin;
  private final LabTestRepo labTests;

  public AdminController(AdminService admin, LabTestRepo labTests) {
    this.admin = admin;
    this.labTests = labTests;
  }

  @GetMapping("/overview")
  public Map<String, Object> overview() { return admin.overview(); }

  @GetMapping("/accuracy")
  public Map<String, Object> accuracy() { return admin.accuracy(); }

  @GetMapping("/collections")
  public Map<String, Object> collections() { return admin.collections(); }

  @GetMapping("/doctors")
  public List<Object> doctors() { return admin.doctorRows(); }

  @PutMapping("/doctors/{id}")
  public Map<String, Object> updateDoctor(@PathVariable Long id, @RequestBody DoctorUpdate r) {
    return admin.doctorRow(admin.updateDoctor(id, r.maxPerDay(), r.fee(), r.active()));
  }

  @PostMapping("/doctors/{id}/leave")
  public Map<String, Object> leave(@PathVariable Long id, @RequestBody LeaveReq r) {
    return Json.m("message", admin.setLeave(id, Boolean.TRUE.equals(r.on())));
  }

  @GetMapping("/departments")
  public List<Object> departments() { return admin.departmentRows(); }

  @PutMapping("/departments/{id}")
  public Map<String, Object> updateDepartment(@PathVariable Long id, @RequestBody DeptUpdate r) {
    Department d = admin.updateDepartment(id, r.avgServiceMinutes(), r.staffAvailable(), r.currentDelayMinutes());
    return Json.m("id", d.id, "avgServiceMinutes", d.avgServiceMinutes, "staffAvailable", d.staffAvailable,
        "currentDelayMinutes", d.currentDelayMinutes);
  }

  @GetMapping("/lab-tests")
  public List<LabTest> labTests() { return labTests.findAllByOrderByName(); }

  @PutMapping("/lab-tests/{id}")
  public LabTest updateTest(@PathVariable Long id, @RequestBody TestSave r) {
    return admin.saveLabTest(id, r.name(), r.sampleType(), r.fastingHours(), r.waterAllowed(), r.price(), r.instructions());
  }

  @PostMapping("/lab-tests")
  public LabTest createTest(@RequestBody TestSave r) {
    return admin.saveLabTest(null, r.name(), r.sampleType(), r.fastingHours(), r.waterAllowed(), r.price(), r.instructions());
  }

  @GetMapping("/staff")
  public List<Object> staff() { return admin.staffRows(); }

  @PostMapping("/staff")
  public Map<String, Object> createStaff(@RequestBody StaffCreate r) {
    StaffUser u = admin.createStaff(r.loginId(), r.password(), r.name(), r.role(), r.doctorId());
    return Json.m("id", u.id, "loginId", u.loginId, "role", u.role);
  }
}
