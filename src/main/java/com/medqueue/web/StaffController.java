package com.medqueue.web;

import com.medqueue.config.*;
import com.medqueue.model.*;
import com.medqueue.repo.*;
import com.medqueue.service.*;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** Desks: reception, doctor, lab and pharmacy. Each desk only works on its own queue. */
@RestController
@RequestMapping("/api/s")
public class StaffController {
  public record FinishConsult(Long entryId, String advice, String followUp, List<ClinicalService.MedLine> meds, List<Long> labTestIds) {}
  public record LabFinish(Long entryId, List<Long> deferOrderIds) {}
  public record ReportReq(Long orderId, String resultText) {}
  public record LabSelect(Long visitId, List<Long> orderIds) {}
  public record BillReq(Long entryId, List<Long> takenItemIds) {}
  public record EntryReq(Long entryId) {}
  public record RecordPay(String method) {}
  public record DelayReq(Integer minutes) {}
  public record WalkIn(String name, String mobile, Long departmentId, Long doctorId) {}
  public record ShiftReq(Long entryId, Long doctorId) {}
  public record PresenceReq(String presence) {}

  private final QueueService queue;
  private final VisitService visitService;
  private final ClinicalService clinical;
  private final PaymentService paymentService;
  private final AdminService admin;
  private final VisitRepo visits;
  private final PatientRepo patients;
  private final AccountRepo accounts;
  private final PaymentRepo payments;
  private final QueueEntryRepo entries;
  private final LabOrderRepo labOrders;
  private final LabTestRepo labTests;
  private final ConsultationRepo consultations;
  private final PrescriptionItemRepo items;
  private final DoctorRepo doctors;
  private final DepartmentRepo depts;
  private final MedicineRepo medicines;

  public StaffController(QueueService queue, VisitService visitService, ClinicalService clinical,
                         PaymentService paymentService, AdminService admin, VisitRepo visits, PatientRepo patients,
                         AccountRepo accounts, PaymentRepo payments, QueueEntryRepo entries, LabOrderRepo labOrders,
                         LabTestRepo labTests, ConsultationRepo consultations, PrescriptionItemRepo items,
                         DoctorRepo doctors, DepartmentRepo depts, MedicineRepo medicines) {
    this.queue = queue;
    this.visitService = visitService;
    this.clinical = clinical;
    this.paymentService = paymentService;
    this.admin = admin;
    this.visits = visits;
    this.patients = patients;
    this.accounts = accounts;
    this.payments = payments;
    this.entries = entries;
    this.labOrders = labOrders;
    this.labTests = labTests;
    this.consultations = consultations;
    this.items = items;
    this.doctors = doctors;
    this.depts = depts;
    this.medicines = medicines;
  }

  // ---------- helpers ----------

  private static void need(AuthUser u, String... roles) {
    for (String r : roles) {
      if (r.equals(u.role())) return;
    }
    throw new ApiException(403, "Your role cannot do this.");
  }

  private static String keyOf(AuthUser u) {
    switch (u.role()) {
      case St.DOCTOR_ROLE:
        if (u.doctorId() == null) throw new ApiException(403, "This login is not linked to a doctor.");
        return QueueService.doctorKey(u.doctorId());
      case St.LAB_ROLE:
        return "LAB";
      case St.PHARMACY_ROLE:
        return "PHARM";
      default:
        throw new ApiException(403, "This role has no queue.");
    }
  }

  private QueueEntry mine(AuthUser u, Long entryId) {
    QueueEntry e = queue.get(entryId);
    if (!keyOf(u).equals(e.queueKey)) throw new ApiException(403, "This token is not in your queue.");
    return e;
  }

  private Map<String, Object> person(QueueEntry e) {
    Visit v = visits.findById(e.visitId).orElseThrow(() -> new ApiException(404, "Visit not found"));
    Patient p = patients.findById(v.patientId).orElse(null);
    long mins = e.enteredAt == null ? 0 : Duration.between(e.enteredAt, Tm.now()).toMinutes();
    return Json.m("entryId", e.id, "visitId", v.id, "token", e.tokenLabel, "status", e.status,
        "patient", p == null ? "" : p.name, "age", p == null ? null : p.age, "relation", p == null ? null : p.relation,
        "presence", v.presence, "waitingMinutes", mins, "nextDay", e.nextDay);
  }

