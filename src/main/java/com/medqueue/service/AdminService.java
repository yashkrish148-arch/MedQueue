package com.medqueue.service;

import com.medqueue.config.ApiException;
import com.medqueue.config.Json;
import com.medqueue.config.St;
import com.medqueue.config.Tm;
import com.medqueue.model.*;
import com.medqueue.repo.*;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Admin work: doctors (limit, leave), departments, lab tests, staff and the numbers behind them. */
@Service
@Transactional
public class AdminService {
  private final DoctorRepo doctors;
  private final DepartmentRepo depts;
  private final DoctorLeaveRepo leaves;
  private final LabTestRepo labTests;
  private final LabOrderRepo labOrders;
  private final StaffUserRepo staff;
  private final VisitRepo visits;
  private final QueueEntryRepo entries;
  private final PaymentRepo payments;
  private final PredictionRepo predictions;
  private final QueueService queue;
  private final VisitService visitService;
  private final NotificationService notes;
  private final PasswordEncoder encoder;

  public AdminService(DoctorRepo doctors, DepartmentRepo depts, DoctorLeaveRepo leaves, LabTestRepo labTests,
                      LabOrderRepo labOrders, StaffUserRepo staff, VisitRepo visits, QueueEntryRepo entries,
                      PaymentRepo payments, PredictionRepo predictions, QueueService queue,
                      VisitService visitService, NotificationService notes, PasswordEncoder encoder) {
    this.doctors = doctors;
    this.depts = depts;
    this.leaves = leaves;
    this.labTests = labTests;
    this.labOrders = labOrders;
    this.staff = staff;
    this.visits = visits;
    this.entries = entries;
    this.payments = payments;
    this.predictions = predictions;
    this.queue = queue;
    this.visitService = visitService;
    this.notes = notes;
    this.encoder = encoder;
  }

  // ---------- doctors ----------

  public Map<String, Object> doctorRow(Doctor d) {
    String key = QueueService.doctorKey(d.id);
    Department dp = depts.findById(d.departmentId).orElse(null);
    return Json.m("id", d.id, "name", d.name, "specialization", d.specialization, "departmentId", d.departmentId,
        "department", dp == null ? "" : dp.name, "room", d.room, "fee", d.consultationFee, "maxPerDay", d.maxPerDay,
        "issued", queue.issued(d), "left", Math.max(0, d.maxPerDay - queue.issued(d)), "active", d.active,
        "onLeave", queue.onLeave(d), "waiting", queue.waiting(key).size(),
        "minutes", queue.minutesForNewArrival(key));
  }

  public List<Object> doctorRows() {
    List<Object> out = new ArrayList<>();
    for (Doctor d : doctors.findAllByOrderById()) out.add(doctorRow(d));
    return out;
  }

  public Doctor updateDoctor(Long id, Integer maxPerDay, Integer fee, Boolean active) {
    Doctor d = doctors.findById(id).orElseThrow(() -> new ApiException(404, "Doctor not found"));
    if (maxPerDay != null) {
      if (maxPerDay < queue.issued(d)) throw new ApiException(409, "The limit cannot be lower than the " + queue.issued(d) + " tokens already issued today.");
      d.maxPerDay = Math.max(1, Math.min(200, maxPerDay));
    }
    if (fee != null) d.consultationFee = Math.max(0, fee);
    if (active != null) d.active = active;
    return doctors.save(d);
  }

  /**
   * Marks a doctor on leave today. Patients already waiting (or about to pay) move to another doctor of the
   * same department and keep their token and place. If nobody else is available, the token is cancelled and refunded.
   */
  public String setLeave(Long doctorId, boolean on) {
    Doctor d = doctors.findById(doctorId).orElseThrow(() -> new ApiException(404, "Doctor not found"));
    if (!on) {
      leaves.deleteAll(leaves.findByDoctorIdAndLeaveDate(d.id, Tm.today()));
      return d.name + " is available again.";
    }
    if (queue.onLeave(d)) return d.name + " is already on leave.";
    DoctorLeave l = new DoctorLeave();
    l.doctorId = d.id;
    l.leaveDate = Tm.today();
    l.createdAt = Tm.now();
    leaves.save(l);

    int moved = 0;
    int refunded = 0;
    String key = QueueService.doctorKey(d.id);
    List<QueueEntry> affected = entries.inStates(key, List.of(St.PAYMENT_DUE, St.WAITING, St.SKIPPED), Tm.startOfToday());
    for (QueueEntry e : affected) {
      Visit v = visits.findById(e.visitId).orElse(null);
      if (v == null) continue;
      Doctor target = queue.bestDoctor(d.departmentId, d.id);
      if (target == null) target = anyOtherOnDuty(d);
      if (target == null) {
        visitService.cancel(v);
        notes.add(v.patientId, d.name + " is on leave and no other doctor is free. Your token is cancelled and any fee is refunded.");
        refunded++;
        continue;
      }
      queue.shift(e, target);
      v.doctorId = target.id;
      visits.save(v);
      for (Payment p : payments.findByVisitIdOrderById(v.id)) {
        if (St.DOCTOR.equals(p.stage) && St.DUE.equals(p.status)) {
          p.label = "Consultation, " + target.name;
          p.amount = target.consultationFee;
          payments.save(p);
        }
      }
      notes.add(v.patientId, d.name + " is on leave today. You are moved to " + target.name + " (" + target.room
          + "). Your token " + v.token + " and your place in line are kept.");
      moved++;
    }
    return d.name + " marked on leave. " + moved + " patient(s) moved to another doctor"
        + (refunded > 0 ? ", " + refunded + " token(s) cancelled and refunded" : "") + ".";
  }

