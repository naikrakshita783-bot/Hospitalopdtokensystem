package com.hospital.opd;

import jakarta.persistence.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Repository;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

@SpringBootApplication
@EnableScheduling
public class OpdApplication {
    public static void main(String[] args) {
        SpringApplication.run(OpdApplication.class, args);
    }
}

@Entity
@Table(name = "users")
class User {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    public String name;
    @Column(unique = true)
    public String email;
    public String mobile;
    public String password;
}

@Entity
@Table(name = "hospitals")
class Hospital {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    public String name;
    public String location;
}

@Entity
@Table(name = "doctors")
class Doctor {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    public Long hospitalId;
    public String name;
    public String specialization;
}

@Entity
@Table(name = "tokens")
class Token {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    public String tokenNumber;
    public Long userId;
    public String patientName;
    public String hospitalName;
    public String doctorName;
    public String doctorSpec;
    public String appointmentDate;
    public String appointmentTime;
    public String note;
}

@Repository
interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmail(String email);
}

@Repository
interface HospitalRepository extends JpaRepository<Hospital, Long> {}

@Repository
interface DoctorRepository extends JpaRepository<Doctor, Long> {
    List<Doctor> findByHospitalId(Long hospitalId);
}

@Repository
interface TokenRepository extends JpaRepository<Token, Long> {}

@Component
class DataSeeder implements CommandLineRunner {
    @Autowired HospitalRepository hospitalRepo;
    @Autowired DoctorRepository doctorRepo;

    @Override
    public void run(String... args) {
        if (hospitalRepo.count() == 0) {
            Hospital h1 = new Hospital();
            h1.name = "City General Hospital";
            h1.location = "Central Avenue";
            h1 = hospitalRepo.save(h1);

            Doctor d1 = new Doctor();
            d1.hospitalId = h1.id;
            d1.name = "Dr. Rajesh Naik";
            d1.specialization = "General Physician";
            doctorRepo.save(d1);

            Doctor d2 = new Doctor();
            d2.hospitalId = h1.id;
            d2.name = "Dr. Priya Hegde";
            d2.specialization = "Pediatrician";
            doctorRepo.save(d2);
        }
    }
}

@Component
class TokenAutoCleaner {
    @Autowired TokenRepository tokenRepo;
    private static final ZoneId IST_ZONE = ZoneId.of("Asia/Kolkata");

    @Scheduled(fixedRate = 10000)
    public void deleteCompletedConsultations() {
        List<Token> allTokens = tokenRepo.findAll();
        LocalDateTime now = LocalDateTime.now(IST_ZONE);
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");

        for (Token t : allTokens) {
            try {
                LocalDateTime start = LocalDateTime.parse(t.appointmentDate + "T" + t.appointmentTime, formatter);
                LocalDateTime consultationEnd = start.plusMinutes(15);
                if (now.isAfter(consultationEnd)) {
                    tokenRepo.delete(t);
                }
            } catch (Exception ignored) {}
        }
    }
}

@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*")
class OpdController {

    @Autowired UserRepository userRepo;
    @Autowired HospitalRepository hospitalRepo;
    @Autowired DoctorRepository doctorRepo;
    @Autowired TokenRepository tokenRepo;
    private static final ZoneId IST_ZONE = ZoneId.of("Asia/Kolkata");

    @PostMapping("/signup")
    public ResponseEntity<?> signup(@RequestBody User user) {
        if (userRepo.findByEmail(user.email.toLowerCase()).isPresent()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Email already registered."));
        }
        user.email = user.email.toLowerCase();
        userRepo.save(user);
        return ResponseEntity.ok(Map.of("message", "Account created successfully!"));
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody Map<String, String> creds) {
        String email = creds.get("email").toLowerCase();
        String password = creds.get("password");
        Optional<User> userOpt = userRepo.findByEmail(email);

        if (userOpt.isPresent() && userOpt.get().password.equals(password)) {
            User u = userOpt.get();
            u.password = null;
            return ResponseEntity.ok(u);
        }
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Invalid email or password."));
    }

    @GetMapping("/hospitals")
    public List<Hospital> getHospitals() {
        return hospitalRepo.findAll();
    }

    @PostMapping("/hospitals")
    public Hospital addHospital(@RequestBody Hospital hospital) {
        return hospitalRepo.save(hospital);
    }

    @GetMapping("/doctors")
    public List<Doctor> getAllDoctors() {
        return doctorRepo.findAll();
    }

    @PostMapping("/doctors")
    public Doctor addDoctor(@RequestBody Doctor doctor) {
        return doctorRepo.save(doctor);
    }

    @GetMapping("/tokens")
    public List<Token> getAllTokens() {
        return tokenRepo.findAll();
    }

    @PostMapping("/tokens")
    public ResponseEntity<?> bookToken(@RequestBody Token token) {
        try {
            DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");
            LocalDateTime start = LocalDateTime.parse(token.appointmentDate + "T" + token.appointmentTime, formatter);
            if (!start.isAfter(LocalDateTime.now(IST_ZONE))) {
                return ResponseEntity.badRequest().body(Map.of("error", "Appointment time must be in the future."));
            }
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid date or time format."));
        }

        Token saved = tokenRepo.save(token);
        saved.tokenNumber = "OPD-" + (100 + saved.id);
        return ResponseEntity.ok(tokenRepo.save(saved));
    }

    @DeleteMapping("/tokens/{id}")
    public ResponseEntity<?> cancelToken(@PathVariable Long id, @RequestParam Long userId) {
        Optional<Token> tokenOpt = tokenRepo.findById(id);
        if (tokenOpt.isEmpty()) {
            return ResponseEntity.notFound().build();
        }

        Token token = tokenOpt.get();

        if (!Objects.equals(token.userId, userId)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Access Denied: You can only delete your own token."));
        }

        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");
        LocalDateTime start = LocalDateTime.parse(token.appointmentDate + "T" + token.appointmentTime, formatter);
        if (!LocalDateTime.now(IST_ZONE).isBefore(start)) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Cannot cancel: Appointment time has already started."));
        }

        tokenRepo.delete(token);
        return ResponseEntity.ok(Map.of("message", "Token cancelled successfully."));
    }
}
