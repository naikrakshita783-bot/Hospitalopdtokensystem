package com.hospital.opd;

import jakarta.persistence.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.http.ResponseEntity;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.*;

import java.time.*;
import java.util.*;

@SpringBootApplication
@EnableScheduling
public class OpdApplication {
    public static void main(String[] args) {
        SpringApplication.run(OpdApplication.class, args);
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public UserDetailsService userDetailsService(UserRepository userRepo) {
        return email -> userRepo.findByEmail(email)
            .map(u -> new org.springframework.security.core.userdetails.User(
                u.getEmail(), u.getPassword(), Collections.singletonList(new SimpleGrantedAuthority(u.getRole()))))
            .orElseThrow(() -> new UsernameNotFoundException("User not found"));
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http.csrf(csrf -> csrf.disable())
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/", "/index.html", "/api/signup", "/api/hospital-info").permitAll()
                .requestMatchers("/admin.html", "/api/admin/**").hasRole("ADMIN")
                .requestMatchers("/patient.html", "/api/patient/**").hasRole("PATIENT")
                .anyRequest().authenticated())
            .formLogin(form -> form.loginPage("/index.html").loginProcessingUrl("/api/login")
                .successHandler((req, res, auth) -> {
                    boolean isAdmin = auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
                    res.setStatus(200);
                    res.setContentType("application/json");
                    res.getWriter().write("{\"redirect\": \"" + (isAdmin ? "/admin.html" : "/patient.html") + "\"}");
                })
                .failureHandler((req, res, ex) -> {
                    res.setStatus(401);
                    res.getWriter().write("Invalid credentials");
                }))
            .logout(logout -> logout.logoutUrl("/api/logout").logoutSuccessUrl("/index.html"));
        return http.build();
    }

    @Bean
    CommandLineRunner initAdmin(UserRepository userRepo, HospitalSettingRepository settingRepo, PasswordEncoder encoder,
                                @Value("${hospital.admin.email:admin@hospital.com}") String adminEmail,
                                @Value("${hospital.admin.password:admin123}") String adminPass,
                                @Value("${hospital.name:City OPD Hospital}") String defaultHospName) {
        return args -> {
            if (userRepo.findByEmail(adminEmail).isEmpty()) {
                User admin = new User();
                admin.setFullName("Hospital Administrator");
                admin.setEmail(adminEmail);
                admin.setMobile("0000000000");
                admin.setPassword(encoder.encode(adminPass));
                admin.setRole("ROLE_ADMIN");
                userRepo.save(admin);
            }
            if (settingRepo.findById(1L).isEmpty()) {
                HospitalSetting s = new HospitalSetting();
                s.setId(1L);
                s.setHospitalName(defaultHospName);
                s.setAddress("Main Medical Road");
                s.setContactPhone("+91 9876543210");
                s.setOpdHours("09:00 AM - 08:00 PM");
                settingRepo.save(s);
            }
        };
    }
}

@Entity
@Table(name = "users")
class User {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String fullName;
    @Column(unique = true, nullable = false)
    private String email;
    private String mobile;
    @Column(nullable = false)
    private String password;
    private String role;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getMobile() { return mobile; }
    public void setMobile(String mobile) { this.mobile = mobile; }
    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }
    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }
}

@Entity
@Table(name = "doctors")
class Doctor {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String name;
    private String specialization;
    private String timings;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getSpecialization() { return specialization; }
    public void setSpecialization(String specialization) { this.specialization = specialization; }
    public String getTimings() { return timings; }
    public void setTimings(String timings) { this.timings = timings; }
}

@Entity
@Table(name = "hospital_settings")
class HospitalSetting {
    @Id
    private Long id = 1L;
    private String hospitalName;
    private String address;
    private String contactPhone;
    private String opdHours;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getHospitalName() { return hospitalName; }
    public void setHospitalName(String hospitalName) { this.hospitalName = hospitalName; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public String getContactPhone() { return contactPhone; }
    public void setContactPhone(String contactPhone) { this.contactPhone = contactPhone; }
    public String getOpdHours() { return opdHours; }
    public void setOpdHours(String opdHours) { this.opdHours = opdHours; }
}

@Entity
@Table(name = "appointment_tokens")
class AppointmentToken {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private int tokenNumber;
    private LocalDate appointmentDate;
    private LocalTime appointmentTime;
    private boolean reminderSent = false;