  // ---------- my desk ----------

  @GetMapping("/desk")
  public Map<String, Object> desk(@AuthenticationPrincipal AuthUser u) {
    need(u, St.DOCTOR_ROLE, St.LAB_ROLE, St.PHARMACY_ROLE);
    String key = keyOf(u);
    QueueService.QInfo q = queue.info(key);
    Map<String, Object> m = Json.m("role", u.role(), "key", key, "name", q.name, "room", q.room, "avg", q.avg,
        "delay", q.delay, "staff", q.staff, "newArrivalMinutes", queue.minutesForNewArrival(key));
    if (q.doctor != null) {
      m.put("issued", queue.issued(q.doctor));
      m.put("maxPerDay", q.doctor.maxPerDay);
      m.put("onLeave", queue.onLeave(q.doctor));
    }
    List<Object> serving = new ArrayList<>();
    for (QueueEntry e : queue.serving(key)) serving.add(servingView(e));
    m.put("serving", serving);
    List<Object> waiting = new ArrayList<>();
    for (QueueEntry e : queue.waiting(key)) {
      Map<String, Object> row = person(e);
      row.put("estimate", queue.forEntry(e).minutes);
      waiting.add(row);
    }
    m.put("waiting", waiting);
    List<Object> skipped = new ArrayList<>();
    for (QueueEntry e : entries.inStates(key, List.of(St.SKIPPED), Tm.startOfToday())) skipped.add(person(e));
    m.put("skipped", skipped);

    if (St.LAB_ROLE.equals(u.role())) {
      List<Object> due = new ArrayList<>();
      for (Payment p : payments.findByStatus(St.DUE)) {
        if (!St.LAB.equals(p.stage)) continue;
        Visit v = visits.findById(p.visitId).orElse(null);
        if (v == null || !St.ACTIVE.equals(v.status)) continue;
        Patient pt = patients.findById(v.patientId).orElse(null);
        List<Object> orders = new ArrayList<>();
        for (LabOrder o : labOrders.findByVisitIdOrderById(v.id)) {
          if (!St.ORDERED.equals(o.status)) continue;
          LabTest t = labTests.findById(o.labTestId).orElse(null);
          orders.add(Json.m("id", o.id, "test", t == null ? "?" : t.name, "price", t == null ? 0 : t.price, "selected", o.selected));
        }
        due.add(Json.m("paymentId", p.id, "visitId", v.id, "token", v.token, "patient", pt == null ? "" : pt.name,
            "amount", p.amount, "orders", orders));
      }
      m.put("labDue", due);
      List<Object> pend = new ArrayList<>();
      for (LabOrder o : labOrders.findByStatus(St.COLLECTED)) {
        Visit v = visits.findById(o.visitId).orElse(null);
        Patient pt = v == null ? null : patients.findById(v.patientId).orElse(null);
        LabTest t = labTests.findById(o.labTestId).orElse(null);
        pend.add(Json.m("orderId", o.id, "token", v == null ? "" : v.token, "patient", pt == null ? "" : pt.name,
            "test", t == null ? "?" : t.name));
      }
      m.put("pendingReports", pend);
    }
    if (St.PHARMACY_ROLE.equals(u.role())) {
      List<Object> due = new ArrayList<>();
      for (Payment p : payments.findByStatus(St.DUE)) {
        if (!St.PHARMACY.equals(p.stage)) continue;
        Visit v = visits.findById(p.visitId).orElse(null);
        Patient pt = v == null ? null : patients.findById(v.patientId).orElse(null);
        due.add(Json.m("paymentId", p.id, "token", v == null ? "" : v.token, "patient", pt == null ? "" : pt.name,
            "amount", p.amount, "label", p.label));
      }
      m.put("pharmacyDue", due);
    }
    return m;
  }

