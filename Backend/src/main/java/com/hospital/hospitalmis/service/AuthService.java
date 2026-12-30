package com.hospital.hospitalmis.service;

import com.hospital.hospitalmis.dto.auth.CurrentUserResponse;
import com.hospital.hospitalmis.dto.auth.PatientRegisterRequest;
import com.hospital.hospitalmis.dto.auth.LoginResponse;
import com.hospital.hospitalmis.dto.auth.StaffRegisterRequest;
import com.hospital.hospitalmis.dto.exception.AppException;
import com.hospital.hospitalmis.entity.*;
import com.hospital.hospitalmis.repository.*;
import com.hospital.hospitalmis.security.CustomUserDetails;
import com.hospital.hospitalmis.security.JwtUtil;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional; // Thêm Transactional

import java.time.LocalDateTime;
import java.util.List;

@Service
@Transactional // Đảm bảo tính toàn vẹn khi insert nhiều bảng
public class AuthService {

    private final PasswordPolicyService passwordPolicyService;
    private final UserAccountRepository userAccountRepository;
    private final PatientRepository patientRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final StaffRepository staffRepository;
    private final DepartmentRepository departmentRepository;
    private final PatientRegistrationService patientRegistrationService;

    public AuthService(PasswordPolicyService passwordPolicyService,
            UserAccountRepository userAccountRepository,
            PatientRepository patientRepository,
            RoleRepository roleRepository,
            PasswordEncoder passwordEncoder,
            JwtUtil jwtUtil,
            StaffRepository staffRepository,
            DepartmentRepository departmentRepository,
            PatientRegistrationService patientRegistrationService) {
        this.passwordPolicyService = passwordPolicyService;
        this.userAccountRepository = userAccountRepository;
        this.patientRepository = patientRepository;
        this.roleRepository = roleRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtUtil = jwtUtil;
        this.staffRepository = staffRepository;
        this.departmentRepository = departmentRepository;
        this.patientRegistrationService = patientRegistrationService;
    }

    public LoginResponse registerPatient(PatientRegisterRequest req) {
        if (req == null
                || req.getUsername() == null
                || req.getUsername().isBlank()
                || req.getPassword() == null
                || req.getPassword().isBlank()) {

            throw new AppException(
                    400, "Tên đăng nhập và mật khẩu không được để trống!");
        }
        // 1. Check username
        String username = req.getUsername().trim();
        if (userAccountRepository.findByUsername(username).isPresent()) {
            throw new AppException(409, "Tên đăng nhập đã tồn tại");
        }

        passwordPolicyService.validate(req.getPassword());

        Patient savedPatient = patientRegistrationService.createPatient(req);

        UserAccount user = new UserAccount();
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(req.getPassword()));
        user.setIsActive(true);
        user.setActivatedAt(LocalDateTime.now());
        user.setPatientId(savedPatient.getId());

        Role patientRole = roleRepository.findByCode("PATIENT")
                .orElseThrow(() -> new AppException(500, "Chưa cấu hình vai trò bệnh nhân!"));
        user.getRoles().add(patientRole);

        UserAccount savedUser = userAccountRepository.save(user);
        List<String> roles = List.of("ROLE_PATIENT");
        String token = jwtUtil.generateToken(
                savedUser.getId(),
                savedUser.getUsername(),
                roles, savedUser.getTokenVersion());
        LoginResponse res = new LoginResponse();

        res.setAccessToken(token);
        res.setUserId(savedUser.getId());
        res.setUsername(savedUser.getUsername());
        res.setPatientId(savedPatient.getId());
        res.setRoles(roles);
        res.setFullName(savedPatient.getFullName());

