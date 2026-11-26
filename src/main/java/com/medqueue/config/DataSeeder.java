package com.medqueue.config;

import com.medqueue.model.*;
import com.medqueue.repo.*;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** Fills an empty database with sample departments, doctors, staff logins, lab tests and medicines. */
@Component
public class DataSeeder implements CommandLineRunner {
  private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

  private final DepartmentRepo depts;
  private final DoctorRepo doctors;
  private final StaffUserRepo staff;
  private final LabTestRepo labTests;
  private final MedicineRepo medicines;
  private final PasswordEncoder encoder;
  private final String staffPassword;
  private final String adminPassword;

  public DataSeeder(DepartmentRepo depts, DoctorRepo doctors, StaffUserRepo staff, LabTestRepo labTests,
                    MedicineRepo medicines, PasswordEncoder encoder,
                    @Value("${medqueue.seed.staff-password:demo123}") String staffPassword,
                    @Value("${medqueue.seed.admin-password:admin123}") String adminPassword) {
    this.depts = depts;
    this.doctors = doctors;
    this.staff = staff;
    this.labTests = labTests;
    this.medicines = medicines;
    this.encoder = encoder;
    this.staffPassword = staffPassword;
    this.adminPassword = adminPassword;
  }

  @Override
  public void run(String... args) {
    if (depts.count() > 0) return;
    Department gen = dept("General Medicine", "GEN", "CLINIC", 300, 6, 1, 3, "OPD Block A");
    Department card = dept("Cardiology", "CARD", "CLINIC", 600, 10, 1, 5, "OPD Block B");
    Department ortho = dept("Orthopaedics", "ORTHO", "CLINIC", 500, 8, 1, 0, "OPD Block C");
    dept("Laboratory", "LAB", "LAB", 0, 4, 2, 0, "Lab counter 2");
    dept("Pharmacy", "PHARM", "PHARMACY", 0, 3, 2, 0, "Pharmacy window");

    Doctor d1 = doctor(gen, "Dr. Meera Iyer", "Physician", 300, 24, "Room 3");
    Doctor d2 = doctor(gen, "Dr. Sandeep Rao", "Physician", 300, 18, "Room 4");
    Doctor d3 = doctor(card, "Dr. Anil Mehta", "Cardiologist", 600, 20, "Room 7");
    Doctor d4 = doctor(card, "Dr. Kavya Nair", "Cardiologist", 600, 16, "Room 8");
    Doctor d5 = doctor(ortho, "Dr. Neha Kulkarni", "Orthopaedic surgeon", 500, 16, "Room 5");
    Doctor d6 = doctor(ortho, "Dr. Rahul Joshi", "Orthopaedic surgeon", 500, 12, "Room 6");

    user("reception", "Anita Sharma", St.RECEPTION, null, staffPassword);
    user("dr.iyer", d1.name, St.DOCTOR_ROLE, d1.id, staffPassword);
    user("dr.rao", d2.name, St.DOCTOR_ROLE, d2.id, staffPassword);
    user("dr.mehta", d3.name, St.DOCTOR_ROLE, d3.id, staffPassword);
    user("dr.nair", d4.name, St.DOCTOR_ROLE, d4.id, staffPassword);
    user("dr.kulkarni", d5.name, St.DOCTOR_ROLE, d5.id, staffPassword);
    user("dr.joshi", d6.name, St.DOCTOR_ROLE, d6.id, staffPassword);
    user("lab", "Ravi Menon", St.LAB_ROLE, null, staffPassword);
    user("pharmacy", "Sunita Rao", St.PHARMACY_ROLE, null, staffPassword);
    user("admin", "Administrator", St.ADMIN, null, adminPassword);

    test("Fasting Blood Sugar", "Blood", 8, true, 90, "Take morning medicines only if your doctor says so.");
    test("Lipid Profile", "Blood", 9, true, 450, "Avoid alcohol the day before.");
    test("Complete Blood Count", "Blood", 0, true, 300, "");
    test("Thyroid (TSH)", "Blood", 0, true, 350, "");
    test("Ultrasound Abdomen", "Imaging", 6, false, 900, "Come with a full bladder: drink water 1 hour before, then do not pass urine.");
    test("Urine Routine", "Urine", 0, true, 80, "Give the first morning sample in the sterile container from the lab.");

    String[][] meds = {{"Paracetamol 650 mg", "20"}, {"Pantoprazole 40 mg", "45"}, {"Amoxicillin 500 mg", "60"},
        {"Cetirizine 10 mg", "15"}, {"Metformin 500 mg", "35"}, {"Atorvastatin 10 mg", "55"}, {"Amlodipine 5 mg", "30"},
        {"Aspirin 75 mg", "10"}, {"Diclofenac 50 mg", "25"}, {"Vitamin D3 60000 IU", "70"}, {"ORS sachet", "20"}, {"Azithromycin 500 mg", "90"}};
    for (String[] m : meds) {
      Medicine x = new Medicine();
      x.name = m[0];
      x.price = Integer.parseInt(m[1]);
      medicines.save(x);
    }
    log.info("Sample data created. Staff logins: reception, dr.iyer, dr.rao, dr.mehta, dr.nair, dr.kulkarni, dr.joshi, lab, pharmacy (password: {}) and admin (password: {}).",
        staffPassword, adminPassword);
  }

  private Department dept(String name, String code, String type, int fee, int avg, int staffCount, int delay, String room) {
    Department d = new Department();
    d.name = name;
    d.code = code;
    d.type = type;
    d.defaultFee = fee;
    d.avgServiceMinutes = avg;
    d.staffAvailable = staffCount;
    d.staffNormal = staffCount;
    d.currentDelayMinutes = delay;
    d.room = room;
    return depts.save(d);
  }

  private Doctor doctor(Department dp, String name, String spec, int fee, int max, String room) {
    Doctor d = new Doctor();
    d.departmentId = dp.id;
    d.name = name;
    d.specialization = spec;
    d.consultationFee = fee;
    d.maxPerDay = max;
    d.opdStart = "10:00";
    d.opdEnd = "14:00";
    d.active = true;
    d.room = room;
    return doctors.save(d);
  }

  private void user(String loginId, String name, String role, Long doctorId, String password) {
    StaffUser u = new StaffUser();
    u.loginId = loginId;
    u.name = name;
    u.role = role;
    u.doctorId = doctorId;
    u.passwordHash = encoder.encode(password);
    staff.save(u);
  }

  private void test(String name, String sample, int fast, boolean water, int price, String note) {
    LabTest t = new LabTest();
    t.name = name;
    t.sampleType = sample;
    t.fastingHours = fast;
    t.waterAllowed = water;
    t.price = price;
    t.instructions = note;
    labTests.save(t);
  }
}