  private Doctor anyOtherOnDuty(Doctor d) {
    for (Doctor x : doctors.findByDepartmentIdAndActiveTrueOrderById(d.departmentId)) {
      if (!x.id.equals(d.id) && !queue.onLeave(x)) return x;
    }
    return null;
  }

  // ---------- departments ----------

  public List<Object> departmentRows() {
    List<Object> out = new ArrayList<>();
    for (Department dp : depts.findAll()) {
      out.add(Json.m("id", dp.id, "name", dp.name, "code", dp.code, "type", dp.type, "defaultFee", dp.defaultFee,
          "avgServiceMinutes", dp.avgServiceMinutes, "staffAvailable", dp.staffAvailable, "staffNormal", dp.staffNormal,
          "currentDelayMinutes", dp.currentDelayMinutes));
    }
    return out;
  }

  public Department updateDepartment(Long id, Integer avg, Integer staffAvailable, Integer delay) {
    Department dp = depts.findById(id).orElseThrow(() -> new ApiException(404, "Department not found"));
    if (avg != null) dp.avgServiceMinutes = Math.max(1, Math.min(60, avg));
    if (staffAvailable != null) dp.staffAvailable = Math.max(1, Math.min(20, staffAvailable));
    if (delay != null) dp.currentDelayMinutes = Math.max(0, Math.min(240, delay));
    return depts.save(dp);
  }

  // ---------- lab tests ----------

  public LabTest saveLabTest(Long id, String name, String sampleType, Integer fastingHours, Boolean waterAllowed,
                             Integer price, String instructions) {
    LabTest t = id == null ? new LabTest() : labTests.findById(id).orElseThrow(() -> new ApiException(404, "Test not found"));
    if (name != null && !name.isBlank()) t.name = name.trim();
    if (t.name == null) throw new ApiException(400, "Enter the test name.");
    if (sampleType != null) t.sampleType = sampleType;
    if (t.sampleType == null) t.sampleType = "Blood";
    if (fastingHours != null) t.fastingHours = Math.max(0, Math.min(24, fastingHours));
    if (waterAllowed != null) t.waterAllowed = waterAllowed;
    if (price != null) t.price = Math.max(0, price);
    if (instructions != null) t.instructions = instructions;
    return labTests.save(t);
  }

  // ---------- staff ----------

  public StaffUser createStaff(String loginId, String password, String name, String role, Long doctorId) {
    if (loginId == null || loginId.isBlank() || password == null || password.length() < 6) {
      throw new ApiException(400, "Login ID and a password of at least 6 characters are required.");
    }
    if (staff.findByLoginId(loginId.trim().toLowerCase()).isPresent()) throw new ApiException(409, "That login ID is taken.");
    if (!List.of(St.RECEPTION, St.DOCTOR_ROLE, St.LAB_ROLE, St.PHARMACY_ROLE, St.ADMIN).contains(role)) {
      throw new ApiException(400, "Unknown role.");
    }
    if (St.DOCTOR_ROLE.equals(role) && doctorId == null) throw new ApiException(400, "Choose the doctor this login belongs to.");
    StaffUser u = new StaffUser();
    u.loginId = loginId.trim().toLowerCase();
    u.passwordHash = encoder.encode(password);
    u.name = name == null || name.isBlank() ? loginId : name.trim();
    u.role = role;
    u.doctorId = doctorId;
    return staff.save(u);
  }

  public List<Object> staffRows() {
    List<Object> out = new ArrayList<>();
    for (StaffUser u : staff.findAll()) {
      out.add(Json.m("id", u.id, "loginId", u.loginId, "name", u.name, "role", u.role, "doctorId", u.doctorId));
    }
    return out;
  }

  // ---------- numbers ----------

