package com.donga.qlhotro.dto;

public class SmartDashboardDTO {

    private long totalAnalyzed;
    private long aiAutoAssigned;
    private long manualFallback;
    private long adminManualAssigned;
    private long pendingAssignment;
    private long aiFailed;
    private double autoAssignmentRate;
    private boolean aiConfigured;
    private String aiProvider;
    private String aiModel;

    public SmartDashboardDTO() {
    }

    public long getTotalAnalyzed() {
        return totalAnalyzed;
    }

    public void setTotalAnalyzed(long totalAnalyzed) {
        this.totalAnalyzed = totalAnalyzed;
    }

    public long getAiAutoAssigned() {
        return aiAutoAssigned;
    }

    public void setAiAutoAssigned(long aiAutoAssigned) {
        this.aiAutoAssigned = aiAutoAssigned;
    }

    public long getManualFallback() {
        return manualFallback;
    }

    public void setManualFallback(long manualFallback) {
        this.manualFallback = manualFallback;
    }

    public long getAdminManualAssigned() {
        return adminManualAssigned;
    }

    public void setAdminManualAssigned(long adminManualAssigned) {
        this.adminManualAssigned = adminManualAssigned;
    }

    public long getPendingAssignment() {
        return pendingAssignment;
    }

    public void setPendingAssignment(long pendingAssignment) {
        this.pendingAssignment = pendingAssignment;
    }

    public long getAiFailed() {
        return aiFailed;
    }

    public void setAiFailed(long aiFailed) {
        this.aiFailed = aiFailed;
    }

    public double getAutoAssignmentRate() {
        return autoAssignmentRate;
    }

    public void setAutoAssignmentRate(double autoAssignmentRate) {
        this.autoAssignmentRate = autoAssignmentRate;
    }

    public boolean isAiConfigured() {
        return aiConfigured;
    }

    public void setAiConfigured(boolean aiConfigured) {
        this.aiConfigured = aiConfigured;
    }

    public String getAiProvider() {
        return aiProvider;
    }

    public void setAiProvider(String aiProvider) {
        this.aiProvider = aiProvider;
    }

    public String getAiModel() {
        return aiModel;
    }

    public void setAiModel(String aiModel) {
        this.aiModel = aiModel;
    }
}
