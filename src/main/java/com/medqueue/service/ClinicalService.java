package com.medqueue.service;

import com.medqueue.config.ApiException;
import com.medqueue.config.St;
import com.medqueue.config.Tm;
import com.medqueue.model.*;
import com.medqueue.repo.*;
import java.time.LocalDate;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What happens at each desk after the patient is called: doctor, lab and pharmacy. */
@Service
@Transactional
public class ClinicalService {

  public record MedLine(String name, String dose, String frequency, String days) {}

  private final VisitRepo visits;
  private final QueueEntryRepo entries;
  private final ConsultationRepo consultations;
  private final PrescriptionItemRepo items;
  private final MedicineRepo medicines;
  private final LabTestRepo labTests;
  private final LabOrderRepo labOrders;
  private final ReportRepo reports;
  private final QueueService queue;
  private final PaymentService paymentService;
  private final NotificationService notes;
  private final int labValidDays;
  private final boolean allowSameDayRebook;
  private final int defaultMedicinePrice;

  public ClinicalService(VisitRepo visits, QueueEntryRepo entries, ConsultationRepo consultations,
                         PrescriptionItemRepo items, MedicineRepo medicines, LabTestRepo labTests,
                         LabOrderRepo labOrders, ReportRepo reports, QueueService queue,
                         PaymentService paymentService, NotificationService notes,
                         @Value("${medqueue.lab-valid-days:7}") int labValidDays,
                         @Value("${medqueue.allow-same-day-rebook:true}") boolean allowSameDayRebook,
                         @Value("${medqueue.default-medicine-price:40}") int defaultMedicinePrice) {
    this.visits = visits;
    this.entries = entries;
    this.consultations = consultations;
    this.items = items;
    this.medicines = medicines;
    this.labTests = labTests;
    this.labOrders = labOrders;
    this.reports = reports;
    this.queue = queue;
    this.paymentService = paymentService;
    this.notes = notes;
    this.labValidDays = labValidDays;
    this.allowSameDayRebook = allowSameDayRebook;
    this.defaultMedicinePrice = defaultMedicinePrice;
  }

  private Visit visitOf(QueueEntry e) {
    return visits.findById(e.visitId).orElseThrow(() -> new ApiException(404, "Visit not found"));
  }

  private void mustBeAtDesk(QueueEntry e, String stage, String queueKey) {
    if (!stage.equals(e.stage) || !queueKey.equals(e.queueKey)) {
      throw new ApiException(403, "This token is not in your queue.");
    }
    if (!St.CALLED.equals(e.status) && !St.IN_SERVICE.equals(e.status)) {
      throw new ApiException(409, "Call the patient first.");
    }
  }

  // ---------- doctor ----------

  public Visit finishConsult(Long entryId, String queueKey, String advice, String followUp,
                             List<MedLine> meds, List<Long> labTestIds) {
    QueueEntry e = queue.get(entryId);
    mustBeAtDesk(e, St.DOCTOR, queueKey);
    Visit v = visitOf(e);
    if (consultations.findByVisitId(v.id).isPresent()) throw new ApiException(409, "Consultation already saved.");

    Consultation c = new Consultation();
    c.visitId = v.id;
    c.doctorId = v.doctorId;
    c.advice = advice == null ? "" : advice.trim();
    c.followUp = followUp == null || followUp.isBlank() ? "none" : followUp.trim();
    c.consultedAt = Tm.now();
    consultations.save(c);

    int medCount = 0;
    if (meds != null) {
      for (MedLine m : meds) {
        if (m == null || m.name() == null || m.name().isBlank()) continue;
        PrescriptionItem i = new PrescriptionItem();
        i.consultationId = c.id;
        i.medicineName = m.name().trim();
        i.dose = m.dose() == null ? "" : m.dose().trim();
        i.frequency = m.frequency() == null ? "" : m.frequency().trim();
        i.days = m.days() == null ? "" : m.days().trim();
        i.unitPrice = medicines.findByNameIgnoreCase(i.medicineName).map(x -> x.price).orElse(defaultMedicinePrice);
        i.taken = true;
        items.save(i);
        medCount++;
      }
    }

    int labCount = 0;
    if (labTestIds != null) {
      for (Long id : labTestIds) {
        LabTest t = labTests.findById(id).orElse(null);
        if (t == null) continue;
        LabOrder o = new LabOrder();
        o.visitId = v.id;
        o.labTestId = t.id;
        o.status = St.ORDERED;
        o.selected = true;
        o.prepRules = prepText(t); // copied now, so a later change to the test does not change this order
        o.validUntil = Tm.today().plusDays(labValidDays);
        o.createdAt = Tm.now();
        labOrders.save(o);
        labCount++;
      }
    }

    queue.finish(e);
    notes.add(v.patientId, "Your prescription is ready in Records.");
    if (labCount > 0) {
      int amount = paymentService.refreshLabBillOrCreate(v);
      notes.add(v.patientId, "Your doctor advised " + labCount + " lab test(s). Choose the tests you will do now and pay Rs "
          + amount + " to join the lab queue. Preparation rules are in Records.");
    } else {
      moveToPharmacyOrComplete(v);
    }
    return v;
  }

