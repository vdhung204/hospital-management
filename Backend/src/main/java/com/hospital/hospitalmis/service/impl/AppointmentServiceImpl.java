package com.hospital.hospitalmis.service.impl;

import com.hospital.hospitalmis.dto.appointment.AppointmentDetailDto;
import com.hospital.hospitalmis.dto.appointment.AppointmentListItem;
import com.hospital.hospitalmis.dto.appointment.AppointmentRequest;
import com.hospital.hospitalmis.entity.Appointment;
import com.hospital.hospitalmis.repository.AppointmentRepository;
import com.hospital.hospitalmis.service.AppointmentService;
import com.hospital.hospitalmis.service.ReceptionService;
import org.springframework.transaction.annotation.Isolation;
import com.hospital.hospitalmis.dto.exception.AppException;
import com.hospital.hospitalmis.security.SecurityUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Service
@Transactional(isolation = Isolation.READ_COMMITTED)
public class AppointmentServiceImpl implements AppointmentService {

    private final SecurityUtils securityUtils;
    private final AppointmentRepository appointmentRepository;
    private final ReceptionService reception;

    public AppointmentServiceImpl(AppointmentRepository appointmentRepository,
                                  ReceptionService reception, SecurityUtils securityUtils) {
        this.securityUtils = securityUtils;
        this.appointmentRepository = appointmentRepository;
        this.reception = reception;
    }

    @Override
    public AppointmentDetailDto create(AppointmentRequest req) {
        return toDetailDto(reception.book(req.getPatientId(), req.getDoctorId(), req.getDepartmentId(),
                req.getScheduledAt(), false));
    }

    @Override
    @Transactional(readOnly = true)
    public AppointmentDetailDto getById(Long id) {
        Appointment appt = appointmentRepository.findById(id)
                .orElseThrow(() -> new AppException(404, "Appointment not found"));
        return toDetailDto(appt);
    }

    @Override
    @Transactional(readOnly = true)
    public List<AppointmentListItem> search(
            Long patientId,
            Long departmentId,
            Long doctorId,
            LocalDate fromDate,
            LocalDate toDate,
            String status
    ) {
        // đơn giản: lấy all rồi filter bằng Java (đồ án ok)
        List<Appointment> list = appointmentRepository.findAll();

        return list.stream()
                .filter(a -> patientId == null || a.getPatient().getId().equals(patientId))
                .filter(a -> departmentId == null ||
                        (a.getDepartment() != null &&
                                a.getDepartment().getId().equals(departmentId)))
                .filter(a -> doctorId == null ||
                        (a.getDoctor() != null &&
                                a.getDoctor().getId().equals(doctorId)))
                .filter(a -> status == null || status.equalsIgnoreCase(a.getStatus()))
                .filter(a -> {
                    if (fromDate == null && toDate == null) return true;
                    LocalDate d = a.getScheduledAt().toLocalDate();
                    boolean geFrom = fromDate == null || !d.isBefore(fromDate);
                    boolean leTo   = toDate   == null || !d.isAfter(toDate);
                    return geFrom && leTo;
                })
                .map(this::toListItem)
                .toList();
    }

    @Override
    public Long checkIn(Long id) {
        return reception.admit(id, null).getId();
    }

    @Override
    public List<AppointmentDetailDto> getUpcomingByPatient(Long patientId) {
        LocalDateTime now = LocalDateTime.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));

        List<Appointment> list = appointmentRepository.findByPatientIdAndScheduledAtAfterOrderByScheduledAtAsc(patientId, now);

        // Convert sang DTO (Lọc bỏ các lịch đã Cancel nếu muốn)
        return list.stream()
                .filter(a -> "SCHEDULED".equals(a.getStatus()))
                .map(this::toDetailDto) // Sử dụng hàm toDetailDto đã có sẵn trong class này
                .toList();
    }

    @Override
    public AppointmentDetailDto cancel(Long id) {
        boolean staff = securityUtils.hasRole("ADMIN") || securityUtils.hasRole("RECEPTIONIST");
        if (!staff && !securityUtils.hasRole("PATIENT")) {
            throw new AppException(403, "Bạn không có quyền hủy lịch hẹn!");
        }
        Appointment appt = (staff
                ? appointmentRepository.findByIdForUpdate(id)
                : appointmentRepository.findByIdAndPatient_Id(id, securityUtils.getCurrentPatientId()))
                .orElseThrow(() -> new AppException(404, "Không tìm thấy lịch hẹn!"));
        if (!"SCHEDULED".equals(appt.getStatus())) {
            throw new AppException(409, "Chỉ có thể hủy lịch đang chờ tiếp nhận!");
        }
        appt.setStatus("CANCELLED");
        Appointment saved = appointmentRepository.save(appt);
        return toDetailDto(saved);
    }

    @Override
    public AppointmentDetailDto markDone(Long id) {
        // API cũ cũng phải đi qua bước tạo lượt khám.
        return toDetailDto(reception.admit(id, null).getAppointment());
    }

    @Override
    public AppointmentDetailDto createForPatientByDoctor(Long patientId, Long doctorId, Long departmentId, LocalDateTime scheduledAt) {
        return toDetailDto(reception.book(patientId, doctorId, departmentId, scheduledAt, true));
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> getDoctorAvailableSlots(Long doctorId, LocalDate date) {
        return reception.slots(doctorId, date);
    }

    @Override
    public List<AppointmentDetailDto> getAllByPatient(Long patientId) {
        return appointmentRepository.findByPatientIdOrderByScheduledAtDesc(patientId)
                .stream()
                .map(this::toDetailDto)
                .toList();
    }
    // ===== mapping helpers =====

    private AppointmentDetailDto toDetailDto(Appointment a) {
        AppointmentDetailDto dto = new AppointmentDetailDto();
        dto.setId(a.getId());

        dto.setPatientId(a.getPatient().getId());
        dto.setPatientCode(a.getPatient().getPatientCode());
        dto.setPatientName(a.getPatient().getFullName());

        if (a.getDepartment() != null) {
            dto.setDepartmentId(a.getDepartment().getId());
            dto.setDepartmentCode(a.getDepartment().getCode());
            dto.setDepartmentName(a.getDepartment().getName());
        }

        if (a.getDoctor() != null) {
            dto.setDoctorId(a.getDoctor().getId());
            dto.setDoctorName(a.getDoctor().getFullName());
        }

        dto.setScheduledAt(a.getScheduledAt());
        dto.setStatus(a.getStatus());

        return dto;
    }

    private AppointmentListItem toListItem(Appointment a) {
        AppointmentListItem dto = new AppointmentListItem();
        dto.setId(a.getId());

        dto.setPatientId(a.getPatient().getId());
        dto.setPatientCode(a.getPatient().getPatientCode());
        dto.setPatientName(a.getPatient().getFullName());

        if (a.getDepartment() != null) {
            dto.setDepartmentId(a.getDepartment().getId());
            dto.setDepartmentName(a.getDepartment().getName());
        }

        if (a.getDoctor() != null) {
            dto.setDoctorId(a.getDoctor().getId());
            dto.setDoctorName(a.getDoctor().getFullName());
        }

        dto.setScheduledAt(a.getScheduledAt());
        dto.setStatus(a.getStatus());

        return dto;
    }
}
