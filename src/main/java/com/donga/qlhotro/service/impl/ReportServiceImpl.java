package com.donga.qlhotro.service.impl;

import com.donga.qlhotro.entity.RequestAssignment;
import com.donga.qlhotro.entity.SlaConfig;
import com.donga.qlhotro.entity.SupportRequest;
import com.donga.qlhotro.entity.User;
import com.donga.qlhotro.enums.Priority;
import com.donga.qlhotro.enums.RequestStatus;
import com.donga.qlhotro.enums.RoleName;
import com.donga.qlhotro.repository.RequestAssignmentRepository;
import com.donga.qlhotro.repository.SlaConfigRepository;
import com.donga.qlhotro.repository.SupportRequestRepository;
import com.donga.qlhotro.repository.UserRepository;
import com.donga.qlhotro.service.ReportService;
import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class ReportServiceImpl implements ReportService {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DATETIME_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final SupportRequestRepository supportRequestRepository;
    private final RequestAssignmentRepository requestAssignmentRepository;
    private final SlaConfigRepository slaConfigRepository;
    private final UserRepository userRepository;

    public ReportServiceImpl(SupportRequestRepository supportRequestRepository,
                             RequestAssignmentRepository requestAssignmentRepository,
                             SlaConfigRepository slaConfigRepository,
                             UserRepository userRepository) {
        this.supportRequestRepository = supportRequestRepository;
        this.requestAssignmentRepository = requestAssignmentRepository;
        this.slaConfigRepository = slaConfigRepository;
        this.userRepository = userRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, Object> getSummaryReport(LocalDate fromDate, LocalDate toDate,
                                                RequestStatus status, Long categoryId, Priority priority) {
        List<SupportRequest> filtered = filterRequests(fromDate, toDate, status, categoryId, priority);
        Map<Priority, SlaConfig> slaMap = loadSlaMap();
        List<RequestAssignment> allAssignments = requestAssignmentRepository.findAll();
        Map<Long, RequestAssignment> latestByReq = buildLatestAssignmentMap(allAssignments);

        LocalDateTime now = LocalDateTime.now();
        long total = filtered.size();
        long pending = filtered.stream().filter(r -> r.getStatus() == RequestStatus.PENDING).count();
        long completed = filtered.stream().filter(r -> r.getStatus() == RequestStatus.COMPLETED).count();
        long rejected = filtered.stream().filter(r -> r.getStatus() == RequestStatus.REJECTED).count();
        long cancelled = filtered.stream().filter(r -> r.getStatus() == RequestStatus.CANCELLED).count();
        long inProgress = filtered.stream().filter(r -> r.getStatus() == RequestStatus.IN_PROGRESS
                || r.getStatus() == RequestStatus.ASSIGNED
                || r.getStatus() == RequestStatus.RECEIVED
                || r.getStatus() == RequestStatus.WAITING_INFO).count();

        long overdue = 0;
        long completedOnTime = 0;
        double totalResolutionHours = 0.0;
        long resolvedWithTime = 0;

        Map<String, Long> requestsByDate = new TreeMap<>();
        for (SupportRequest req : filtered) {
            if (req.getCreatedAt() != null) {
                String dayKey = req.getCreatedAt().toLocalDate().format(DATE_FMT);
                requestsByDate.merge(dayKey, 1L, Long::sum);
            }
            if (isOverdue(req, slaMap, now)) {
                overdue++;
            }
            if (req.getStatus() == RequestStatus.COMPLETED) {
                LocalDateTime end = req.getCompletedAt() != null ? req.getCompletedAt() : req.getUpdatedAt();
                if (req.getCreatedAt() != null && end != null) {
                    double hours = Duration.between(req.getCreatedAt(), end).toMinutes() / 60.0;
                    totalResolutionHours += Math.max(hours, 0);
                    resolvedWithTime++;
                }
                if (!isOverdue(req, slaMap, now)) {
                    completedOnTime++;
                }
            }
        }

        double avgResolutionHours = resolvedWithTime > 0
                ? Math.round((totalResolutionHours / resolvedWithTime) * 10.0) / 10.0 : 0.0;
        double completionRate = total > 0 ? Math.round(((double) completed / total) * 1000.0) / 10.0 : 0.0;
        double slaComplianceRate = completed > 0 ? Math.round(((double) completedOnTime / completed) * 1000.0) / 10.0 : 100.0;

        List<Map<String, Object>> techPerf = buildTechnicianPerformances(allAssignments, latestByReq, slaMap, now, null);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("totalRequests", total);
        result.put("newRequests", pending);
        result.put("inProgressRequests", inProgress);
        result.put("completedRequests", completed);
        result.put("rejectedRequests", rejected);
        result.put("cancelledRequests", cancelled);
        result.put("overdueCount", overdue);
        result.put("avgResolutionHours", avgResolutionHours);
        result.put("completionRate", completionRate);
        result.put("slaComplianceRate", slaComplianceRate);
        result.put("requestsByDate", requestsByDate);
        result.put("technicianPerformances", techPerf);
        result.put("requests", filtered.stream().map(r -> mapRow(r, latestByReq.get(r.getId()), slaMap, now)).toList());
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, Object> getTechnicianPerformance(Long technicianId) {
        Map<Priority, SlaConfig> slaMap = loadSlaMap();
        List<RequestAssignment> allAssignments = requestAssignmentRepository.findAll();
        Map<Long, RequestAssignment> latestByReq = buildLatestAssignmentMap(allAssignments);
        List<Map<String, Object>> list = buildTechnicianPerformances(
                allAssignments, latestByReq, slaMap, LocalDateTime.now(), technicianId);
        return list.isEmpty() ? Map.of() : list.get(0);
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] exportExcel(LocalDate fromDate, LocalDate toDate,
                              RequestStatus status, Long categoryId, Priority priority) {
        Map<String, Object> summary = getSummaryReport(fromDate, toDate, status, categoryId, priority);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) summary.get("requests");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> techPerf = (List<Map<String, Object>>) summary.get("technicianPerformances");

        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle headerStyle = wb.createCellStyle();
            org.apache.poi.ss.usermodel.Font headerFont = wb.createFont();
            headerFont.setBold(true);
            headerFont.setColor(IndexedColors.WHITE.getIndex());
            headerStyle.setFont(headerFont);
            headerStyle.setFillForegroundColor(IndexedColors.ROYAL_BLUE.getIndex());
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);

            // Sheet 1: Requests
            Sheet reqSheet = wb.createSheet("Danh sach yeu cau");
            String[] cols = {"Mã YC", "Tiêu đề", "Danh mục", "Người gửi", "Phòng", "Thiết bị",
                    "Ưu tiên", "Trạng thái", "KTV phụ trách", "Ngày tạo", "SLA", "Ngày hoàn thành"};
            Row hRow = reqSheet.createRow(0);
            for (int i = 0; i < cols.length; i++) {
                Cell c = hRow.createCell(i);
                c.setCellValue(cols[i]);
                c.setCellStyle(headerStyle);
            }

            int rowIdx = 1;
            for (Map<String, Object> r : rows) {
                Row row = reqSheet.createRow(rowIdx++);
                row.createCell(0).setCellValue(str(r.get("requestCode")));
                row.createCell(1).setCellValue(str(r.get("title")));
                row.createCell(2).setCellValue(str(r.get("categoryName")));
                row.createCell(3).setCellValue(str(r.get("requesterName")));
                row.createCell(4).setCellValue(str(r.get("roomName")));
                row.createCell(5).setCellValue(str(r.get("deviceName")));
                row.createCell(6).setCellValue(str(r.get("priority")));
                row.createCell(7).setCellValue(str(r.get("status")));
                row.createCell(8).setCellValue(str(r.get("technicianName")));
                row.createCell(9).setCellValue(str(r.get("createdAt")));
                row.createCell(10).setCellValue(str(r.get("slaStatusText")));
                row.createCell(11).setCellValue(str(r.get("completedAt")));
            }
            for (int i = 0; i < cols.length; i++) {
                reqSheet.autoSizeColumn(i);
            }

            // Sheet 2: Summary & Technician Performance
            Sheet sumSheet = wb.createSheet("Thong ke & Hieu suat");
            Row sHeader = sumSheet.createRow(0);
            sHeader.createCell(0).setCellValue("Chỉ số");
            sHeader.createCell(1).setCellValue("Giá trị");
            sHeader.getCell(0).setCellStyle(headerStyle);
            sHeader.getCell(1).setCellStyle(headerStyle);

            Object[][] metrics = {
                    {"Tổng số yêu cầu", summary.get("totalRequests")},
                    {"Chờ tiếp nhận", summary.get("newRequests")},
                    {"Đang xử lý", summary.get("inProgressRequests")},
                    {"Đã hoàn thành", summary.get("completedRequests")},
                    {"Từ chối", summary.get("rejectedRequests")},
                    {"Đã hủy", summary.get("cancelledRequests")},
                    {"Quá hạn SLA", summary.get("overdueCount")},
                    {"Thời gian xử lý TB (giờ)", summary.get("avgResolutionHours")},
                    {"Tỷ lệ hoàn thành (%)", summary.get("completionRate")},
                    {"Tỷ lệ tuân thủ SLA (%)", summary.get("slaComplianceRate")}
            };
            for (int i = 0; i < metrics.length; i++) {
                Row mr = sumSheet.createRow(i + 1);
                mr.createCell(0).setCellValue(metrics[i][0].toString());
                mr.createCell(1).setCellValue(Double.parseDouble(metrics[i][1].toString()));
            }

            int techStart = metrics.length + 3;
            Row tHead = sumSheet.createRow(techStart);
            String[] tCols = {"Kỹ thuật viên", "Trạng thái", "Đang phụ trách", "Hoàn thành", "Quá hạn", "Tái phân công", "TB (giờ)", "Đúng SLA (%)"};
            for (int i = 0; i < tCols.length; i++) {
                Cell c = tHead.createCell(i);
                c.setCellValue(tCols[i]);
                c.setCellStyle(headerStyle);
            }
            int trIdx = techStart + 1;
            for (Map<String, Object> t : techPerf) {
                Row tr = sumSheet.createRow(trIdx++);
                tr.createCell(0).setCellValue(str(t.get("fullName")));
                tr.createCell(1).setCellValue(str(t.get("status")));
                tr.createCell(2).setCellValue(((Number) t.get("activeCount")).longValue());
                tr.createCell(3).setCellValue(((Number) t.get("completedCount")).longValue());
                tr.createCell(4).setCellValue(((Number) t.get("overdueCount")).longValue());
                tr.createCell(5).setCellValue(((Number) t.get("reassignedCount")).longValue());
                tr.createCell(6).setCellValue(((Number) t.get("avgResolutionHours")).doubleValue());
                tr.createCell(7).setCellValue(((Number) t.get("slaComplianceRate")).doubleValue());
            }
            for (int i = 0; i < tCols.length; i++) {
                sumSheet.autoSizeColumn(i);
            }

            wb.write(out);
            return out.toByteArray();
        } catch (Exception e) {
            throw new RuntimeException("Lỗi khi xuất báo cáo Excel: " + e.getMessage(), e);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] exportPdf(LocalDate fromDate, LocalDate toDate,
                            RequestStatus status, Long categoryId, Priority priority) {
        Map<String, Object> summary = getSummaryReport(fromDate, toDate, status, categoryId, priority);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) summary.get("requests");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> techPerf = (List<Map<String, Object>>) summary.get("technicianPerformances");

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document doc = new Document(PageSize.A4.rotate(), 28, 28, 32, 28);
            PdfWriter.getInstance(doc, out);
            doc.open();

            BaseFont bf = loadUnicodeBaseFont();
            Font titleFont = new Font(bf, 15, Font.BOLD, new Color(15, 31, 61));
            Font subFont = new Font(bf, 9, Font.NORMAL, new Color(100, 116, 139));
            Font sectionFont = new Font(bf, 11, Font.BOLD, new Color(37, 99, 235));
            Font thFont = new Font(bf, 8.5f, Font.BOLD, Color.WHITE);
            Font tdFont = new Font(bf, 8.5f, Font.NORMAL, new Color(15, 23, 42));

            Paragraph title = new Paragraph("BÁO CÁO THỐNG KÊ HỆ THỐNG EAUT SUPPORT", titleFont);
            title.setAlignment(Element.ALIGN_CENTER);
            doc.add(title);

            String filterInfo = String.format("Thời gian xuất: %s  |  Từ ngày: %s  |  Đến ngày: %s  |  Trạng thái: %s  |  Ưu tiên: %s",
                    LocalDateTime.now().format(DATETIME_FMT),
                    fromDate != null ? fromDate.format(DATE_FMT) : "Tất cả",
                    toDate != null ? toDate.format(DATE_FMT) : "Tất cả",
                    status != null ? status.name() : "Tất cả",
                    priority != null ? priority.name() : "Tất cả");
            Paragraph meta = new Paragraph(filterInfo, subFont);
            meta.setAlignment(Element.ALIGN_CENTER);
            meta.setSpacingAfter(14);
            doc.add(meta);

            // Summary table
            doc.add(new Paragraph("1. Tổng hợp chỉ số", sectionFont));
            PdfPTable sumTable = new PdfPTable(5);
            sumTable.setWidthPercentage(100);
            sumTable.setSpacingBefore(6);
            sumTable.setSpacingAfter(14);
            String[] sumHeaders = {"Tổng yêu cầu", "Đang xử lý", "Hoàn thành", "Quá hạn SLA", "Tuân thủ SLA (%)"};
            for (String h : sumHeaders) addHeaderCell(sumTable, h, thFont);
            addBodyCell(sumTable, str(summary.get("totalRequests")), tdFont);
            addBodyCell(sumTable, str(summary.get("inProgressRequests")), tdFont);
            addBodyCell(sumTable, str(summary.get("completedRequests")), tdFont);
            addBodyCell(sumTable, str(summary.get("overdueCount")), tdFont);
            addBodyCell(sumTable, str(summary.get("slaComplianceRate")) + "%", tdFont);
            doc.add(sumTable);

            // Technician Performance
            if (!techPerf.isEmpty()) {
                doc.add(new Paragraph("2. Hiệu suất kỹ thuật viên", sectionFont));
                PdfPTable techTable = new PdfPTable(new float[]{2.4f, 1.2f, 1.2f, 1.2f, 1.2f, 1.2f, 1.3f});
                techTable.setWidthPercentage(100);
                techTable.setSpacingBefore(6);
                techTable.setSpacingAfter(14);
                for (String h : new String[]{"Kỹ thuật viên", "Đang phụ trách", "Hoàn thành", "Quá hạn", "Tái phân công", "TB (giờ)", "Đúng SLA (%)"}) {
                    addHeaderCell(techTable, h, thFont);
                }
                for (Map<String, Object> t : techPerf) {
                    addBodyCell(techTable, str(t.get("fullName")), tdFont);
                    addBodyCell(techTable, str(t.get("activeCount")), tdFont);
                    addBodyCell(techTable, str(t.get("completedCount")), tdFont);
                    addBodyCell(techTable, str(t.get("overdueCount")), tdFont);
                    addBodyCell(techTable, str(t.get("reassignedCount")), tdFont);
                    addBodyCell(techTable, str(t.get("avgResolutionHours")), tdFont);
                    addBodyCell(techTable, str(t.get("slaComplianceRate")) + "%", tdFont);
                }
                doc.add(techTable);
            }

            // Requests Table
            doc.add(new Paragraph("3. Danh sách yêu cầu chi tiết (" + rows.size() + " bản ghi)", sectionFont));
            PdfPTable reqTable = new PdfPTable(new float[]{1.3f, 2.6f, 1.4f, 1.4f, 1.0f, 1.2f, 1.5f, 1.3f});
            reqTable.setWidthPercentage(100);
            reqTable.setSpacingBefore(6);
            reqTable.setHeaderRows(1);
            for (String h : new String[]{"Mã YC", "Tiêu đề", "Danh mục", "Người gửi", "Ưu tiên", "Trạng thái", "KTV phụ trách", "Ngày tạo"}) {
                addHeaderCell(reqTable, h, thFont);
            }
            for (Map<String, Object> r : rows) {
                addBodyCell(reqTable, str(r.get("requestCode")), tdFont);
                addBodyCell(reqTable, str(r.get("title")), tdFont);
                addBodyCell(reqTable, str(r.get("categoryName")), tdFont);
                addBodyCell(reqTable, str(r.get("requesterName")), tdFont);
                addBodyCell(reqTable, str(r.get("priority")), tdFont);
                addBodyCell(reqTable, str(r.get("status")), tdFont);
                addBodyCell(reqTable, str(r.get("technicianName")), tdFont);
                addBodyCell(reqTable, str(r.get("createdAt")), tdFont);
            }
            doc.add(reqTable);

            doc.close();
            return out.toByteArray();
        } catch (Exception e) {
            throw new RuntimeException("Lỗi khi xuất báo cáo PDF: " + e.getMessage(), e);
        }
    }

    private BaseFont loadUnicodeBaseFont() {
        String[] candidates = {
                "C:\\Windows\\Fonts\\arial.ttf",
                "C:\\Windows\\Fonts\\tahoma.ttf",
                "C:\\Windows\\Fonts\\segoeui.ttf",
                "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
        };
        for (String path : candidates) {
            File f = new File(path);
            if (f.exists()) {
                try {
                    return BaseFont.createFont(path, BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
                } catch (Exception ignored) {
                }
            }
        }
        try {
            return BaseFont.createFont(BaseFont.HELVETICA, BaseFont.WINANSI, BaseFont.NOT_EMBEDDED);
        } catch (Exception e) {
            throw new RuntimeException("Không thể khởi tạo font PDF", e);
        }
    }

    private void addHeaderCell(PdfPTable table, String text, Font font) {
        PdfPCell cell = new PdfPCell(new Phrase(text, font));
        cell.setBackgroundColor(new Color(30, 58, 138));
        cell.setPadding(6);
        table.addCell(cell);
    }

    private void addBodyCell(PdfPTable table, String text, Font font) {
        PdfPCell cell = new PdfPCell(new Phrase(text, font));
        cell.setPadding(5);
        table.addCell(cell);
    }

    private List<SupportRequest> filterRequests(LocalDate fromDate, LocalDate toDate,
                                                RequestStatus status, Long categoryId, Priority priority) {
        return supportRequestRepository.findAll().stream()
                .filter(r -> fromDate == null || (r.getCreatedAt() != null && !r.getCreatedAt().toLocalDate().isBefore(fromDate)))
                .filter(r -> toDate == null || (r.getCreatedAt() != null && !r.getCreatedAt().toLocalDate().isAfter(toDate)))
                .filter(r -> status == null || r.getStatus() == status)
                .filter(r -> categoryId == null || (r.getCategory() != null && r.getCategory().getId().equals(categoryId)))
                .filter(r -> priority == null || r.getPriority() == priority)
                .sorted(Comparator.comparing(SupportRequest::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    private Map<Priority, SlaConfig> loadSlaMap() {
        return slaConfigRepository.findAll().stream()
                .collect(Collectors.toMap(SlaConfig::getPriority, s -> s, (a, b) -> a));
    }

    private Map<Long, RequestAssignment> buildLatestAssignmentMap(List<RequestAssignment> all) {
        Map<Long, RequestAssignment> map = new HashMap<>();
        for (RequestAssignment a : all) {
            if (a.getRequest() != null) {
                Long reqId = a.getRequest().getId();
                RequestAssignment existing = map.get(reqId);
                if (existing == null || a.getId() > existing.getId()) {
                    map.put(reqId, a);
                }
            }
        }
        return map;
    }

    private boolean isOverdue(SupportRequest req, Map<Priority, SlaConfig> slaMap, LocalDateTime now) {
        if (req.getCreatedAt() == null || req.getStatus() == RequestStatus.CANCELLED || req.getStatus() == RequestStatus.REJECTED) {
            return false;
        }
        Priority p = req.getPriority() != null ? req.getPriority() : Priority.MEDIUM;
        SlaConfig sla = slaMap.get(p);
        int resHours = (sla != null && sla.getResolutionTime() != null) ? sla.getResolutionTime() : 24;
        LocalDateTime deadline = req.getCreatedAt().plusHours(resHours);
        LocalDateTime cmp = (req.getStatus() == RequestStatus.COMPLETED && req.getCompletedAt() != null)
                ? req.getCompletedAt() : now;
        return cmp.isAfter(deadline);
    }

    private List<Map<String, Object>> buildTechnicianPerformances(
            List<RequestAssignment> allAssignments,
            Map<Long, RequestAssignment> latestByReq,
            Map<Priority, SlaConfig> slaMap,
            LocalDateTime now,
            Long onlyTechId) {

        List<User> technicians = userRepository.findAll().stream()
                .filter(u -> u.getRoles() != null && u.getRoles().stream()
                        .anyMatch(r -> r.getName() == RoleName.ROLE_TECHNICIAN))
                .filter(u -> onlyTechId == null || u.getId().equals(onlyTechId))
                .toList();

        List<Map<String, Object>> list = new ArrayList<>();
        for (User tech : technicians) {
            long techId = tech.getId();
            List<RequestAssignment> currentAssignments = latestByReq.values().stream()
                    .filter(a -> a.getTechnician() != null && a.getTechnician().getId().equals(techId))
                    .toList();

            long active = currentAssignments.stream()
                    .filter(a -> a.getRequest() != null && a.getRequest().getStatus() != RequestStatus.COMPLETED
                            && a.getRequest().getStatus() != RequestStatus.CANCELLED
                            && a.getRequest().getStatus() != RequestStatus.REJECTED)
                    .count();
            long completed = currentAssignments.stream()
                    .filter(a -> a.getRequest() != null && a.getRequest().getStatus() == RequestStatus.COMPLETED)
                    .count();
            long overdue = currentAssignments.stream()
                    .filter(a -> a.getRequest() != null && isOverdue(a.getRequest(), slaMap, now))
                    .count();

            // Assignments closed due to reassignment away from this tech
            long reassignedAway = allAssignments.stream()
                    .filter(a -> a.getTechnician() != null && a.getTechnician().getId().equals(techId))
                    .filter(a -> a.getRequest() != null)
                    .filter(a -> {
                        RequestAssignment latest = latestByReq.get(a.getRequest().getId());
                        return latest != null && !latest.getId().equals(a.getId());
                    })
                    .count();

            double totalHours = 0;
            long timedCount = 0;
            long onTimeCompleted = 0;
            for (RequestAssignment a : currentAssignments) {
                SupportRequest r = a.getRequest();
                if (r != null && r.getStatus() == RequestStatus.COMPLETED) {
                    LocalDateTime start = a.getAcceptedAt() != null ? a.getAcceptedAt() : a.getAssignedAt();
                    LocalDateTime end = r.getCompletedAt() != null ? r.getCompletedAt() : r.getUpdatedAt();
                    if (start != null && end != null) {
                        totalHours += Math.max(Duration.between(start, end).toMinutes() / 60.0, 0);
                        timedCount++;
                    }
                    if (!isOverdue(r, slaMap, now)) {
                        onTimeCompleted++;
                    }
                }
            }
            double avgHours = timedCount > 0 ? Math.round((totalHours / timedCount) * 10.0) / 10.0 : 0.0;
            double slaRate = completed > 0 ? Math.round(((double) onTimeCompleted / completed) * 1000.0) / 10.0 : 100.0;

            Map<String, Object> m = new LinkedHashMap<>();
            m.put("technicianId", techId);
            m.put("username", tech.getUsername());
            m.put("fullName", tech.getFullName() != null ? tech.getFullName() : tech.getUsername());
            m.put("email", tech.getEmail());
            m.put("phone", tech.getPhone());
            m.put("status", tech.getStatus() != null ? tech.getStatus().name() : "ACTIVE");
            m.put("totalAssigned", currentAssignments.size());
            m.put("activeCount", active);
            m.put("completedCount", completed);
            m.put("overdueCount", overdue);
            m.put("reassignedCount", reassignedAway);
            m.put("avgResolutionHours", avgHours);
            m.put("slaComplianceRate", slaRate);
            list.add(m);
        }
        return list;
    }

    private Map<String, Object> mapRow(SupportRequest r, RequestAssignment latest,
                                       Map<Priority, SlaConfig> slaMap, LocalDateTime now) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", r.getId());
        m.put("requestCode", r.getRequestCode());
        m.put("title", r.getTitle());
        m.put("categoryName", r.getCategory() != null ? r.getCategory().getName() : "—");
        m.put("requesterName", r.getRequester() != null ? r.getRequester().getFullName() : "—");
        m.put("roomName", r.getRoom() != null ? r.getRoom().getRoomCode() + " - " + r.getRoom().getRoomName() : "—");
        m.put("deviceName", r.getDevice() != null ? r.getDevice().getDeviceName() : "—");
        m.put("priority", r.getPriority() != null ? r.getPriority().name() : "MEDIUM");
        m.put("status", r.getStatus() != null ? r.getStatus().name() : "PENDING");
        m.put("technicianName", (latest != null && latest.getTechnician() != null) ? latest.getTechnician().getFullName() : "Chưa phân công");
        m.put("createdAt", r.getCreatedAt() != null ? r.getCreatedAt().format(DATETIME_FMT) : "—");
        m.put("completedAt", r.getCompletedAt() != null ? r.getCompletedAt().format(DATETIME_FMT) : "—");
        m.put("slaStatusText", isOverdue(r, slaMap, now) ? "Quá hạn" : "Trong hạn");
        return m;
    }

    private String str(Object obj) {
        return obj == null ? "—" : obj.toString();
    }
}
