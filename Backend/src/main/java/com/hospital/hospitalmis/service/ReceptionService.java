package com.hospital.hospitalmis.service;

import com.hospital.hospitalmis.dto.EncounterCreateRequest;
import com.hospital.hospitalmis.dto.exception.AppException;
import com.hospital.hospitalmis.entity.*;
import com.hospital.hospitalmis.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@Service
@Transactional(propagation = Propagation.MANDATORY)
public class ReceptionService {
    private static final int MINUTES = 30;
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private final AppointmentRepository appointments;
    private final EncounterRepository encounters;
    private final PatientRepository patients;
    private final StaffRepository staff;
    private final DepartmentRepository departments;

    public ReceptionService(AppointmentRepository appointments, EncounterRepository encounters,
                            PatientRepository patients, StaffRepository staff, DepartmentRepository departments) {
        this.appointments = appointments;
        this.encounters = encounters;
        this.patients = patients;
        this.staff = staff;
        this.departments = departments;
    }

    private LocalDateTime now() {
        return LocalDateTime.now(ZONE);
    }

    private boolean validStart(LocalDateTime time, LocalDateTime current) {
        return time != null && time.isAfter(current) && time.getHour() >= 8 && time.getHour() < 17
                && time.getHour() != 12 && time.getMinute() % MINUTES == 0
                && time.getSecond() == 0 && time.getNano() == 0;
    }

    private Staff doctor(Long id, boolean lock) {
        if (id == null) throw new AppException(400, "Vui lòng chọn bác sĩ.");
        Staff doctor = (lock ? staff.lockActiveDoctor(id) : staff.findActiveDoctor(id))
                .orElseThrow(() -> new AppException(404, "Không tìm thấy bác sĩ đang hoạt động."));
        if (doctor.getDepartment() == null || Boolean.TRUE.equals(doctor.getDepartment().getIsDeleted())) {
            throw new AppException(409, "Bác sĩ chưa có khoa hợp lệ.");
        }
        return doctor;
    }

    private Patient patient(Long id) {
        if (id == null) throw new AppException(400, "Thiếu bệnh nhân.");
        return patients.lockActivePatient(id)
                .orElseThrow(() -> new AppException(404, "Không tìm thấy bệnh nhân."));
    }

    public List<String> slots(Long doctorId, LocalDate date) {
        if (date == null) throw new AppException(400, "Thiếu ngày khám.");
        doctor(doctorId, false);
        var current = now();
        List<String> result = new ArrayList<>();
        var booked = appointments.findByDoctorIdAndScheduledAtBetweenAndStatusNot(
                doctorId, date.atStartOfDay(), date.atTime(LocalTime.MAX), "CANCELLED");
        for (var time = date.atTime(8, 0); time.getHour() < 17; time = time.plusMinutes(MINUTES)) {
            if (!validStart(time, current)) continue;
            var start = time.minusMinutes(MINUTES);
            var end = time.plusMinutes(MINUTES);
            if (booked.stream().noneMatch(a -> a.getScheduledAt().isAfter(start)
                    && a.getScheduledAt().isBefore(end))) {
                result.add(time.toLocalTime().toString());
            }
        }
        return result;
    }