    @ManyToOne @JoinColumn(name = "user_id", nullable = false)
    private User patient;

    @ManyToOne @JoinColumn(name = "doctor_id", nullable = false)
    private Doctor doctor;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public int getTokenNumber() { return tokenNumber; }
    public void setTokenNumber(int tokenNumber) { this.tokenNumber = tokenNumber; }
    public LocalDate getAppointmentDate() { return appointmentDate; }
    public void setAppointmentDate(LocalDate appointmentDate) { this.appointmentDate = appointmentDate; }
    public LocalTime getAppointmentTime() { return appointmentTime; }
    public void setAppointmentTime(LocalTime appointmentTime) { this.appointmentTime = appointmentTime; }
    public boolean isReminderSent() { return reminderSent; }
    public void setReminderSent(boolean reminderSent) { this.reminderSent = reminderSent; }
    public User getPatient() { return patient; }
    public void setPatient(User patient) { this.patient = patient; }
    public Doctor getDoctor() { return doctor; }
    public void setDoctor(Doctor doctor) { this.doctor = doctor; }
}

interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmail(String email);
}

interface DoctorRepository extends JpaRepository<Doctor, Long> {}

interface HospitalSettingRepository extends JpaRepository<HospitalSetting, Long> {}

interface TokenRepository extends JpaRepository<AppointmentToken, Long> {
    List<AppointmentToken> findByPatientOrderByAppointmentDateDesc(User patient);
    List<AppointmentToken> findAllByOrderByAppointmentDateDescTokenNumberAsc();
    int countByDoctorAndAppointmentDate(Doctor doctor, LocalDate date);
    List<AppointmentToken> findByAppointmentDateAndReminderSentFalse(LocalDate date);
}
@Component
class NotificationService {
    @Autowired(required = false) private JavaMailSender mailSender;
    @Autowired private TokenRepository tokenRepo;
    @Autowired private HospitalSettingRepository settingRepo;

    public void sendEmail(String to, String subject, String body) {
        if (mailSender == null) return;
        try {
            SimpleMailMessage msg = new SimpleMailMessage();
            msg.setTo(to);
            msg.setSubject(subject);
            msg.setText(body);
            mailSender.send(msg);
        } catch (Exception ignored) {}
    }

    @Scheduled(fixedRate = 600000)
    public void sendUpcomingReminders() {
        ZoneId ist = ZoneId.of("Asia/Kolkata");
        LocalDate today = LocalDate.now(ist);
        LocalTime now = LocalTime.now(ist);
        LocalTime oneHourLater = now.plusHours(1);
        String hosp = settingRepo.findById(1L).map(HospitalSetting::getHospitalName).orElse("Hospital");

        List<AppointmentToken> tokens = tokenRepo.findByAppointmentDateAndReminderSentFalse(today);
        for (AppointmentToken token : tokens) {
            LocalTime apptTime = token.getAppointmentTime();
            if (apptTime != null && !apptTime.isBefore(now) && !apptTime.isAfter(oneHourLater)) {
                String patientEmail = token.getPatient().getEmail();
                String docName = token.getDoctor().getName();
                String body = "Reminder from " + hosp + ": Your OPD Token #" + token.getTokenNumber()
                        + " with Dr. " + docName + " is scheduled at " + apptTime + ".";
                sendEmail(patientEmail, "OPD Appointment Reminder", body);
                token.setReminderSent(true);
                tokenRepo.save(token);
            }
        }
    }
}

@RestController
@RequestMapping("/api")
class PublicController {
    @Autowired private UserRepository userRepo;
    @Autowired private HospitalSettingRepository settingRepo;
    @Autowired private PasswordEncoder encoder;
    @Autowired private NotificationService notificationService;

