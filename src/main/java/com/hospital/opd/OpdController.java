package com.hospital.opd;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import java.security.Principal;
import java.time.*;
import java.util.*;

@RestController
@RequestMapping("/api")
public class OpdController {
    @Autowired private UserRepository userRepo;
    @Autowired private DoctorRepository doctorRepo;
    @Autowired private HospitalSettingRepository settingRepo;
    @Autowired private TokenRepository tokenRepo;
    @Autowired private PasswordEncoder encoder;
    @Autowired private NotificationService notifier;

    @GetMapping("/hospital-info")
    public HospitalSetting getHospitalInfo() {
        return settingRepo.findById(1L).orElse(new HospitalSetting());
    }

    @PostMapping("/signup")
    public ResponseEntity<?> signup(@RequestBody User user) {
        if (userRepo.findByEmail(user.getEmail()).isPresent()) {
            return ResponseEntity.badRequest().body("Email already registered");
        }
        user.setPassword(encoder.encode(user.getPassword()));
        user.setRole("ROLE_PATIENT");
        userRepo.save(user);
        return ResponseEntity.ok("Account created");
    }

    @PutMapping("/admin/settings")
    public HospitalSetting updateSettings(@RequestBody HospitalSetting s) {
        s.setId(1L);
        return settingRepo.save(s);
    }

    @PostMapping("/admin/doctors")
    public Doctor addDoctor(@RequestBody Doctor d) {
        return doctorRepo.save(d);
    }

    @DeleteMapping("/admin/doctors/{id}")
    public void deleteDoctor(@PathVariable Long id) {
        doctorRepo.deleteById(id);
    }

    @GetMapping("/admin/tokens")
    public List<AppointmentToken> getAllTokens() {
        return tokenRepo.findAll();
    }

    @GetMapping("/patient/doctors")
    public List<Doctor> getDoctors() {
        return doctorRepo.findAll();
    }

    @GetMapping("/patient/my-tokens")
    public List<AppointmentToken> getMyTokens(Principal principal) {
        User user = userRepo.findByEmail(principal.getName()).orElseThrow();
        return tokenRepo.findByPatientOrderByAppointmentDateDesc(user);
    }

    @PostMapping("/patient/book")
    public ResponseEntity<?> bookToken(@RequestBody Map<String, String> payload, Principal principal) {
        User patient = userRepo.findByEmail(principal.getName()).orElseThrow();
        Doctor doctor = doctorRepo.findById(Long.parseLong(payload.get("doctorId"))).orElseThrow();
        LocalDate date = LocalDate.parse(payload.get("date"));
        LocalTime time = LocalTime.parse(payload.get("time"));

        int nextToken = tokenRepo.countByDoctorAndAppointmentDate(doctor, date) + 1;
        AppointmentToken token = new AppointmentToken();
        token.setPatient(patient);
        token.setDoctor(doctor);
        token.setAppointmentDate(date);
        token.setAppointmentTime(time);
        token.setTokenNumber(nextToken);

        AppointmentToken saved = tokenRepo.save(token);
        notifier.sendEmail(patient.getEmail(), "OPD Token #" + nextToken + " Confirmed",
            "Hello " + patient.getFullName() + ", Token #" + nextToken + " booked with Dr. " + doctor.getName() + " on " + date + " at " + time + ".");
        return ResponseEntity.ok(saved);
    }

    @DeleteMapping("/patient/tokens/{id}")
    public ResponseEntity<?> cancelMyToken(@PathVariable Long id, Principal principal) {
        User patient = userRepo.findByEmail(principal.getName()).orElseThrow();
        AppointmentToken token = tokenRepo.findById(id).orElseThrow();
        if (!token.getPatient().getId().equals(patient.getId())) {
            return ResponseEntity.status(403).body("You can only cancel your own token.");
        }
        tokenRepo.delete(token);
        return ResponseEntity.ok("Cancelled");
    }
}
