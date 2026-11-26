package com.medqueue.service;

import com.medqueue.config.ApiException;
import com.medqueue.config.Json;
import com.medqueue.config.St;
import com.medqueue.config.Tm;
import com.medqueue.model.*;
import com.medqueue.repo.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Booking, cancelling and the full picture of one visit as the patient app sees it. */
@Service
@Transactional
public class VisitService {
  private final VisitRepo visits;
  private final PatientRepo patients;
  private final DoctorRepo doctors;
  private final DepartmentRepo depts;
  private final QueueEntryRepo entries;
  private final PaymentRepo payments;
  private final LabOrderRepo labOrders;
  private final LabTestRepo labTests;
  private final ConsultationRepo consultations;
  private final PrescriptionItemRepo items;
  private final ReportRepo reports;
  private final QueueService queue;
  private final PaymentService paymentService;
  private final NotificationService notes;
  private final int paymentTimeoutMinutes;

  public VisitService(VisitRepo visits, PatientRepo patients, DoctorRepo doctors, DepartmentRepo depts,
                      QueueEntryRepo entries, PaymentRepo payments, LabOrderRepo labOrders, LabTestRepo labTests,
                      ConsultationRepo consultations, PrescriptionItemRepo items, ReportRepo reports,
                      QueueService queue, PaymentService paymentService, NotificationService notes,
                      @Value("${medqueue.payment-timeout-minutes:15}") int paymentTimeoutMinutes) {
    this.visits = visits;
    this.patients = patients;
    this.doctors = doctors;
    this.depts = depts;
    this.entries = entries;
    this.payments = payments;
    this.labOrders = labOrders;
    this.labTests = labTests;
    this.consultations = consultations;
    this.items = items;
    this.reports = reports;
    this.queue = queue;
    this.paymentService = paymentService;
    this.notes = notes;
    this.paymentTimeoutMinutes = paymentTimeoutMinutes;
  }

  public Visit get(Long id) {
    return visits.findById(id).orElseThrow(() -> new ApiException(404, "Visit not found"));
  }

  public Visit getOwned(Long id, Long accountId) {
    Visit v = get(id);
    if (!accountId.equals(v.accountId)) throw new ApiException(403, "This visit belongs to another account.");
    return v;
  }

  public Patient patientOwned(Long patientId, Long accountId) {
    Patient p = patients.findById(patientId).orElseThrow(() -> new ApiException(404, "Patient not found"));
    if (!accountId.equals(p.accountId)) throw new ApiException(403, "This profile belongs to another account.");
    return p;
  }

  // ---------- booking ----------

  /** Creates a token and the consultation bill. The patient joins the queue after paying. */
  public synchronized Visit book(Patient patient, Long departmentId, Long doctorId, String slot, String bookingType) {
    Department dept = depts.findById(departmentId).orElseThrow(() -> new ApiException(404, "Department not found"));
    if (!"CLINIC".equals(dept.type)) throw new ApiException(400, "Choose a doctor department.");

    List<Visit> open = visits.findByPatientIdAndStatusIn(patient.id, List.of(St.BOOKED, St.ACTIVE));
    if (!open.isEmpty()) {
      throw new ApiException(409, patient.name + " already has an active token (" + open.get(0).token
          + "). A second token cannot be booked until it is finished or cancelled.");
    }

    Doctor doc;
    if (doctorId == null) {
      doc = queue.bestDoctor(departmentId, null);
      if (doc == null) throw new ApiException(409, "No doctor is available in " + dept.name + " today.");
      slot = null;
    } else {
      doc = doctors.findById(doctorId).orElseThrow(() -> new ApiException(404, "Doctor not found"));
      if (!doc.departmentId.equals(departmentId)) throw new ApiException(400, "That doctor is not in this department.");
      if (!doc.active) throw new ApiException(409, doc.name + " is not taking patients.");
      if (queue.onLeave(doc)) throw new ApiException(409, doc.name + " is on leave today.");
      if (queue.isFull(doc)) throw new ApiException(409, doc.name + " has reached the daily limit of " + doc.maxPerDay + " patients.");
    }
    if (slot != null && !slot.isBlank()) {
      if (!freeSlots(doc).contains(slot)) throw new ApiException(409, "That time is no longer available.");
    } else {
      slot = null;
    }

    Visit v = new Visit();
    v.token = String.format("MQ-%04d", visits.countByVisitDate(Tm.today()) + 1);
    v.visitDate = Tm.today();
    v.patientId = patient.id;
    v.accountId = patient.accountId;
    v.departmentId = departmentId;
    v.doctorId = doc.id;
    v.bookingType = bookingType;
    v.slotTime = slot;
    v.status = St.BOOKED;
    v.presence = St.HOME;
    v.createdAt = Tm.now();
    visits.save(v);

    QueueEntry e = new QueueEntry();
    e.visitId = v.id;
    e.stage = St.DOCTOR;
    e.queueKey = QueueService.doctorKey(doc.id);
    e.tokenLabel = v.token;
    e.status = St.PAYMENT_DUE;
    e.createdAt = Tm.now();
    entries.save(e);
    paymentService.create(v, St.DOCTOR, "Consultation, " + doc.name, doc.consultationFee, e.id);
    notes.add(patient.id, "Token " + v.token + " booked with " + doc.name + ". Pay Rs " + doc.consultationFee
        + " within " + paymentTimeoutMinutes + " minutes to join the queue.");
    return v;
  }

