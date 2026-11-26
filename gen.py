# Generates model + repository sources (boilerplate) from one compact spec.
import os
M='src/main/java/com/medqueue/model/'; R='src/main/java/com/medqueue/repo/'
ID="  @Id @GeneratedValue(strategy = GenerationType.IDENTITY)\n  public Long id;\n"
E=[
('Account','account','',['@Column(unique = true, length = 15) public String mobile;','public LocalDateTime createdAt;'],
 'Optional<Account> findByMobile(String mobile);'),
('Patient','patient','',['public Long accountId;','@Column(length = 80) public String name;','public Integer age;','@Column(length = 30) public String relation;'],
 'List<Patient> findByAccountIdOrderById(Long accountId);'),
('Department','department','',['@Column(length = 80) public String name;','@Column(unique = true, length = 20) public String code;','@Column(length = 20) public String type;','public int defaultFee;','public int avgServiceMinutes;','public int staffAvailable;','public int staffNormal;','public int currentDelayMinutes;','@Column(length = 60) public String room;'],
 'Optional<Department> findByCode(String code);\n  List<Department> findByTypeOrderById(String type);'),
('Doctor','doctor','',['public Long departmentId;','@Column(length = 80) public String name;','@Column(length = 80) public String specialization;','public int consultationFee;','public int maxPerDay;','@Column(length = 5) public String opdStart;','@Column(length = 5) public String opdEnd;','public boolean active = true;','@Column(length = 60) public String room;'],
 'List<Doctor> findByDepartmentIdAndActiveTrueOrderById(Long departmentId);\n  List<Doctor> findByDepartmentIdOrderById(Long departmentId);\n  List<Doctor> findAllByOrderById();'),
('DoctorLeave','doctor_leave','',['public Long doctorId;','public LocalDate leaveDate;','public LocalDateTime createdAt;'],
 'List<DoctorLeave> findByDoctorIdAndLeaveDate(Long doctorId, LocalDate leaveDate);\n  boolean existsByDoctorIdAndLeaveDate(Long doctorId, LocalDate leaveDate);'),
('StaffUser','staff_user','',['@Column(unique = true, length = 40) public String loginId;','@Column(length = 100) public String passwordHash;','@Column(length = 80) public String name;','@Column(length = 20) public String role;','public Long doctorId;','public boolean active = true;'],
 'Optional<StaffUser> findByLoginId(String loginId);'),
('Visit','visit',', uniqueConstraints = @UniqueConstraint(columnNames = {"token", "visit_date"})',
 ['@Column(name = "token", length = 20) public String token;','@Column(name = "visit_date") public LocalDate visitDate;','public Long patientId;','public Long accountId;','public Long departmentId;','public Long doctorId;','@Column(length = 20) public String bookingType;','@Column(length = 5) public String slotTime;','@Column(length = 20) public String status;','@Column(length = 20) public String presence;','public LocalDateTime createdAt;','public LocalDateTime completedAt;'],
 'List<Visit> findByPatientIdOrderByIdDesc(Long patientId);\n  List<Visit> findByPatientIdAndStatusIn(Long patientId, Collection<String> statuses);\n  List<Visit> findByDoctorIdAndVisitDateAndStatusIn(Long doctorId, LocalDate visitDate, Collection<String> statuses);\n  List<Visit> findByVisitDate(LocalDate visitDate);\n  List<Visit> findByStatusAndCreatedAtBefore(String status, LocalDateTime before);\n  long countByVisitDate(LocalDate visitDate);\n  long countByDoctorIdAndVisitDateAndStatusNotIn(Long doctorId, LocalDate visitDate, Collection<String> statuses);'),
('QueueEntry','queue_entry','',['public Long visitId;','@Column(length = 20) public String stage;','@Column(length = 20) public String queueKey;','@Column(length = 30) public String tokenLabel;','@Column(length = 20) public String status;','public boolean nextDay;','public LocalDateTime createdAt;','public LocalDateTime enteredAt;','public LocalDateTime calledAt;','public LocalDateTime startedAt;','public LocalDateTime doneAt;'],
 'List<QueueEntry> findByVisitIdOrderById(Long visitId);\n  @Query("select q from QueueEntry q where q.queueKey = :k and q.status = :s and q.createdAt >= :t order by q.enteredAt, q.id")\n  List<QueueEntry> waiting(@Param("k") String k, @Param("s") String s, @Param("t") LocalDateTime t);\n  @Query("select q from QueueEntry q where q.queueKey = :k and q.status in (:s) and q.createdAt >= :t order by q.id")\n  List<QueueEntry> inStates(@Param("k") String k, @Param("s") Collection<String> s, @Param("t") LocalDateTime t);\n  @Query("select q from QueueEntry q where q.status in (:s)")\n  List<QueueEntry> withStatus(@Param("s") Collection<String> s);\n  @Query("select count(q) from QueueEntry q where q.createdAt >= :t and q.stage = :stage")\n  long countSince(@Param("t") LocalDateTime t, @Param("stage") String stage);'),
('QueueEvent','queue_event','',['public Long queueEntryId;','@Column(length = 30) public String type;','@Column(length = 300) public String note;','public LocalDateTime createdAt;'],''),
('Prediction','prediction','',['public Long queueEntryId;','public int predictedMinutes;','public int baselineMinutes;','public Integer actualMinutes;','@Column(length = 500) public String factors;','public LocalDateTime createdAt;'],
 'Optional<Prediction> findByQueueEntryId(Long queueEntryId);\n  List<Prediction> findTop200ByActualMinutesNotNullOrderByIdDesc();'),
('Payment','payment','',['public Long visitId;','public Long queueEntryId;','@Column(length = 20) public String stage;','@Column(length = 120) public String label;','public int amount;','@Column(length = 10) public String method;','@Column(length = 10) public String channel;','@Column(length = 10) public String status;','@Column(length = 30) public String receiptNo;','public LocalDateTime paidAt;','public Long recordedBy;','public LocalDateTime createdAt;'],
 'List<Payment> findByVisitIdOrderById(Long visitId);\n  List<Payment> findByStatus(String status);'),
('LabTest','lab_test','',['@Column(length = 80) public String name;','@Column(length = 30) public String sampleType;','public int fastingHours;','public boolean waterAllowed = true;','public int price;','@Column(length = 500) public String instructions;','public boolean active = true;'],
 'List<LabTest> findAllByOrderByName();'),
('LabOrder','lab_order','',['public Long visitId;','public Long labTestId;','public Long paymentId;','public Long queueEntryId;','@Column(length = 20) public String status;','public boolean selected = true;','@Column(length = 1000) public String prepRules;','public LocalDate scheduledFor;','public LocalDate validUntil;','public LocalDateTime createdAt;'],
 'List<LabOrder> findByVisitIdOrderById(Long visitId);\n  List<LabOrder> findByQueueEntryId(Long queueEntryId);\n  List<LabOrder> findByStatus(String status);'),
('Report','report','',['public Long labOrderId;','@Column(length = 4000) public String resultText;','public Long publishedBy;','public LocalDateTime publishedAt;'],
 'Optional<Report> findByLabOrderId(Long labOrderId);'),
('Medicine','medicine','',['@Column(length = 100) public String name;','public int price;'],
 'Optional<Medicine> findByNameIgnoreCase(String name);\n  List<Medicine> findAllByOrderByName();'),
('Consultation','consultation','',['public Long visitId;','public Long doctorId;','@Column(length = 2000) public String advice;','@Column(length = 40) public String followUp;','public LocalDateTime consultedAt;'],
 'Optional<Consultation> findByVisitId(Long visitId);'),
('PrescriptionItem','prescription_item','',['public Long consultationId;','@Column(length = 100) public String medicineName;','@Column(length = 60) public String dose;','@Column(length = 80) public String frequency;','@Column(length = 10) public String days;','public int unitPrice;','public boolean taken = true;'],
 'List<PrescriptionItem> findByConsultationIdOrderById(Long consultationId);'),
('UploadedFile','uploaded_file','',['public Long patientId;','@Column(length = 200) public String fileName;','@Column(length = 80) public String storedName;','@Column(length = 100) public String contentType;','public long sizeBytes;','public LocalDateTime uploadedAt;'],
 'List<UploadedFile> findByPatientIdOrderByIdDesc(Long patientId);'),
('Notification','notification','',['public Long patientId;','@Column(length = 500) public String message;','public LocalDateTime createdAt;'],
 'List<Notification> findTop30ByPatientIdOrderByIdDesc(Long patientId);'),
]
for name,table,extra,fields,repo in E:
    body="package com.medqueue.model;\n\nimport jakarta.persistence.*;\nimport java.time.*;\n\n@Entity\n@Table(name = \"%s\"%s)\npublic class %s {\n%s"%(table,extra,name,ID)
    for f in fields: body+="  "+f+"\n"
    body+="}\n"
    open(M+name+'.java','w').write(body)
    r="package com.medqueue.repo;\n\nimport com.medqueue.model.*;\nimport org.springframework.data.jpa.repository.*;\nimport org.springframework.data.repository.query.Param;\nimport java.time.*;\nimport java.util.*;\n\npublic interface %sRepo extends JpaRepository<%s, Long> {\n  %s\n}\n"%(name,name,repo)
    open(R+name+'Repo.java','w').write(r)
print(len(E),'entities')