        return res;

    }

    public LoginResponse registerStaff(StaffRegisterRequest req) {

        if (req == null
                || req.getUsername() == null
                || req.getUsername().isBlank()) {

            throw new AppException(
                    400,
                    "Tên đăng nhập không được để trống!");
        }

        passwordPolicyService.validate(req.getPassword());
        // 1. Check username trùng
        if (userAccountRepository.findByUsername(req.getUsername()).isPresent()) {
            throw new AppException(400, "Tên đăng nhập đã tồn tại");
        }

        // --- CHECK UNIQUE NHÂN VIÊN ---
        if (req.getPhone() != null && staffRepository.existsByPhone(req.getPhone())) {
            throw new AppException(400, "Số điện thoại nhân viên đã tồn tại");
        }
        if (req.getEmail() != null && staffRepository.existsByEmail(req.getEmail())) {
            throw new AppException(400, "Email nhân viên đã tồn tại");
        }
        if (req.getIdNumber() != null && staffRepository.existsByIdNumber(req.getIdNumber())) {
            throw new AppException(400, "Số CCCD/CMND nhân viên đã tồn tại");
        }
        // ------------------------------

        // 2. Lấy role theo staffType (staffType = role.code)
        String staffType = req.getStaffType(); // VD: "DOCTOR", "NURSE", ...
        Role role = roleRepository.findByCode(staffType)
                .orElseThrow(() -> new AppException(400, "Role not found: " + staffType));

        // 3. Tạo user_account
        UserAccount user = new UserAccount();
        user.setUsername(req.getUsername());
        user.setPasswordHash(passwordEncoder.encode(req.getPassword()));
        user.setIsActive(true);
        user.setActivatedAt(LocalDateTime.now());
        user.setPatientId(null);

        user.getRoles().add(role);

        UserAccount savedUser = userAccountRepository.save(user);

        // 4. Tạo staff
        Staff staff = new Staff();
        staff.setUser(savedUser);
        staff.setStaffCode(generateStaffCode(staffType));
        staff.setFullName(req.getFullName());
        staff.setGender(req.getGender());
        staff.setDateOfBirth(req.getDateOfBirth());
        staff.setPhone(req.getPhone());
        staff.setEmail(req.getEmail());
        staff.setIdNumber(req.getIdNumber());
        staff.setAddress(req.getAddress());
        staff.setStaffType(staffType);
        staff.setPosition(req.getPosition());
        staff.setHireDate(req.getHireDate());
        staff.setIsActive(true);

        if (req.getDepartmentId() != null) {
            Department dept = departmentRepository.findById(req.getDepartmentId())
                    .orElseThrow(() -> new AppException(404, "Department not found"));
            staff.setDepartment(dept);
        }

        Staff savedStaff = staffRepository.save(staff);

        // 5. Token + response
        String roleCode = role.getCode(); // chính là staffType
        List<String> roles = List.of("ROLE_" + roleCode);
        String token = jwtUtil.generateToken(savedUser.getId(), savedUser.getUsername(), roles, savedUser.getTokenVersion());

        LoginResponse res = new LoginResponse();
        res.setAccessToken(token);
        res.setUserId(savedUser.getId());
        res.setUsername(savedUser.getUsername());
        res.setPatientId(null);
        res.setRoles(roles);
        res.setFullName(savedStaff.getFullName());

        return res;
    }

    public CurrentUserResponse getCurrentUserProfile(CustomUserDetails userDetails) {

        CurrentUserResponse res = new CurrentUserResponse();
        res.setUserId(userDetails.getUserId());
        res.setUsername(userDetails.getUsername());

        // lấy list roles dạng "ROLE_XXX"
        List<String> roles = userDetails.getAuthorities().stream()
                .map(a -> a.getAuthority())
                .toList();
        res.setRoles(roles);

        Long patientId = userDetails.getPatientId();

        // ==== 1. Nếu là account bệnh nhân (có patient_id) ====
        if (patientId != null) {
            Patient patient = patientRepository.findById(patientId)
                    .orElse(null);

            if (patient != null) {
                CurrentUserResponse.PatientInfo p = new CurrentUserResponse.PatientInfo();
                p.setId(patient.getId());
                p.setPatientCode(patient.getPatientCode());
                p.setFullName(patient.getFullName());
                p.setDateOfBirth(patient.getDateOfBirth());
                p.setGender(patient.getGender());
                p.setPhone(patient.getPhone());
                p.setIdNumber(patient.getIdNumber());
                p.setAddress(patient.getAddress());

                res.setPatient(p);
                res.setFullName(patient.getFullName());
                res.setAccountType("PATIENT");
                return res;
            }
        }

        // ==== 2. Nếu không có patient → thử tìm staff ====
        Staff staff = staffRepository.findByUser_Id(userDetails.getUserId())
                .orElse(null);

        if (staff != null) {
            CurrentUserResponse.StaffInfo s = new CurrentUserResponse.StaffInfo();
            s.setId(staff.getId());
            s.setStaffCode(staff.getStaffCode());
            s.setFullName(staff.getFullName());
            s.setStaffType(staff.getStaffType());
            s.setPosition(staff.getPosition());
            s.setPhone(staff.getPhone());
            s.setEmail(staff.getEmail());

            Department dept = staff.getDepartment();
            if (dept != null) {
                s.setDepartmentId(dept.getId());
                s.setDepartmentCode(dept.getCode());
                s.setDepartmentName(dept.getName());
            }

            res.setStaff(s);
            res.setFullName(staff.getFullName());
            res.setAccountType("STAFF");
            return res;
        }

        // ==== 3. Nếu không phải patient cũng không có staff (user kỹ thuật) ====
        res.setFullName(userDetails.getUsername());
        res.setAccountType("OTHER");

        return res;
    }

    private String generateStaffCode(String staffType) {
        Long maxId = staffRepository.findMaxId();
        long next = (maxId == null ? 1L : maxId + 1);

        if (staffType == null || staffType.isBlank()) {
            // fallback nếu lỡ truyền null
            return String.format("S%04d", next);
        }

        // Nếu lỡ truyền dạng "ROLE_DOCTOR" thì cắt bỏ "ROLE_"
        String normalized = staffType;
        if (normalized.startsWith("ROLE_")) {
            normalized = normalized.substring(5); // bỏ "ROLE_"
        }

        // lấy chữ cái đầu, chuyển uppercase
        String prefix = normalized.substring(0, 1).toUpperCase();

        return String.format("%s%04d", prefix, next); // ví dụ D0001, N0002, A0003, ...
    }
}