  /** 15 minute slots of the doctor's OPD hours that are still in the future and not taken. */
  public List<String> freeSlots(Doctor d) {
    Set<String> taken = new HashSet<>();
    for (Visit x : visits.findByDoctorIdAndVisitDateAndStatusIn(d.id, Tm.today(), List.of(St.BOOKED, St.ACTIVE, St.COMPLETED))) {
      if (x.slotTime != null) taken.add(x.slotTime);
    }
    List<String> out = new ArrayList<>();
    LocalTime t = LocalTime.parse(d.opdStart);
    LocalTime end = LocalTime.parse(d.opdEnd);
    LocalTime now = Tm.now().toLocalTime();
    while (t.isBefore(end)) {
      String s = t.toString();
      if (t.isAfter(now) && !taken.contains(s)) out.add(s);
      t = t.plusMinutes(15);
    }
    return out;
  }

  public String cancel(Visit v) {
    return paymentService.cancelVisit(v);
  }

  public void setPresence(Visit v, String presence) {
    if (!St.HOME.equals(presence) && !St.ON_THE_WAY.equals(presence) && !St.REACHED.equals(presence)) {
      throw new ApiException(400, "Unknown presence");
    }
    v.presence = presence;
    visits.save(v);
  }

  /** Unpaid tokens are released after the payment time limit, so their place is not blocked. */
  @Scheduled(fixedDelay = 60_000)
  public void expireUnpaid() {
    LocalDateTime limit = Tm.now().minusMinutes(paymentTimeoutMinutes);
    for (Visit v : visits.findByStatusAndCreatedAtBefore(St.BOOKED, limit)) {
      for (QueueEntry e : entries.findByVisitIdOrderById(v.id)) {
        if (St.PAYMENT_DUE.equals(e.status)) {
          e.status = St.EXPIRED;
          entries.save(e);
        }
      }
      for (Payment p : payments.findByVisitIdOrderById(v.id)) {
        if (St.DUE.equals(p.status)) {
          p.status = St.VOID;
          payments.save(p);
        }
      }
      v.status = St.EXPIRED;
      visits.save(v);
      notes.add(v.patientId, "Token " + v.token + " expired because the fee was not paid in time.");
    }
  }

  // ---------- what the patient sees ----------

  private static boolean live(String status) {
    return St.PAYMENT_DUE.equals(status) || St.WAITING.equals(status) || St.CALLED.equals(status)
        || St.IN_SERVICE.equals(status) || St.SKIPPED.equals(status);
  }

  public Map<String, Object> summary(Visit v) {
    Doctor d = doctors.findById(v.doctorId).orElse(null);
    Patient p = patients.findById(v.patientId).orElse(null);
    return Json.m("id", v.id, "token", v.token, "date", v.visitDate.toString(), "status", v.status,
        "doctor", d == null ? null : d.name, "patient", p == null ? null : p.name);
  }

  public Map<String, Object> entryInfo(QueueEntry e) {
    QueueService.QInfo q = queue.info(e.queueKey);
    Map<String, Object> m = Json.m("entryId", e.id, "stage", e.stage, "status", e.status, "queueName", q.name,
        "room", q.room, "nextDay", e.nextDay, "tokenLabel", e.tokenLabel);
    if (St.WAITING.equals(e.status)) {
      QueueService.Pred pr = queue.forEntry(e);
      m.put("position", queue.positionOf(e));
      m.put("waitingCount", queue.waiting(e.queueKey).size());
      m.put("pred", pr);
      m.put("expectedAt", Tm.now().plusMinutes(pr.minutes).toLocalTime().withSecond(0).toString());
    }
    return m;
  }