    @GetMapping("/hospital-info")
    public ResponseEntity<?> getHospitalInfo() {
        return ResponseEntity.ok(settingRepo.findById(1L).orElse(new HospitalSetting()));
    }

    @PostMapping("/signup")
    public ResponseEntity<?> signup(@RequestBody Map<String, String> req) {
        String email = req.get("email");
        if (email == null || userRepo.findByEmail(email).isPresent()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Email already registered"));
        }
        User u = new User();
        u.setFullName(req.getOrDefault("fullName", "Patient"));
        u.setEmail(email);
        u.setMobile(req.getOrDefault("mobile", ""));
        u.setPassword(encoder.encode(req.get("password")));
        u.setRole("ROLE_PATIENT");
        userRepo.save(u);

        notificationService.sendEmail(email, "Welcome to OPD Portal",
                "Hello " + u.getFullName() + ", your patient account has been created successfully.");
        return ResponseEntity.ok(Map.of("message", "Registration successful"));
    }
}

@RestController
@RequestMapping("/api/admin")
class AdminController {
    @Autowired private DoctorRepository doctorRepo;
    @Autowired private HospitalSettingRepository settingRepo;
    @Autowired private TokenRepository tokenRepo;

    @GetMapping("/doctors")
    public List<Doctor> getDoctors() {
        return doctorRepo.findAll();
    }

    @PostMapping("/doctors")
    public Doctor addDoctor(@RequestBody Doctor doc) {
        return doctorRepo.save(doc);
    }

    @DeleteMapping("/doctors/{id}")
    public ResponseEntity<?> deleteDoctor(@PathVariable Long id) {
        doctorRepo.deleteById(id);
        return ResponseEntity.ok(Map.of("message", "Doctor removed"));
    }

    @PostMapping("/settings")
    public HospitalSetting updateSettings(@RequestBody HospitalSetting updated) {
        updated.setId(1L);
        return settingRepo.save(updated);
    }

    @GetMapping("/tokens")
    public List<AppointmentToken> getAllTokens() {
        return tokenRepo.findAllByOrderByAppointmentDateDescTokenNumberAsc();
    }
}

@RestController
@RequestMapping("/api/patient")
class PatientController {
    @Autowired private UserRepository userRepo;
    @Autowired private DoctorRepository doctorRepo;
    @Autowired private TokenRepository tokenRepo;
    @Autowired private NotificationService notificationService;

    @GetMapping("/doctors")
    public List<Doctor> getDoctors() {
        return doctorRepo.findAll();
    }

    @GetMapping("/tokens")
    public List<AppointmentToken> myTokens(Authentication auth) {
        User patient = userRepo.findByEmail(auth.getName()).orElseThrow();
        return tokenRepo.findByPatientOrderByAppointmentDateDesc(patient);
    }

    @PostMapping("/book")
    public ResponseEntity<?> bookToken(@RequestBody Map<String, String> req, Authentication auth) {
        User patient = userRepo.findByEmail(auth.getName()).orElseThrow();
        Long doctorId = Long.parseLong(req.get("doctorId"));
        Doctor doctor = doctorRepo.findById(doctorId).orElseThrow();

        LocalDate date = LocalDate.parse(req.get("appointmentDate"));
        LocalTime time = LocalTime.parse(req.get("appointmentTime"));

        int nextTokenNum = tokenRepo.countByDoctorAndAppointmentDate(doctor, date) + 1;

        AppointmentToken token = new AppointmentToken();
        token.setTokenNumber(nextTokenNum);
        token.setAppointmentDate(date);
        token.setAppointmentTime(time);
        token.setPatient(patient);
        token.setDoctor(doctor);
        tokenRepo.save(token);

        notificationService.sendEmail(patient.getEmail(), "OPD Token Confirmed (#" + nextTokenNum + ")",
                "Your token #" + nextTokenNum + " with Dr. " + doctor.getName()
                + " is booked for " + date + " at " + time + ".");

        return ResponseEntity.ok(token);
    }
}
