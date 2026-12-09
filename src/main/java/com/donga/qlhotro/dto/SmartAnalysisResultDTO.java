package com.donga.qlhotro.dto;

import java.time.LocalDateTime;

public class SmartAnalysisResultDTO {

    private Long requestId;
    private String requestCode;
    private String summary;
    private Long suggestedCategoryId;
    private String suggestedCategoryName;
    private String suggestedPriority;
    private String requiredSpecialty;
    private String probableCause;
    private String initialGuidance;
    private Double confidence;
    private String analysisStatus; // ANALYZING, SUCCESS, LOW_CONFIDENCE, FAILED, NOT_CONFIGURED, TIMEOUT, NO_TECHNICIAN
    private String assignmentSource; // AI_AUTO, ADMIN_MANUAL, PENDING_MANUAL, AI_FAILED
    private Long recommendedTechnicianId;
    private String recommendedTechnicianName;
    private Double matchScore;
    private String fallbackReason;
    private String provider;
    private String model;
    private LocalDateTime analyzedAt;

    public SmartAnalysisResultDTO() {
    }

    public Long getRequestId() {
        return requestId;
    }

    public void setRequestId(Long requestId) {
        this.requestId = requestId;
    }

    public String getRequestCode() {
        return requestCode;
    }

    public void setRequestCode(String requestCode) {
        this.requestCode = requestCode;
    }

    public String getSummary() {
        return summary;
    }

    public void setSummary(String summary) {
        this.summary = summary;
    }

    public Long getSuggestedCategoryId() {
        return suggestedCategoryId;
    }

    public void setSuggestedCategoryId(Long suggestedCategoryId) {
        this.suggestedCategoryId = suggestedCategoryId;
    }

    public String getSuggestedCategoryName() {
        return suggestedCategoryName;
    }

    public void setSuggestedCategoryName(String suggestedCategoryName) {
        this.suggestedCategoryName = suggestedCategoryName;
    }

    public String getSuggestedPriority() {
        return suggestedPriority;
    }

    public void setSuggestedPriority(String suggestedPriority) {
        this.suggestedPriority = suggestedPriority;
    }

    public String getRequiredSpecialty() {
        return requiredSpecialty;
    }

    public void setRequiredSpecialty(String requiredSpecialty) {
        this.requiredSpecialty = requiredSpecialty;
    }

    public String getProbableCause() {
        return probableCause;
    }

    public void setProbableCause(String probableCause) {
        this.probableCause = probableCause;
    }

    public String getInitialGuidance() {
        return initialGuidance;
    }

    public void setInitialGuidance(String initialGuidance) {
        this.initialGuidance = initialGuidance;
    }

    public Double getConfidence() {
        return confidence;
    }

    public void setConfidence(Double confidence) {
        this.confidence = confidence;
    }

    public String getAnalysisStatus() {
        return analysisStatus;
    }

    public void setAnalysisStatus(String analysisStatus) {
        this.analysisStatus = analysisStatus;
    }

    public String getAssignmentSource() {
        return assignmentSource;
    }

    public void setAssignmentSource(String assignmentSource) {
        this.assignmentSource = assignmentSource;
    }

    public Long getRecommendedTechnicianId() {
        return recommendedTechnicianId;
    }

    public void setRecommendedTechnicianId(Long recommendedTechnicianId) {
        this.recommendedTechnicianId = recommendedTechnicianId;
    }

    public String getRecommendedTechnicianName() {
        return recommendedTechnicianName;
    }

    public void setRecommendedTechnicianName(String recommendedTechnicianName) {
        this.recommendedTechnicianName = recommendedTechnicianName;
    }

    public Double getMatchScore() {
        return matchScore;
    }

    public void setMatchScore(Double matchScore) {
        this.matchScore = matchScore;
    }

    public String getFallbackReason() {
        return fallbackReason;
    }

    public void setFallbackReason(String fallbackReason) {
        this.fallbackReason = fallbackReason;
    }

    public String getProvider() {
        return provider;
    }

    public void setProvider(String provider) {
        this.provider = provider;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public LocalDateTime getAnalyzedAt() {
        return analyzedAt;
    }

    public void setAnalyzedAt(LocalDateTime analyzedAt) {
        this.analyzedAt = analyzedAt;
    }
}