  public Map<String, Object> detail(Visit v) {
    Patient pt = patients.findById(v.patientId).orElseThrow(() -> new ApiException(404, "Patient not found"));
    Doctor d = doctors.findById(v.doctorId).orElseThrow(() -> new ApiException(404, "Doctor not found"));
    Department dp = depts.findById(v.departmentId).orElseThrow(() -> new ApiException(404, "Department not found"));
    Map<String, Object> m = Json.m("id", v.id, "token", v.token, "date", v.visitDate.toString(), "status", v.status,
        "presence", v.presence, "bookingType", v.bookingType, "slot", v.slotTime,
        "patient", Json.m("id", pt.id, "name", pt.name, "age", pt.age, "relation", pt.relation),
        "doctor", Json.m("id", d.id, "name", d.name, "room", d.room, "specialization", d.specialization),
        "department", Json.m("id", dp.id, "name", dp.name),
        "payTimeoutMinutes", paymentTimeoutMinutes, "createdAt", v.createdAt.toString());

    List<QueueEntry> es = entries.findByVisitIdOrderById(v.id);
    QueueEntry cur = null;
    List<Object> nextDay = new ArrayList<>();
    for (QueueEntry e : es) {
      if (e.nextDay) {
        if (live(e.status)) nextDay.add(entryInfo(e));
      } else if (live(e.status)) {
        cur = e;
      }
    }
    m.put("current", cur == null ? null : entryInfo(cur));
    m.put("nextDay", nextDay);

    List<Object> pays = new ArrayList<>();
    for (Payment p : payments.findByVisitIdOrderById(v.id)) {
      if (St.VOID.equals(p.status)) continue;
      pays.add(Json.m("id", p.id, "stage", p.stage, "label", p.label, "amount", p.amount, "status", p.status,
          "method", p.method, "channel", p.channel, "receiptNo", p.receiptNo,
          "paidAt", p.paidAt == null ? null : p.paidAt.toString()));
    }
    m.put("payments", pays);

    Consultation c = consultations.findByVisitId(v.id).orElse(null);
    List<PrescriptionItem> its = new ArrayList<>();
    if (c != null) {
      its = items.findByConsultationIdOrderById(c.id);
      List<Object> rows = new ArrayList<>();
      for (PrescriptionItem i : its) {
        rows.add(Json.m("id", i.id, "name", i.medicineName, "dose", i.dose, "frequency", i.frequency, "days", i.days,
            "price", i.unitPrice, "taken", i.taken));
      }
      m.put("prescription", Json.m("advice", c.advice, "followUp", c.followUp, "at", c.consultedAt.toString(),
          "doctor", d.name, "items", rows));
    } else {
      m.put("prescription", null);
    }

    List<Object> labs = new ArrayList<>();
    for (LabOrder o : labOrders.findByVisitIdOrderById(v.id)) {
      LabTest t = labTests.findById(o.labTestId).orElse(null);
      Report r = reports.findByLabOrderId(o.id).orElse(null);
      labs.add(Json.m("id", o.id, "test", t == null ? "?" : t.name, "sample", t == null ? "" : t.sampleType,
          "price", t == null ? 0 : t.price, "status", o.status, "selected", o.selected, "prepRules", o.prepRules,
          "scheduledFor", o.scheduledFor == null ? null : o.scheduledFor.toString(),
          "validUntil", o.validUntil == null ? null : o.validUntil.toString(),
          "report", r == null ? null : Json.m("text", r.resultText, "at", r.publishedAt.toString())));
    }
    m.put("labOrders", labs);

    m.put("journey", journey(v, es, c != null, !labs.isEmpty(), !its.isEmpty()));
    return m;
  }

  private List<Object> journey(Visit v, List<QueueEntry> es, boolean consulted, boolean hasLab, boolean hasMeds) {
    List<Object> steps = new ArrayList<>();
    steps.add(step("Doctor", stageState(es, St.DOCTOR), consulted ? "Consultation done" : "Pay the fee, then wait in the doctor's queue"));
    if (hasLab) {
      String s = stageState(es, St.LAB);
      boolean payPending = "upcoming".equals(s) && paymentService.dueOf(v.id, St.LAB) != null;
      steps.add(step("Lab", payPending ? "current" : s, payPending ? "Choose tests and pay to join the lab queue" : "Lab tests"));
    } else if (!consulted) {
      steps.add(step("Lab", "upcoming", "Added to this token if your doctor orders tests"));
    }
    if (hasMeds) {
      steps.add(step("Pharmacy", stageState(es, St.PHARMACY), "Pay only for the medicines you take"));
    } else if (!consulted) {
      steps.add(step("Pharmacy", "upcoming", "Added to this token if your doctor prescribes medicines"));
    }
    return steps;
  }

  private Map<String, Object> step(String label, String state, String note) {
    return Json.m("label", label, "state", state, "note", note);
  }

  private String stageState(List<QueueEntry> es, String stage) {
    String state = "upcoming";
    for (QueueEntry e : es) {
      if (e.nextDay || !stage.equals(e.stage)) continue;
      if (St.STAGE_DONE.equals(e.status)) state = "done";
      else if (live(e.status)) state = "current";
      else if (St.CANCELLED.equals(e.status) || St.EXPIRED.equals(e.status)) state = "stopped";
    }
    return state;
  }
}
