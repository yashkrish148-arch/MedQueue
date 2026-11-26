package com.medqueue.web;

import com.medqueue.config.*;
import com.medqueue.model.*;
import com.medqueue.repo.*;
import com.medqueue.service.*;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/** Everything a logged-in patient account can do. Every call checks that the profile or visit belongs to the account. */
@RestController
@RequestMapping("/api/p")
public class PatientController {
  public record NewPatient(String name, Integer age, String relation) {}
  public record BookReq(Long patientId, Long departmentId, Long doctorId, String slot) {}
  public record PayReq(String method) {}
  public record PresenceReq(String presence) {}
  public record SelectReq(List<Long> orderIds) {}

  private final AccountRepo accounts;
  private final PatientRepo patients;
  private final DepartmentRepo depts;
  private final DoctorRepo doctors;
  private final NotificationRepo notifications;
  private final UploadedFileRepo uploads;
  private final VisitRepo visits;
  private final VisitService visitService;
  private final PaymentService paymentService;
  private final ClinicalService clinical;
  private final QueueService queue;
  private final AdminService admin;
  private final Path uploadDir;

  public PatientController(AccountRepo accounts, PatientRepo patients, DepartmentRepo depts, DoctorRepo doctors,
                           NotificationRepo notifications, UploadedFileRepo uploads, VisitRepo visits,
                           VisitService visitService, PaymentService paymentService, ClinicalService clinical,
                           QueueService queue, AdminService admin,
                           @Value("${medqueue.upload-dir:./uploads}") String uploadDir) {
    this.accounts = accounts;
    this.patients = patients;
    this.depts = depts;
    this.doctors = doctors;
    this.notifications = notifications;
    this.uploads = uploads;
    this.visits = visits;
    this.visitService = visitService;
    this.paymentService = paymentService;
    this.clinical = clinical;
    this.queue = queue;
    this.admin = admin;
    this.uploadDir = Paths.get(uploadDir);
  }

  // ---------- account and family profiles ----------

  @GetMapping("/me")
  public Map<String, Object> me(@AuthenticationPrincipal AuthUser u) {
    Account a = accounts.findById(u.accountId()).orElseThrow(() -> new ApiException(404, "Account not found"));
    return Json.m("account", Json.m("id", a.id, "mobile", a.mobile), "patients", patients.findByAccountIdOrderById(a.id));
  }

  @PostMapping("/patients")
  public Patient addPatient(@AuthenticationPrincipal AuthUser u, @RequestBody NewPatient r) {
    if (r.name() == null || r.name().isBlank()) throw new ApiException(400, "Enter the full name.");
    if (patients.findByAccountIdOrderById(u.accountId()).size() >= 10) throw new ApiException(409, "An account can hold up to 10 profiles.");
    Patient p = new Patient();
    p.accountId = u.accountId();
    p.name = r.name().trim();
    p.age = r.age();
    p.relation = r.relation() == null || r.relation().isBlank() ? "Other" : r.relation().trim();
    return patients.save(p);
  }

  // ---------- booking ----------

  @GetMapping("/catalog")
  public List<Object> catalog() {
    List<Object> out = new ArrayList<>();
    for (Department dp : depts.findByTypeOrderById("CLINIC")) {
      List<Object> docs = new ArrayList<>();
      for (Doctor d : doctors.findByDepartmentIdAndActiveTrueOrderById(dp.id)) docs.add(admin.doctorRow(d));
      Doctor best = queue.bestDoctor(dp.id, null);
      out.add(Json.m("id", dp.id, "name", dp.name, "fee", dp.defaultFee, "doctors", docs,
          "fastest", best == null ? null : Json.m("id", best.id, "name", best.name, "room", best.room,
              "minutes", queue.minutesForNewArrival(QueueService.doctorKey(best.id)))));
    }
    return out;
  }

  @GetMapping("/slots")
  public List<String> slots(@RequestParam Long doctorId) {
    Doctor d = doctors.findById(doctorId).orElseThrow(() -> new ApiException(404, "Doctor not found"));
    return visitService.freeSlots(d);
  }

  @PostMapping("/visits")
  public Map<String, Object> book(@AuthenticationPrincipal AuthUser u, @RequestBody BookReq r) {
    if (r.patientId() == null || r.departmentId() == null) throw new ApiException(400, "Choose a profile and a department.");
    Patient p = visitService.patientOwned(r.patientId(), u.accountId());
    Visit v = visitService.book(p, r.departmentId(), r.doctorId(), r.slot(), "APPOINTMENT");
    return visitService.detail(v);
  }

  @GetMapping("/visits")
  public List<Object> list(@AuthenticationPrincipal AuthUser u, @RequestParam Long patientId) {
    visitService.patientOwned(patientId, u.accountId());
    List<Object> out = new ArrayList<>();
    for (Visit v : visits.findByPatientIdOrderByIdDesc(patientId)) out.add(visitService.summary(v));
    return out;
  }