  /** The patient at the desk now, with what this desk needs to see. */
  private Map<String, Object> servingView(QueueEntry e) {
    Map<String, Object> m = person(e);
    Visit v = visits.findById(e.visitId).orElseThrow(() -> new ApiException(404, "Visit not found"));
    if (St.LAB.equals(e.stage)) {
      List<Object> orders = new ArrayList<>();
      for (LabOrder o : labOrders.findByQueueEntryId(e.id)) {
        LabTest t = labTests.findById(o.labTestId).orElse(null);
        orders.add(Json.m("id", o.id, "test", t == null ? "?" : t.name, "sample", t == null ? "" : t.sampleType,
            "status", o.status, "prepRules", o.prepRules));
      }
      m.put("orders", orders);
    } else if (St.PHARMACY.equals(e.stage)) {
      Consultation c = consultations.findByVisitId(v.id).orElse(null);
      List<Object> rows = new ArrayList<>();
      if (c != null) {
        for (PrescriptionItem i : items.findByConsultationIdOrderById(c.id)) {
          rows.add(Json.m("id", i.id, "name", i.medicineName, "dose", i.dose, "frequency", i.frequency, "days", i.days,
              "price", i.unitPrice, "taken", i.taken));
        }
      }
      m.put("items", rows);
      Payment due = paymentService.dueOf(v.id, St.PHARMACY);
      m.put("bill", due == null ? null : Json.m("paymentId", due.id, "amount", due.amount, "label", due.label));
      Payment paid = null;
      for (Payment p : payments.findByVisitIdOrderById(v.id)) {
        if (St.PHARMACY.equals(p.stage) && St.PAID.equals(p.status)) paid = p;
      }
      m.put("paid", paid == null ? null : Json.m("amount", paid.amount, "receiptNo", paid.receiptNo, "channel", paid.channel));
    }
    return m;
  }

  // ---------- queue actions ----------

  @PostMapping("/queue/call-next")
  public Map<String, Object> callNext(@AuthenticationPrincipal AuthUser u) {
    need(u, St.DOCTOR_ROLE, St.LAB_ROLE, St.PHARMACY_ROLE);
    QueueEntry e = queue.callNext(keyOf(u));
    return Json.m("entryId", e.id, "token", e.tokenLabel);
  }

  @PostMapping("/queue/start")
  public Map<String, Object> start(@AuthenticationPrincipal AuthUser u, @RequestBody EntryReq r) {
    need(u, St.DOCTOR_ROLE, St.LAB_ROLE, St.PHARMACY_ROLE);
    mine(u, r.entryId());
    queue.start(r.entryId());
    return Json.m("ok", true);
  }

  @PostMapping("/queue/skip")
  public Map<String, Object> skip(@AuthenticationPrincipal AuthUser u, @RequestBody EntryReq r) {
    need(u, St.DOCTOR_ROLE, St.LAB_ROLE, St.PHARMACY_ROLE);
    mine(u, r.entryId());
    queue.skip(r.entryId());
    return Json.m("ok", true);
  }

  @PostMapping("/queue/requeue")
  public Map<String, Object> requeue(@AuthenticationPrincipal AuthUser u, @RequestBody EntryReq r) {
    need(u, St.DOCTOR_ROLE, St.LAB_ROLE, St.PHARMACY_ROLE);
    mine(u, r.entryId());
    queue.requeue(r.entryId());
    return Json.m("ok", true);
  }

  @PostMapping("/delay")
  public Map<String, Object> delay(@AuthenticationPrincipal AuthUser u, @RequestBody DelayReq r) {
    need(u, St.DOCTOR_ROLE, St.LAB_ROLE, St.PHARMACY_ROLE);
    QueueService.QInfo q = queue.info(keyOf(u));
    admin.updateDepartment(q.dept.id, null, null, r.minutes());
    return Json.m("delay", r.minutes());
  }

  // ---------- doctor, lab, pharmacy ----------

  @PostMapping("/doctor/finish")
  public Map<String, Object> finishConsult(@AuthenticationPrincipal AuthUser u, @RequestBody FinishConsult r) {
    need(u, St.DOCTOR_ROLE);
    clinical.finishConsult(r.entryId(), keyOf(u), r.advice(), r.followUp(), r.meds(), r.labTestIds());
    return Json.m("ok", true);
  }