    public Appointment book(Long patientId, Long doctorId, Long departmentId,
                            LocalDateTime time, boolean portal) {
        if (departmentId == null && !portal) throw new AppException(400, "Vui lòng chọn khoa khám.");
        Staff doctor = doctor(doctorId, true);
        Patient patient = patient(patientId);
        Department dept = doctor.getDepartment();
        if (departmentId != null && !departmentId.equals(dept.getId())) {
            throw new AppException(400, "Bác sĩ không thuộc khoa đã chọn.");
        }
        if (portal && !"OPD".equalsIgnoreCase(dept.getCode())) {
            throw new AppException(409, "Cổng bệnh nhân chỉ nhận lịch khoa khám ngoại trú.");
        }
        if (!validStart(time, now())) {
            throw new AppException(400, "Chọn giờ tương lai, cách nhau 30 phút từ 08:00–11:30 hoặc 13:00–16:30.");
        }
        if (appointments.countConflicts(doctorId, patientId, time.minusMinutes(MINUTES),
                time.plusMinutes(MINUTES)) > 0) {
            throw new AppException(409, "Bác sĩ hoặc bệnh nhân đã có lịch trong khung giờ này.");
        }
        if (portal && appointments.hasPatientBooking(patientId, time.toLocalDate().atStartOfDay(),
                time.toLocalDate().plusDays(1).atStartOfDay())) {
            throw new AppException(409, "Bạn đã có lịch khám trong ngày này.");
        }
        Appointment a = new Appointment();
        a.setPatient(patient);
        a.setDoctor(doctor);
        a.setDepartment(dept);
        a.setScheduledAt(time);
        a.setStatus("SCHEDULED");
        return appointments.save(a);
    }

    public Encounter admit(Long appointmentId, EncounterCreateRequest request) {
        Appointment a = null;
        Long patientId, doctorId, deptId;
        if (appointmentId != null) {
            a = appointments.findByIdForUpdate(appointmentId)
                    .orElseThrow(() -> new AppException(404, "Không tìm thấy lịch hẹn."));
            if (!"SCHEDULED".equals(a.getStatus()) || encounters.existsByAppointment_Id(appointmentId)) {
                throw new AppException(409, "Lịch đã tiếp nhận hoặc đã hủy.");
            }
            if (a.getDoctor() == null || a.getDepartment() == null) {
                throw new AppException(409, "Lịch thiếu khoa hoặc bác sĩ. Cần đối soát trước khi tiếp nhận.");
            }
            patientId = a.getPatient().getId();
            doctorId = a.getDoctor().getId();
            deptId = a.getDepartment().getId();
            if (request != null && (!Objects.equals(request.getPatientId(), patientId)
                    || !Objects.equals(request.getDoctorId(), doctorId)
                    || !Objects.equals(request.getDepartmentId(), deptId))) {
                throw new AppException(409, "Thông tin tiếp nhận không khớp lịch hẹn.");
            }
        } else {
            if (request == null || request.getDepartmentId() == null) {
                throw new AppException(400, "Thiếu thông tin tiếp nhận.");
            }
            patientId = request.getPatientId();
            doctorId = request.getDoctorId();
            deptId = request.getDepartmentId();
        }

        // Cùng thứ tự khóa cho cả hai API. Khoa là điểm tuần tự hóa cấp số.
        Staff doctor = doctor(doctorId, true);
        Patient patient = patient(patientId);
        Department dept = departments.lockActiveDepartment(deptId)
                .orElseThrow(() -> new AppException(404, "Không tìm thấy khoa khám."));
        if (!doctor.getDepartment().getId().equals(deptId)) {
            throw new AppException(409, "Bác sĩ không thuộc khoa tiếp nhận.");
        }
        LocalDateTime visit = now().withNano(0);
        LocalDate day = visit.toLocalDate();
        if (a != null && !a.getScheduledAt().toLocalDate().equals(day)) {
            throw new AppException(409, "Chỉ tiếp nhận lịch hẹn của hôm nay.");
        }
        Integer max = encounters.findMaxQueueNumber(deptId, day.atStartOfDay(), day.plusDays(1).atStartOfDay());
        Encounter enc = new Encounter();
        enc.setPatient(patient);
        enc.setDoctorId(doctorId);
        enc.setDepartment(dept);
        enc.setAppointment(a);
        enc.setVisitDate(visit);
        enc.setIsDeleted(false);
        enc.setStatus("WAITING");
        String type = request != null && a == null ? request.getEncounterType() : null;
        enc.setEncounterType(type == null || type.isBlank() ? "OPD" : type);
        enc.setQueueNumber(max == null ? 1 : max + 1);
        if (a != null) a.setStatus("COMPLETED");
        return encounters.save(enc);
    }
}