  @GetMapping("/visits/{id}")
  public Map<String, Object> detail(@AuthenticationPrincipal AuthUser u, @PathVariable Long id) {
    return visitService.detail(visitService.getOwned(id, u.accountId()));
  }

  @PostMapping("/visits/{id}/cancel")
  public Map<String, Object> cancel(@AuthenticationPrincipal AuthUser u, @PathVariable Long id) {
    Visit v = visitService.getOwned(id, u.accountId());
    String msg = visitService.cancel(v);
    return Json.m("message", msg);
  }

  @PostMapping("/visits/{id}/presence")
  public Map<String, Object> presence(@AuthenticationPrincipal AuthUser u, @PathVariable Long id, @RequestBody PresenceReq r) {
    Visit v = visitService.getOwned(id, u.accountId());
    visitService.setPresence(v, r.presence());
    return Json.m("presence", v.presence);
  }

  // ---------- payments and lab choices ----------

  @PostMapping("/payments/{id}/pay")
  public Map<String, Object> pay(@AuthenticationPrincipal AuthUser u, @PathVariable Long id, @RequestBody PayReq r) {
    Payment p = paymentService.get(id);
    visitService.getOwned(p.visitId, u.accountId());
    // In production this is where the payment gateway (for example Razorpay) confirms the payment first.
    Payment done = paymentService.settle(id, r.method() == null ? "UPI" : r.method(), St.APP, null);
    return Json.m("receiptNo", done.receiptNo, "amount", done.amount);
  }

  @PostMapping("/visits/{id}/lab-select")
  public Map<String, Object> labSelect(@AuthenticationPrincipal AuthUser u, @PathVariable Long id, @RequestBody SelectReq r) {
    Visit v = visitService.getOwned(id, u.accountId());
    int amount = clinical.selectLabTests(v, r.orderIds());
    return Json.m("amount", amount);
  }

  @PostMapping("/visits/{id}/lab-skip")
  public Map<String, Object> labSkip(@AuthenticationPrincipal AuthUser u, @PathVariable Long id) {
    clinical.skipLab(visitService.getOwned(id, u.accountId()));
    return Json.m("ok", true);
  }

  @PostMapping("/lab-orders/{id}/rebook")
  public Map<String, Object> rebook(@AuthenticationPrincipal AuthUser u, @PathVariable Long id) {
    QueueEntry q = clinical.rebookDeferred(id, u.accountId());
    return Json.m("token", q.tokenLabel);
  }

  // ---------- updates, uploads ----------

  @GetMapping("/notifications")
  public List<Notification> notifications(@AuthenticationPrincipal AuthUser u, @RequestParam Long patientId) {
    visitService.patientOwned(patientId, u.accountId());
    return notifications.findTop30ByPatientIdOrderByIdDesc(patientId);
  }

  @GetMapping("/patients/{pid}/uploads")
  public List<UploadedFile> listUploads(@AuthenticationPrincipal AuthUser u, @PathVariable Long pid) {
    visitService.patientOwned(pid, u.accountId());
    return uploads.findByPatientIdOrderByIdDesc(pid);
  }

  @PostMapping("/patients/{pid}/uploads")
  public UploadedFile upload(@AuthenticationPrincipal AuthUser u, @PathVariable Long pid,
                             @RequestParam("file") MultipartFile file) throws IOException {
    visitService.patientOwned(pid, u.accountId());
    String type = file.getContentType() == null ? "" : file.getContentType();
    String ext;
    if (type.equals("application/pdf")) ext = ".pdf";
    else if (type.equals("image/jpeg")) ext = ".jpg";
    else if (type.equals("image/png")) ext = ".png";
    else throw new ApiException(400, "Upload a PDF, JPG or PNG file.");
    if (file.isEmpty() || file.getSize() > 5L * 1024 * 1024) throw new ApiException(400, "The file must be under 5 MB.");
    Files.createDirectories(uploadDir);
    String stored = UUID.randomUUID() + ext;
    Files.write(uploadDir.resolve(stored), file.getBytes());
    UploadedFile f = new UploadedFile();
    f.patientId = pid;
    String original = file.getOriginalFilename() == null ? "file" + ext : file.getOriginalFilename();
    f.fileName = original.length() > 190 ? original.substring(original.length() - 190) : original;
    f.storedName = stored;
    f.contentType = type;
    f.sizeBytes = file.getSize();
    f.uploadedAt = Tm.now();
    return uploads.save(f);
  }

  @GetMapping("/uploads/{id}/file")
  public ResponseEntity<ByteArrayResource> download(@AuthenticationPrincipal AuthUser u, @PathVariable Long id) throws IOException {
    UploadedFile f = uploads.findById(id).orElseThrow(() -> new ApiException(404, "File not found"));
    visitService.patientOwned(f.patientId, u.accountId());
    byte[] bytes = Files.readAllBytes(uploadDir.resolve(f.storedName));
    return ResponseEntity.ok()
        .contentType(MediaType.parseMediaType(f.contentType))
        .header(HttpHeaders.CONTENT_DISPOSITION, "inline")
        .body(new ByteArrayResource(bytes));
  }
}