  @GetMapping("/catalog")
  public Map<String, Object> catalog(@AuthenticationPrincipal AuthUser u) {
    List<Object> tests = new ArrayList<>();
    for (LabTest t : labTests.findAllByOrderByName()) {
      if (t.active) tests.add(Json.m("id", t.id, "name", t.name, "fastingHours", t.fastingHours, "price", t.price));
    }
    List<Object> meds = new ArrayList<>();
    for (Medicine md : medicines.findAllByOrderByName()) meds.add(Json.m("name", md.name, "price", md.price));
    return Json.m("labTests", tests, "medicines", meds);
  }

  @PostMapping("/lab/select")
  public Map<String, Object> labSelect(@AuthenticationPrincipal AuthUser u, @RequestBody LabSelect r) {
    need(u, St.LAB_ROLE);
    int amount = clinical.selectLabTests(visitService.get(r.visitId()), r.orderIds());
    return Json.m("amount", amount);
  }

  @PostMapping("/lab/finish")
  public Map<String, Object> labFinish(@AuthenticationPrincipal AuthUser u, @RequestBody LabFinish r) {
    need(u, St.LAB_ROLE);
    clinical.finishLab(r.entryId(), r.deferOrderIds());
    return Json.m("ok", true);
  }

  @PostMapping("/lab/report")
  public Map<String, Object> labReport(@AuthenticationPrincipal AuthUser u, @RequestBody ReportReq r) {
    need(u, St.LAB_ROLE);
    clinical.publishReport(r.orderId(), r.resultText(), u.id());
    return Json.m("ok", true);
  }

  @PostMapping("/pharmacy/bill")
  public Map<String, Object> bill(@AuthenticationPrincipal AuthUser u, @RequestBody BillReq r) {
    need(u, St.PHARMACY_ROLE);
    Payment p = clinical.billMedicines(r.entryId(), r.takenItemIds());
    return Json.m("amount", p == null ? 0 : p.amount);
  }

  @PostMapping("/pharmacy/finish")
  public Map<String, Object> pharmacyFinish(@AuthenticationPrincipal AuthUser u, @RequestBody EntryReq r) {
    need(u, St.PHARMACY_ROLE);
    clinical.finishPharmacy(r.entryId());
    return Json.m("ok", true);
  }

  // ---------- desk payments (shown in the patient app with a receipt) ----------

  @PostMapping("/payments/{id}/record")
  public Map<String, Object> record(@AuthenticationPrincipal AuthUser u, @PathVariable Long id, @RequestBody RecordPay r) {
    Payment p = paymentService.get(id);
    switch (p.stage) {
      case St.DOCTOR -> need(u, St.RECEPTION, St.ADMIN);
      case St.LAB -> need(u, St.LAB_ROLE, St.RECEPTION, St.ADMIN);
      default -> need(u, St.PHARMACY_ROLE, St.ADMIN);
    }
    String method = r.method() == null ? "CASH" : r.method().toUpperCase();
    if (!List.of("CASH", "CARD", "UPI").contains(method)) throw new ApiException(400, "Use CASH, CARD or UPI.");
    Payment done = paymentService.settle(id, method, St.DESK, u.id());
    return Json.m("receiptNo", done.receiptNo, "amount", done.amount);
  }

  // ---------- reception ----------

