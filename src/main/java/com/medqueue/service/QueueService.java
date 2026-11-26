package com.medqueue.service;

import com.medqueue.config.ApiException;
import com.medqueue.config.St;
import com.medqueue.config.Tm;
import com.medqueue.model.*;
import com.medqueue.repo.*;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Queue engine. A queue is one doctor (key "D" + doctor id), the lab ("LAB") or the pharmacy ("PHARM").
 * Wait = (people ahead / staff) x average service minutes + current delay.
 */
@Service
@Transactional
public class QueueService {

  public static class Pred {
    public int ahead;
    public int staff;
    public int avg;
    public int delay;
    public int minutes;
    public int baseline;
    public List<String> why = new ArrayList<>();
  }

  public static class QInfo {
    public String key;
    public String name;
    public String room;
    public int staff;
    public int avg;
    public int delay;
    public Department dept;
    public Doctor doctor;
  }

  private final QueueEntryRepo entries;
  private final QueueEventRepo events;
  private final PredictionRepo predictions;
  private final DoctorRepo doctors;
  private final DepartmentRepo depts;
  private final DoctorLeaveRepo leaves;
  private final VisitRepo visits;

  public QueueService(QueueEntryRepo entries, QueueEventRepo events, PredictionRepo predictions,
                      DoctorRepo doctors, DepartmentRepo depts, DoctorLeaveRepo leaves, VisitRepo visits) {
    this.entries = entries;
    this.events = events;
    this.predictions = predictions;
    this.doctors = doctors;
    this.depts = depts;
    this.leaves = leaves;
    this.visits = visits;
  }

  public static String doctorKey(Long doctorId) { return "D" + doctorId; }

  // ---------- queue facts ----------

  public QInfo info(String key) {
    QInfo q = new QInfo();
    q.key = key;
    if (key.matches("D\\d+")) {
      Doctor d = doctors.findById(Long.valueOf(key.substring(1)))
          .orElseThrow(() -> new ApiException(404, "Unknown queue"));
      Department dp = depts.findById(d.departmentId).orElseThrow(() -> new ApiException(404, "Unknown department"));
      q.doctor = d;
      q.dept = dp;
      q.name = d.name;
      q.room = d.room;
      q.staff = 1;
    } else {
      Department dp = depts.findByCode(key).orElseThrow(() -> new ApiException(404, "Unknown queue"));
      q.dept = dp;
      q.name = dp.name;
      q.room = dp.room;
      q.staff = Math.max(1, dp.staffAvailable);
    }
    q.avg = Math.max(1, q.dept.avgServiceMinutes);
    q.delay = Math.max(0, q.dept.currentDelayMinutes);
    return q;
  }

  public List<QueueEntry> waiting(String key) {
    return entries.waiting(key, St.WAITING, Tm.startOfToday());
  }

  public List<QueueEntry> serving(String key) {
    return entries.inStates(key, List.of(St.CALLED, St.IN_SERVICE), Tm.startOfToday());
  }

  public Pred predictFor(String key, int ahead) {
    QInfo q = info(key);
    Pred p = new Pred();
    p.ahead = ahead;
    p.staff = q.staff;
    p.avg = q.avg;
    p.delay = q.delay;
    p.minutes = (int) Math.round((double) ahead / q.staff * q.avg + q.delay);
    p.baseline = ahead * q.avg; // naive comparison: ignores staffing and delays
    if (q.doctor == null && q.dept.staffAvailable < q.dept.staffNormal) {
      p.why.add(q.dept.staffAvailable + " of " + q.dept.staffNormal + " staff on duty");
    }
    if (q.delay > 0) p.why.add("running " + q.delay + " min behind schedule");
    if (p.why.isEmpty()) p.why.add("normal flow, no known delays");
    return p;
  }

  public int positionOf(QueueEntry e) {
    List<QueueEntry> w = waiting(e.queueKey);
    for (int i = 0; i < w.size(); i++) {
      if (w.get(i).id.equals(e.id)) return i + 1;
    }
    return 0;
  }

  /** Prediction for an entry that is waiting now. */
  public Pred forEntry(QueueEntry e) {
    int pos = positionOf(e);
    int ahead = Math.max(0, pos - 1) + serving(e.queueKey).size();
    return predictFor(e.queueKey, ahead);
  }

  public int minutesForNewArrival(String key) {
    return predictFor(key, waiting(key).size() + serving(key).size()).minutes;
  }

  /** Every queue of the hospital: each active doctor, the lab and the pharmacy. */
  public List<String> allKeys() {
    List<String> keys = new ArrayList<>();
    for (Doctor d : doctors.findAllByOrderById()) {
      if (d.active) keys.add(doctorKey(d.id));
    }
    keys.add("LAB");
    keys.add("PHARM");
    return keys;
  }

  // ---------- doctors: leave, daily limit ----------