  public static String prepText(LabTest t) {
    StringBuilder b = new StringBuilder();
    b.append(t.fastingHours > 0 ? "Fast for " + t.fastingHours + " hours before the test." : "No fasting needed.");
    if (t.fastingHours > 0) b.append(t.waterAllowed ? " Plain water is allowed." : " Do not drink water.");
    if (t.instructions != null && !t.instructions.isBlank()) b.append(" ").append(t.instructions.trim());
    return b.toString();
  }

  /** After the doctor or the lab: send the token to the pharmacy queue, or finish the visit. */
  public void moveToPharmacyOrComplete(Visit v) {
    Consultation c = consultations.findByVisitId(v.id).orElse(null);
    boolean hasMeds = c != null && !items.findByConsultationIdOrderById(c.id).isEmpty();
    if (hasMeds) {
      QueueEntry q = new QueueEntry();
      q.visitId = v.id;
      q.stage = St.PHARMACY;
      q.queueKey = "PHARM";
      q.tokenLabel = v.token;
      q.status = St.PAYMENT_DUE;
      q.createdAt = Tm.now();
      entries.save(q);
      queue.enter(q);
      notes.add(v.patientId, "You are in the pharmacy queue, number " + queue.positionOf(q)
          + ". You pay only for the medicines you take.");
    } else {
      complete(v);
    }
  }

  private void complete(Visit v) {
    v.status = St.COMPLETED;
    v.completedAt = Tm.now();
    visits.save(v);
    notes.add(v.patientId, "Visit complete. Your prescription and reports are in Records.");
  }

  // ---------- lab ----------

  /** The patient ticks the tests to do now (or the lab desk does it for them). */
  public int selectLabTests(Visit v, List<Long> orderIds) {
    boolean any = false;
    for (LabOrder o : labOrders.findByVisitIdOrderById(v.id)) {
      if (!St.ORDERED.equals(o.status)) continue;
      o.selected = orderIds != null && orderIds.contains(o.id);
      labOrders.save(o);
      any = true;
    }
    if (!any) throw new ApiException(409, "There are no tests waiting for selection.");
    return paymentService.refreshLabBill(v.id);
  }

  /** The patient does not want any test now: no payment, the token moves on. */
  public void skipLab(Visit v) {
    for (LabOrder o : labOrders.findByVisitIdOrderById(v.id)) {
      if (St.ORDERED.equals(o.status)) {
        o.status = St.SKIPPED_TEST;
        labOrders.save(o);
      }
    }
    Payment due = paymentService.dueOf(v.id, St.LAB);
    if (due != null) {
      due.status = St.VOID;
      paymentService.save(due);
    }
    notes.add(v.patientId, "Lab tests skipped for now.");
    moveToPharmacyOrComplete(v);
  }

  /** Lab finishes the visit at the counter. Tests whose preparation was not met are deferred, not charged again. */
  public void finishLab(Long entryId, List<Long> deferOrderIds) {
    QueueEntry e = queue.get(entryId);
    mustBeAtDesk(e, St.LAB, "LAB");
    Visit v = visitOf(e);
    for (LabOrder o : labOrders.findByQueueEntryId(e.id)) {
      if (!St.PAID.equals(o.status)) continue;
      LabTest t = labTests.findById(o.labTestId).orElse(null);
      String name = t == null ? "Test" : t.name;
      if (deferOrderIds != null && deferOrderIds.contains(o.id)) {
        o.status = St.DEFERRED;
        o.scheduledFor = Tm.today().plusDays(1);
        notes.add(v.patientId, name + " is moved to another day because the preparation was not met. It is already paid, "
            + "so there is no new fee. It stays valid until " + o.validUntil + ".");
      } else {
        o.status = St.COLLECTED;
      }
      labOrders.save(o);
    }
    queue.finish(e);
    notes.add(v.patientId, "Samples collected. Reports appear in Records when ready.");
    if (!e.nextDay) moveToPharmacyOrComplete(v);
  }

