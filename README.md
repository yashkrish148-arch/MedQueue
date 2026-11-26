# MedQueue: multi-department OPD queue system

Spring Boot 3.3 + Spring Data JPA + MySQL, with a plain HTML/CSS/JS front end served by the same app.
Roles: Patient (OTP login, family profiles), Reception, Doctor, Lab, Pharmacy, Admin.

## 1. What to install
- JDK 17 or newer (`java -version`)
- Maven 3.9+ (`mvn -version`)
- MySQL 8 (optional: use the H2 quick start below to skip it)

## 2. Quick start (no MySQL, data kept in ./data)
```
mvn spring-boot:run -Dspring-boot.run.profiles=h2
```
Open http://localhost:8080

## 3. Run with MySQL
```
mysql -u root -p -e "CREATE DATABASE medqueue CHARACTER SET utf8mb4;"
```
Then set your credentials (defaults are in `application.properties`):
```
# Linux / Mac
export DB_URL="jdbc:mysql://localhost:3306/medqueue?useSSL=false&serverTimezone=Asia/Kolkata&allowPublicKeyRetrieval=true"
export DB_USER=root
export DB_PASS=yourpassword
mvn spring-boot:run
```
On Windows PowerShell use `$env:DB_USER="root"` and so on. Tables and sample data are created on first start.

## 4. Sample logins
| Who | Login | Password |
|---|---|---|
| Reception | reception | demo123 |
| Doctors | dr.iyer, dr.rao, dr.mehta, dr.nair, dr.kulkarni, dr.joshi | demo123 |
| Lab | lab | demo123 |
| Pharmacy | pharmacy | demo123 |
| Admin | admin | admin123 |
| Patient | any 10-digit mobile: choose "Create an account" | OTP shown on screen in dev mode |

Staff lock for 5 minutes after 5 wrong passwords.

## 5. Hospital screens (tokens only)
`/screen.html?key=D1` (doctor 1), `D2` ... , `LAB`, `PHARM`. Admin > Screens has links.

## 6. A demo walk-through
1. Patient: create account, Book, pick a department and doctor, pay the fee. Your position shows on My visit.
2. Doctor (another browser or private window): Call next patient, Patient has entered, add medicines and tests, Finish.
3. Patient: choose lab tests, pay. Lab: call, collect, publish report. Pharmacy: create bill, patient pays (or desk records cash), dispense.
4. Admin: change staff, delay or a doctor's leave and watch waiting patients move.

## 7. Settings (application.properties)
`JWT_SECRET` (set your own in production), `medqueue.otp.dev-echo` (set false when an SMS provider is connected; implement `SmsSender`), payment timeout, lab validity days, daily limits.

## 8. Known limitations (be honest in your viva)
- Payment gateway is simulated: "Pay with UPI" marks the payment paid. Plug in Razorpay or similar in `PatientController` / `PaymentService.settle`.
- OTPs are kept in memory (single server only). SMS is logged to the console.
- Appointment time slots are a guide; the queue order is by payment time.
- Token numbers are generated in a synchronized method backed by a unique (token, date) constraint.

## 9. Troubleshooting
- `Access denied for user`: check DB_USER / DB_PASS.
- `Unknown database 'medqueue'`: run the CREATE DATABASE step.
- Port 8080 busy: add `-Dspring-boot.run.arguments=--server.port=8081`.
- Build errors: paste the full message to your assistant; this code was written without being compiled in the authoring sandbox, so small fixes may be needed.