  public boolean onLeave(Doctor d) {
    return leaves.existsByDoctorIdAndLeaveDate(d.id, Tm.today());
  }

  public int issued(Doctor d) {
    return (int) visits.countByDoctorIdAndVisitDateAndStatusNotIn(d.id, Tm.today(), List.of(St.CANCELLED, St.EXPIRED));
  }

  public boolean isFull(Doctor d) {
    return issued(d) >= d.maxPerDay;
  }

  public boolean available(Doctor d) {
    return d.active && !onLeave(d) && !isFull(d);
  }

  /** "Any available doctor": the available doctor of the department with the shortest wait. */
  public Doctor bestDoctor(Long departmentId, Long excludeDoctorId) {
    Doctor best = null;
    int bestMin = Integer.MAX_VALUE;
    for (Doctor d : doctors.findByDepartmentIdAndActiveTrueOrderById(departmentId)) {
      if (excludeDoctorId != null && excludeDoctorId.equals(d.id)) continue;
      if (!available(d)) continue;
      int m = minutesForNewArrival(doctorKey(d.id));
      if (m < bestMin) {
        bestMin = m;
        best = d;
      }
    }
    return best;
  }

  // ---------- state changes ----------

  public void event(QueueEntry e, String type, String note) {
    QueueEvent ev = new QueueEvent();
    ev.queueEntryId = e.id;
    ev.type = type;
    ev.note = note;
    ev.createdAt = Tm.now();
    events.save(ev);
  }

  /** Puts a paid entry into the live queue and records the wait shown to the patient. */
  public QueueEntry enter(QueueEntry e) {
    int ahead = waiting(e.queueKey).size() + serving(e.queueKey).size();
    Pred p = predictFor(e.queueKey, ahead);
    e.status = St.WAITING;
    e.enteredAt = Tm.now();
    entries.save(e);
    Prediction pr = new Prediction();
    pr.queueEntryId = e.id;
    pr.predictedMinutes = p.minutes;
    pr.baselineMinutes = p.baseline;
    pr.factors = String.join("; ", p.why);
    pr.createdAt = Tm.now();
    predictions.save(pr);
    event(e, St.WAITING, "predicted " + p.minutes + " min");
    return e;
  }

  public QueueEntry get(Long id) {
    return entries.findById(id).orElseThrow(() -> new ApiException(404, "Queue entry not found"));
  }

  public QueueEntry callNext(String key) {
    QInfo q = info(key);
    if (serving(key).size() >= q.staff) {
      throw new ApiException(409, "Finish the patient who is being served first.");
    }
    List<QueueEntry> w = waiting(key);
    if (w.isEmpty()) throw new ApiException(409, "No one is waiting.");
    QueueEntry e = w.get(0);
    LocalDateTime now = Tm.now();
    e.status = St.CALLED;
    e.calledAt = now;
    entries.save(e);
    int actual = (int) Duration.between(e.enteredAt == null ? now : e.enteredAt, now).toMinutes();
    predictions.findByQueueEntryId(e.id).ifPresent(p -> {
      if (p.actualMinutes == null) {
        p.actualMinutes = actual;
        predictions.save(p);
      }
    });
    event(e, St.CALLED, null);
    return e;
  }

  public QueueEntry start(Long id) {
    QueueEntry e = get(id);
    if (!St.CALLED.equals(e.status)) throw new ApiException(409, "Call the patient first.");
    e.status = St.IN_SERVICE;
    e.startedAt = Tm.now();
    entries.save(e);
    event(e, St.IN_SERVICE, null);
    return e;
  }

  public QueueEntry skip(Long id) {
    QueueEntry e = get(id);
    if (!St.CALLED.equals(e.status) && !St.IN_SERVICE.equals(e.status)) {
      throw new ApiException(409, "Only a called patient can be skipped.");
    }
    e.status = St.SKIPPED;
    entries.save(e);
    event(e, St.SKIPPED, "patient absent");
    return e;
  }

  public QueueEntry requeue(Long id) {
    QueueEntry e = get(id);
    if (!St.SKIPPED.equals(e.status)) throw new ApiException(409, "Only a skipped token can be put back.");
    e.status = St.WAITING;
    e.enteredAt = Tm.now();
    entries.save(e);
    event(e, St.WAITING, "staff re-queued");
    return e;
  }

  public QueueEntry finish(QueueEntry e) {
    e.status = St.STAGE_DONE;
    e.doneAt = Tm.now();
    entries.save(e);
    event(e, St.STAGE_DONE, null);
    return e;
  }

  /** Moves an entry to another doctor's queue. The token and the place in line are kept. */
  public void shift(QueueEntry e, Doctor target) {
    String from = e.queueKey;
    e.queueKey = doctorKey(target.id);
    entries.save(e);
    event(e, "SHIFTED", from + " to " + e.queueKey);
  }
}