  public void publishReport(Long orderId, String text, Long staffId) {
    LabOrder o = labOrders.findById(orderId).orElseThrow(() -> new ApiException(404, "Lab order not found"));
    if (!St.COLLECTED.equals(o.status)) throw new ApiException(409, "Collect the sample before publishing a report.");
    if (text == null || text.isBlank()) throw new ApiException(400, "Enter the result.");
    Report r = new Report();
    r.labOrderId = o.id;
    r.resultText = text.trim();
    r.publishedBy = staffId;
    r.publishedAt = Tm.now();
    reports.save(r);
    o.status = St.DONE;
    labOrders.save(o);
    Visit v = visits.findById(o.visitId).orElseThrow(() -> new ApiException(404, "Visit not found"));
    notes.add(v.patientId, "Your lab report is ready in Records.");
  }

  /** A deferred (already paid) test gets a new lab token. No new payment. */
  public QueueEntry rebookDeferred(Long orderId, Long accountId) {
    LabOrder o = labOrders.findById(orderId).orElseThrow(() -> new ApiException(404, "Lab order not found"));
    Visit v = visits.findById(o.visitId).orElseThrow(() -> new ApiException(404, "Visit not found"));
    if (!accountId.equals(v.accountId)) throw new ApiException(403, "This order belongs to another account.");
    if (!St.DEFERRED.equals(o.status)) throw new ApiException(409, "This test is not waiting for a new day.");
    LocalDate today = Tm.today();
    if (o.validUntil != null && today.isAfter(o.validUntil)) throw new ApiException(409, "This test has expired. Ask the doctor to order it again.");
    if (!allowSameDayRebook && o.scheduledFor != null && today.isBefore(o.scheduledFor)) {
      throw new ApiException(409, "You can join the lab queue from " + o.scheduledFor + ".");
    }
    QueueEntry q = new QueueEntry();
    q.visitId = v.id;
    q.stage = St.LAB;
    q.queueKey = "LAB";
    q.tokenLabel = v.token + "-L";
    q.nextDay = true;
    q.status = St.PAYMENT_DUE;
    q.createdAt = Tm.now();
    entries.save(q);
    queue.enter(q);
    o.status = St.PAID;
    o.queueEntryId = q.id;
    labOrders.save(o);
    notes.add(v.patientId, "Lab token " + q.tokenLabel + " issued. Your test is already paid. You are number " + queue.positionOf(q) + ".");
    return q;
  }

  // ---------- pharmacy ----------

  /** Pharmacy ticks what the patient takes. The bill covers only those medicines. */
  public Payment billMedicines(Long entryId, List<Long> takenIds) {
    QueueEntry e = queue.get(entryId);
    mustBeAtDesk(e, St.PHARMACY, "PHARM");
    Visit v = visitOf(e);
    Consultation c = consultations.findByVisitId(v.id).orElseThrow(() -> new ApiException(409, "No prescription for this token."));
    Payment existing = paymentService.dueOf(v.id, St.PHARMACY);
    int sum = 0;
    int count = 0;
    for (PrescriptionItem i : items.findByConsultationIdOrderById(c.id)) {
      i.taken = takenIds != null && takenIds.contains(i.id);
      items.save(i);
      if (i.taken) {
        sum += i.unitPrice;
        count++;
      }
    }
    if (count == 0) {
      if (existing != null) {
        existing.status = St.VOID;
        paymentService.save(existing);
      }
      return null;
    }
    String label = "Medicines (" + count + " item" + (count > 1 ? "s" : "") + ")";
    Payment p;
    if (existing != null) {
      existing.amount = sum;
      existing.label = label;
      p = paymentService.save(existing);
    } else {
      p = paymentService.create(v, St.PHARMACY, label, sum, e.id);
    }
    notes.add(v.patientId, "Your medicine bill is Rs " + sum + ". Pay in the app or at the pharmacy window.");
    return p;
  }

  public void finishPharmacy(Long entryId) {
    QueueEntry e = queue.get(entryId);
    mustBeAtDesk(e, St.PHARMACY, "PHARM");
    Visit v = visitOf(e);
    Payment due = paymentService.dueOf(v.id, St.PHARMACY);
    if (due != null) throw new ApiException(409, "The medicine bill is not paid yet.");
    queue.finish(e);
    notes.add(v.patientId, "Medicines dispensed.");
    complete(v);
  }
}
