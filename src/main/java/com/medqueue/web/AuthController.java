package com.medqueue.web;

import com.medqueue.config.*;
import com.medqueue.model.*;
import com.medqueue.repo.*;
import com.medqueue.service.OtpService;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** Patient login by mobile OTP (one number = one account with many profiles) and staff login by ID and password. */
@RestController
@RequestMapping("/api/auth")
public class AuthController {
  public record OtpRequest(String mobile, Boolean register, String name) {}
  public record OtpVerify(String mobile, String code, Boolean register, String name, String age) {}
  public record StaffLogin(String loginId, String password) {}

  private final OtpService otp;
  private final AccountRepo accounts;
  private final PatientRepo patients;
  private final StaffUserRepo staff;
  private final JwtService jwt;
  private final PasswordEncoder encoder;
  private final Map<String, long[]> failedStaff = new ConcurrentHashMap<>(); // loginId -> [count, lockedUntilEpochSecond]

  public AuthController(OtpService otp, AccountRepo accounts, PatientRepo patients, StaffUserRepo staff,
                        JwtService jwt, PasswordEncoder encoder) {
    this.otp = otp;
    this.accounts = accounts;
    this.patients = patients;
    this.staff = staff;
    this.jwt = jwt;
    this.encoder = encoder;
  }

  static String mobileOf(String raw) {
    String d = raw == null ? "" : raw.replaceAll("\\D", "");
    if (d.length() > 10) d = d.substring(d.length() - 10);
    if (d.length() != 10) throw new ApiException(400, "Enter a valid 10-digit mobile number.");
    return d;
  }

  @PostMapping("/otp/request")
  public Map<String, Object> request(@RequestBody OtpRequest r) {
    String mobile = mobileOf(r.mobile());
    boolean exists = accounts.findByMobile(mobile).isPresent();
    boolean register = Boolean.TRUE.equals(r.register());
    if (register && r.name() != null && r.name().isBlank()) throw new ApiException(400, "Enter your full name.");
    if (register && (r.name() == null)) throw new ApiException(400, "Enter your full name.");
    if (register && exists) throw new ApiException(409, "This number is already registered. Sign in instead.");
    if (!register && !exists) throw new ApiException(404, "No account for this number. Create an account first.");
    String devOtp = otp.request(mobile);
    return Json.m("sent", true, "devOtp", devOtp);
  }

  @PostMapping("/otp/verify")
  @Transactional
  public Map<String, Object> verify(@RequestBody OtpVerify r) {
    String mobile = mobileOf(r.mobile());
    boolean register = Boolean.TRUE.equals(r.register());
    otp.verify(mobile, r.code());
    Account a = accounts.findByMobile(mobile).orElse(null);
    if (a == null) {
      if (!register || r.name() == null || r.name().isBlank()) throw new ApiException(404, "No account for this number.");
      a = new Account();
      a.mobile = mobile;
      a.createdAt = Tm.now();
      accounts.save(a);
      Patient p = new Patient();
      p.accountId = a.id;
      p.name = r.name().trim();
      p.relation = "Self";
      try {
        p.age = r.age() == null || r.age().isBlank() ? null : Integer.valueOf(r.age().trim());
      } catch (NumberFormatException e) {
        p.age = null;
      }
      patients.save(p);
    }
    List<Patient> ps = patients.findByAccountIdOrderById(a.id);
    String name = ps.isEmpty() ? mobile : ps.get(0).name;
    String token = jwt.issue(new AuthUser(St.PATIENT, a.id, a.id, null, name));
    return Json.m("token", token, "role", St.PATIENT, "name", name,
        "account", Json.m("id", a.id, "mobile", a.mobile), "patients", new ArrayList<>(ps));
  }

  @PostMapping("/staff/login")
  public Map<String, Object> staffLogin(@RequestBody StaffLogin r) {
    String id = r.loginId() == null ? "" : r.loginId().trim().toLowerCase();
    long[] f = failedStaff.get(id);
    if (f != null && f[1] > Instant.now().getEpochSecond()) {
      throw new ApiException(429, "Too many wrong tries. Wait a few minutes and try again.");
    }
    StaffUser u = staff.findByLoginId(id).orElse(null);
    if (u == null || !u.active || r.password() == null || !encoder.matches(r.password(), u.passwordHash)) {
      long[] x = failedStaff.computeIfAbsent(id, k -> new long[2]);
      x[0]++;
      if (x[0] >= 5) {
        x[0] = 0;
        x[1] = Instant.now().getEpochSecond() + 300;
      }
      throw new ApiException(401, "Wrong staff ID or password.");
    }
    failedStaff.remove(id);
    String token = jwt.issue(new AuthUser(u.role, u.id, null, u.doctorId, u.name));
    return Json.m("token", token, "role", u.role, "name", u.name, "doctorId", u.doctorId);
  }
}