  @GetMapping("/reception")
  public Map<String, Object> reception(@AuthenticationPrincipal AuthUser u) {
    need(u, St.RECEPTION, St.ADMIN);
    List<Object> fees = new ArrayList<>();
    for (Payment p : payments.findByStatus(St.DUE)) {
      if (!St.DOCTOR.equals(p.stage)) continue;
      Visit v = visits.findById(p.visitId).orElse(null);
      if (v == null || !St.BOOKED.equals(v.status)) continue;
      Patient pt = patients.findById(v.patientId).orElse(null);
      fees.add(Json.m("paymentId", p.id, "token", v.token, "patient", pt == null ? "" : pt.name, "label", p.label, "amount", p.amount));
    }
    List<Object> active = new ArrayList<>();
    for (Visit v : visits.findByVisitDate(Tm.today())) {
      if (!St.BOOKED.equals(v.status) && !St.ACTIVE.equals(v.status)) continue;
      Patient pt = patients.findById(v.patientId).orElse(null);
      Doctor d = doctors.findById(v.doctorId).orElse(null);
      QueueEntry cur = null;
      for (QueueEntry e : entries.findByVisitIdOrderById(v.id)) {
        if (!e.nextDay && (St.PAYMENT_DUE.equals(e.status) || St.WAITING.equals(e.status) || St.CALLED.equals(e.status)
            || St.IN_SERVICE.equals(e.status) || St.SKIPPED.equals(e.status))) cur = e;
      }
      active.add(Json.m("visitId", v.id, "token", v.token, "patient", pt == null ? "" : pt.name,
          "doctor", d == null ? "" : d.name, "stage", cur == null ? "" : cur.stage, "status", cur == null ? v.status : cur.status,
          "presence", v.presence, "entryId", cur == null ? null : cur.id, "doctorId", v.doctorId, "departmentId", v.departmentId));
    }
    return Json.m("fees", fees, "active", active, "doctors", admin.doctorRows());
  }

  @PostMapping("/reception/walkin")
  public Map<String, Object> walkIn(@AuthenticationPrincipal AuthUser u, @RequestBody WalkIn r) {
    need(u, St.RECEPTION, St.ADMIN);
    if (r.name() == null || r.name().isBlank()) throw new ApiException(400, "Enter the patient name.");
    if (r.departmentId() == null) throw new ApiException(400, "Choose a department.");
    String mobile = AuthController.mobileOf(r.mobile());
    Account a = accounts.findByMobile(mobile).orElse(null);
    if (a == null) {
      a = new Account();
      a.mobile = mobile;
      a.createdAt = Tm.now();
      accounts.save(a);
    }
    Patient found = null;
    List<Patient> existing = patients.findByAccountIdOrderById(a.id);
    for (Patient p : existing) {
      if (p.name.equalsIgnoreCase(r.name().trim())) found = p;
    }
    if (found == null) {
      found = new Patient();
      found.accountId = a.id;
      found.name = r.name().trim();
      found.relation = existing.isEmpty() ? "Self" : "Family";
      patients.save(found);
    }
    Visit v = visitService.book(found, r.departmentId(), r.doctorId(), null, "WALKIN");
    v.presence = St.REACHED;
    visits.save(v);
    return visitService.detail(v);
  }

  @PostMapping("/reception/shift")
  public Map<String, Object> shift(@AuthenticationPrincipal AuthUser u, @RequestBody ShiftReq r) {
    need(u, St.RECEPTION, St.ADMIN);
    QueueEntry e = queue.get(r.entryId());
    if (!St.DOCTOR.equals(e.stage)) throw new ApiException(400, "Only a doctor queue token can be shifted.");
    if (!St.WAITING.equals(e.status) && !St.PAYMENT_DUE.equals(e.status)) throw new ApiException(409, "This token is not waiting.");
    Doctor target = doctors.findById(r.doctorId()).orElseThrow(() -> new ApiException(404, "Doctor not found"));
    Visit v = visits.findById(e.visitId).orElseThrow(() -> new ApiException(404, "Visit not found"));
    if (!target.departmentId.equals(v.departmentId)) throw new ApiException(400, "Choose a doctor of the same department.");
    if (queue.onLeave(target) || !target.active) throw new ApiException(409, target.name + " is not available today.");
    queue.shift(e, target);
    v.doctorId = target.id;
    visits.save(v);
    return Json.m("ok", true);
  }

  @PostMapping("/visits/{id}/presence")
  public Map<String, Object> presence(@AuthenticationPrincipal AuthUser u, @PathVariable Long id, @RequestBody PresenceReq r) {
    visitService.setPresence(visitService.get(id), r.presence());
    return Json.m("ok", true);
  }
}
