package com.donga.qlhotro.service;

import com.donga.qlhotro.enums.Priority;
import com.donga.qlhotro.enums.RequestStatus;

import java.time.LocalDate;
import java.util.Map;

public interface ReportService {
    Map<String, Object> getSummaryReport(LocalDate fromDate, LocalDate toDate,
                                         RequestStatus status, Long categoryId, Priority priority);
    Map<String, Object> getTechnicianPerformance(Long technicianId);
    byte[] exportExcel(LocalDate fromDate, LocalDate toDate,
                       RequestStatus status, Long categoryId, Priority priority);
    byte[] exportPdf(LocalDate fromDate, LocalDate toDate,
                     RequestStatus status, Long categoryId, Priority priority);
}