  public Map<String, Object> overview() {
    List<Object> qs = new ArrayList<>();
    int waiting = 0;
    for (String key : queue.allKeys()) {
      QueueService.QInfo q = queue.info(key);
      int w = queue.waiting(key).size();
      waiting += w;
      qs.add(Json.m("key", key, "name", q.name, "room", q.room, "waiting", w, "serving", queue.serving(key).size(),
          "minutes", queue.minutesForNewArrival(key)));
    }
    Map<String, Object> acc = accuracy();
    Map<String, Object> col = collections();
    return Json.m("tokensToday", visits.countByVisitDate(Tm.today()), "waiting", waiting, "queues", qs,
        "mae", acc.get("mae"), "maeBaseline", acc.get("maeBaseline"), "collectedToday", col.get("totalPaid"),
        "labEntriesToday", entries.countSince(Tm.startOfToday(), St.LAB));
  }

  public Map<String, Object> accuracy() {
    List<Prediction> ps = predictions.findTop200ByActualMinutesNotNullOrderByIdDesc();
    double sumM = 0;
    double sumB = 0;
    List<Object> rows = new ArrayList<>();
    for (Prediction p : ps) {
      sumM += Math.abs(p.predictedMinutes - p.actualMinutes);
      sumB += Math.abs(p.baselineMinutes - p.actualMinutes);
      if (rows.size() < 10) {
        QueueEntry e = entries.findById(p.queueEntryId).orElse(null);
        rows.add(Json.m("token", e == null ? "" : e.tokenLabel, "queue", e == null ? "" : e.queueKey,
            "predicted", p.predictedMinutes, "baseline", p.baselineMinutes, "actual", p.actualMinutes,
            "factors", p.factors));
      }
    }
    int n = ps.size();
    return Json.m("samples", n, "mae", n == 0 ? null : Math.round(sumM / n * 10) / 10.0,
        "maeBaseline", n == 0 ? null : Math.round(sumB / n * 10) / 10.0, "rows", rows);
  }

  public Map<String, Object> collections() {
    Map<String, int[]> byStage = new LinkedHashMap<>(); // [app, desk, due]
    byStage.put(St.DOCTOR, new int[3]);
    byStage.put(St.LAB, new int[3]);
    byStage.put(St.PHARMACY, new int[3]);
    int total = 0;
    LocalDate today = Tm.today();
    List<Object> recent = new ArrayList<>();
    List<Payment> all = payments.findAll();
    all.sort((a, b) -> Long.compare(b.id, a.id));
    for (Payment p : all) {
      int[] row = byStage.get(p.stage);
      if (row == null) continue;
      if (St.PAID.equals(p.status) && p.paidAt != null && p.paidAt.toLocalDate().equals(today)) {
        if (St.DESK.equals(p.channel)) row[1] += p.amount; else row[0] += p.amount;
        total += p.amount;
        if (recent.size() < 12) {
          Visit v = visits.findById(p.visitId).orElse(null);
          recent.add(Json.m("receiptNo", p.receiptNo, "token", v == null ? "" : v.token, "label", p.label,
              "method", p.method, "channel", p.channel, "amount", p.amount, "paidAt", p.paidAt.toString()));
        }
      } else if (St.DUE.equals(p.status)) {
        row[2] += p.amount;
      }
    }
    List<Object> stages = new ArrayList<>();
    for (Map.Entry<String, int[]> en : byStage.entrySet()) {
      stages.add(Json.m("stage", en.getKey(), "app", en.getValue()[0], "desk", en.getValue()[1], "due", en.getValue()[2]));
    }
    return Json.m("stages", stages, "totalPaid", total, "recent", recent);
  }

  // ---------- housekeeping ----------

  /** Every night: old unfinished queue entries are closed and deferred tests past their validity expire. */
  @Scheduled(cron = "0 5 0 * * *", zone = "Asia/Kolkata")
  public void nightly() {
    for (QueueEntry e : entries.withStatus(List.of(St.PAYMENT_DUE, St.WAITING, St.CALLED, St.IN_SERVICE, St.SKIPPED))) {
      if (e.createdAt.isBefore(Tm.startOfToday())) {
        e.status = St.EXPIRED;
        entries.save(e);
      }
    }
    for (LabOrder o : labOrders.findByStatus(St.DEFERRED)) {
      if (o.validUntil != null && o.validUntil.isBefore(Tm.today())) {
        o.status = "EXPIRED";
        labOrders.save(o);
      }
    }
    for (Visit v : visits.findByStatusAndCreatedAtBefore(St.ACTIVE, Tm.startOfToday())) {
      v.status = St.COMPLETED;
      visits.save(v);
    }
  }
}
