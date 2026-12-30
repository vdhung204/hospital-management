package com.hospital.hospitalmis;

import com.hospital.hospitalmis.dto.exception.AppException;
import com.hospital.hospitalmis.entity.Staff;
import com.hospital.hospitalmis.repository.StaffRepository;
import com.hospital.hospitalmis.security.SecurityUtils;
import com.hospital.hospitalmis.service.StaffAccessService;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PharmacistAccessTest {
    private final SecurityUtils security = mock(SecurityUtils.class);
    private final StaffRepository staff = mock(StaffRepository.class);
    private final StaffAccessService access = new StaffAccessService(security, staff);

    @Test void noEmployeeLinkReportsMissingProfile() {
        when(security.hasRole("PHARMACIST")).thenReturn(true);
        when(security.getCurrentUserId()).thenReturn(4L);
        when(staff.findByUser_Id(4L)).thenReturn(Optional.empty());
        var error = assertThrows(AppException.class, access::getCurrentPharmacist);
        assertEquals(404, error.getErrorCode());
        assertTrue(error.getMessage().contains("hồ sơ dược sĩ"));
    }

    @Test void onlyActiveLinkedPharmacistCanDispense() {
        when(security.hasRole("PHARMACIST")).thenReturn(true);
        when(security.getCurrentUserId()).thenReturn(4L);
        Staff profile = new Staff();
        profile.setStaffType("PHARMACIST");
        profile.setIsDeleted(false);
        profile.setIsActive(false);
        when(staff.findByUser_Id(4L)).thenReturn(Optional.of(profile));
        assertEquals(403, assertThrows(AppException.class, access::getCurrentPharmacist).getErrorCode());
        profile.setIsActive(true);
        assertSame(profile, access.getCurrentPharmacist());
    }
}
