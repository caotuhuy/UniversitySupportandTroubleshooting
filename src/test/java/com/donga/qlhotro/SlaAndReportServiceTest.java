package com.donga.qlhotro;

import com.donga.qlhotro.entity.*;
import com.donga.qlhotro.enums.*;
import com.donga.qlhotro.repository.*;
import com.donga.qlhotro.service.NotificationService;
import com.donga.qlhotro.service.impl.ReportServiceImpl;
import com.donga.qlhotro.service.impl.SlaMonitorService;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayInputStream;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SlaAndReportServiceTest {

    @Mock private SupportRequestRepository supportRequestRepository;
    @Mock private SlaConfigRepository slaConfigRepository;
    @Mock private RequestAssignmentRepository requestAssignmentRepository;
    @Mock private UserRepository userRepository;
    @Mock private NotificationRepository notificationRepository;
    @Mock private NotificationService notificationService;

    @InjectMocks
    private SlaMonitorService slaMonitorService;

    @InjectMocks
    private ReportServiceImpl reportService;

    @Test
    void slaMonitor_sendsOverdueOnce_andDeduplicates() {
        User admin = new User();
        admin.setId(1L);
        admin.setStatus(UserStatus.ACTIVE);
        admin.setRoles(Set.of(new Role(RoleName.ROLE_ADMIN, "Admin")));

        SlaConfig sla = new SlaConfig();
        sla.setPriority(Priority.HIGH);
        sla.setResponseTime(2);
        sla.setResolutionTime(8);
        sla.setWarningTime(2);
        sla.setStatus(SlaStatus.ACTIVE);

        SupportRequest overdueReq = new SupportRequest();
        overdueReq.setId(77L);
        overdueReq.setRequestCode("REQ-20261125-0077");
        overdueReq.setTitle("Máy chiếu hỏng");
        overdueReq.setPriority(Priority.HIGH);
        overdueReq.setStatus(RequestStatus.IN_PROGRESS);
        overdueReq.setCreatedAt(LocalDateTime.now().minusHours(12));

        when(supportRequestRepository.findByStatusNotIn(any())).thenReturn(List.of(overdueReq));
        when(slaConfigRepository.findAll()).thenReturn(List.of(sla));
        when(userRepository.findAll()).thenReturn(List.of(admin));
        when(requestAssignmentRepository.findTopByRequestIdOrderByIdDesc(77L)).thenReturn(Optional.empty());
        when(notificationRepository.existsByUserIdAndTitleAndTypeAndCreatedAtAfter(
                eq(1L), contains("[SLA-OVERDUE]"), eq("DANGER"), any())).thenReturn(false, true);

        slaMonitorService.monitorSlaDeadlines();
        slaMonitorService.monitorSlaDeadlines();

        verify(notificationService, times(1)).createNotification(
                eq(1L), contains("[SLA-OVERDUE]"), anyString(), eq("DANGER"));
    }

    @Test
    void reportExport_generatesValidExcelAndPdf() throws Exception {
        SupportRequest req = new SupportRequest();
        req.setId(1L);
        req.setRequestCode("REQ-20261125-0001");
        req.setTitle("Lỗi mạng phòng B101");
        req.setPriority(Priority.MEDIUM);
        req.setStatus(RequestStatus.COMPLETED);
        req.setCreatedAt(LocalDateTime.now().minusHours(5));
        req.setCompletedAt(LocalDateTime.now().minusHours(1));

        when(supportRequestRepository.findAll()).thenReturn(List.of(req));
        when(slaConfigRepository.findAll()).thenReturn(List.of());
        when(requestAssignmentRepository.findAll()).thenReturn(List.of());
        when(userRepository.findAll()).thenReturn(List.of());

        byte[] xlsx = reportService.exportExcel(null, null, null, null, null);
        assertTrue(xlsx.length > 100);
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(xlsx))) {
            assertEquals(2, wb.getNumberOfSheets());
            assertEquals("REQ-20261125-0001", wb.getSheetAt(0).getRow(1).getCell(0).getStringCellValue());
        }

        byte[] pdf = reportService.exportPdf(null, null, null, null, null);
        assertTrue(pdf.length > 100);
        assertEquals("%PDF-", new String(pdf, 0, 5));
    }
}
