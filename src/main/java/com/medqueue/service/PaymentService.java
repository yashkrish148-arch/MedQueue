package com.medqueue.service;

import com.medqueue.config.ApiException;
import com.medqueue.config.St;
import com.medqueue.config.Tm;
import com.medqueue.model.*;
import com.medqueue.repo.*;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Every stage is paid when it is used: consultation before the doctor queue, chosen lab tests
 * before the lab queue, medicines taken at the pharmacy. A payment can be made in the app
 * (simulated gateway here) or recorded by desk staff; both give a receipt the patient can see.
 */
@Service
@Transactional
public class PaymentService {
  private final PaymentRepo payments;
  private final VisitRepo visits;
  private final QueueEntryRepo entries;
  private final LabOrderRepo labOrders;
  private final LabTestRepo labTests;
  private final QueueService queue;
  private final NotificationService notes;

  public PaymentService(PaymentRepo payments, VisitRepo visits, QueueEntryRepo entries, LabOrderRepo labOrders,
                        LabTestRepo labTests, QueueService queue, NotificationService notes) {
    this.payments = payments;
    this.visits = visits;
    this.entries = entries;
    this.labOrders = labOrders;
    this.labTests = labTests;
    this.queue = queue;
    this.notes = notes;
  }

  public Payment create(Visit v, String stage, String label, int amount, Long queueEntryId) {
    Payment p = new Payment();
    p.visitId = v.id;
    p.queueEntryId = queueEntryId;
    p.stage = stage;
    p.label = label;
    p.amount = amount;
    p.status = St.DUE;
    p.createdAt = Tm.now();
    return payments.save(p);
  }

  public Payment save(Payment p) {
    return payments.save(p);
  }

  /** Creates the lab bill after the doctor orders tests (amount = all ordered tests, all ticked). */
  public int refreshLabBillOrCreate(Visit v) {
    if (dueOf(v.id, St.LAB) == null) create(v, St.LAB, "Lab tests", 0, null);
    return refreshLabBill(v.id);
  }

  public Payment get(Long id) {
    return payments.findById(id).orElseThrow(() -> new ApiException(404, "Payment not found"));
  }

  public Payment dueOf(Long visitId, String stage) {
    for (Payment p : payments.findByVisitIdOrderById(visitId)) {
      if (stage.equals(p.stage) && St.DUE.equals(p.status)) return p;
    }
    return null;
  }

  /** Price of the lab tests the patient has ticked, and keeps the lab bill in step with it. */
  public int refreshLabBill(Long visitId) {
    int sum = 0;
    for (LabOrder o : labOrders.findByVisitIdOrderById(visitId)) {
      if (St.ORDERED.equals(o.status) && o.selected) sum += price(o.labTestId);
    }
    Payment p = dueOf(visitId, St.LAB);
    if (p != null) {
      p.amount = sum;
      payments.save(p);
    }
    return sum;
  }

  private int price(Long labTestId) {
    return labTests.findById(labTestId).map(t -> t.price).orElse(0);
  }

  /** Marks a payment as paid and moves the token forward. */
  public Payment settle(Long paymentId, String method, String channel, Long staffId) {
    Payment p = get(paymentId);
    if (!St.DUE.equals(p.status)) throw new ApiException(409, "This payment is already " + p.status.toLowerCase() + ".");
    Visit v = visits.findById(p.visitId).orElseThrow(() -> new ApiException(404, "Visit not found"));
    if (St.CANCELLED.equals(v.status) || St.EXPIRED.equals(v.status)) {
      throw new ApiException(409, "This token is no longer active.");
    }
    if (St.LAB.equals(p.stage) && refreshLabBill(v.id) == 0) {
      throw new ApiException(409, "Select at least one lab test first.");
    }
    p = get(paymentId); // reload: refreshLabBill may have changed the amount
    p.status = St.PAID;
    p.method = method == null ? "UPI" : method;
    p.channel = channel;
    p.paidAt = Tm.now();
    p.recordedBy = staffId;
    p.receiptNo = "RC-" + Tm.today().toString().replace("-", "") + "-" + String.format("%04d", p.id);
    payments.save(p);

    if (St.DOCTOR.equals(p.stage)) {
      QueueEntry e = null;
      for (QueueEntry x : entries.findByVisitIdOrderById(v.id)) {
        if (St.DOCTOR.equals(x.stage) && St.PAYMENT_DUE.equals(x.status)) e = x;
      }
      if (e == null) throw new ApiException(409, "This token cannot join the queue any more.");
      queue.enter(e);
      v.status = St.ACTIVE;
      visits.save(v);
      QueueService.Pred pr = queue.forEntry(e);
      notes.add(v.patientId, "Payment of Rs " + p.amount + " received" + (St.DESK.equals(channel) ? " at the desk" : "")
          + ". Receipt " + p.receiptNo + ". You are number " + queue.positionOf(e) + " in line, about " + pr.minutes + " min.");
    } else if (St.LAB.equals(p.stage)) {
      List<LabOrder> chosen = new ArrayList<>();
      for (LabOrder o : labOrders.findByVisitIdOrderById(v.id)) {
        if (!St.ORDERED.equals(o.status)) continue;
        if (o.selected) {
          o.status = St.PAID;
          o.paymentId = p.id;
          chosen.add(o);
        } else {
          o.status = St.SKIPPED_TEST;
        }
        labOrders.save(o);
      }
      QueueEntry q = new QueueEntry();
      q.visitId = v.id;
      q.stage = St.LAB;
      q.queueKey = "LAB";
      q.tokenLabel = v.token;
      q.status = St.PAYMENT_DUE;
      q.createdAt = Tm.now();
      entries.save(q);
      queue.enter(q);
      for (LabOrder o : chosen) {
        o.queueEntryId = q.id;
        labOrders.save(o);
      }
      p.queueEntryId = q.id;
      payments.save(p);
      notes.add(v.patientId, "Lab payment of Rs " + p.amount + " received. You are in the lab queue, number "
          + queue.positionOf(q) + ". Receipt " + p.receiptNo + ".");
    } else {
      notes.add(v.patientId, "Medicine payment of Rs " + p.amount + " received. Receipt " + p.receiptNo + ".");
    }
    return p;
  }

  /** Cancels a visit that has not finished. Paid amounts are marked refunded, unpaid ones void. */
  public String cancelVisit(Visit v) {
    if (St.COMPLETED.equals(v.status) || St.CANCELLED.equals(v.status) || St.EXPIRED.equals(v.status)) {
      throw new ApiException(409, "This visit can no longer be cancelled.");
    }
    String msg = "Visit cancelled.";
    for (QueueEntry e : entries.findByVisitIdOrderById(v.id)) {
      if (!St.STAGE_DONE.equals(e.status) && !St.CANCELLED.equals(e.status)) {
        e.status = St.CANCELLED;
        entries.save(e);
        queue.event(e, St.CANCELLED, null);
      }
    }
    for (Payment p : payments.findByVisitIdOrderById(v.id)) {
      if (St.PAID.equals(p.status) && St.DOCTOR.equals(p.stage)) {
        p.status = St.REFUNDED;
        msg = "Visit cancelled. Rs " + p.amount + " will be refunded to the original payment method.";
        payments.save(p);
      } else if (St.DUE.equals(p.status)) {
        p.status = St.VOID;
        payments.save(p);
      }
    }
    v.status = St.CANCELLED;
    visits.save(v);
    return msg;
  }
}
