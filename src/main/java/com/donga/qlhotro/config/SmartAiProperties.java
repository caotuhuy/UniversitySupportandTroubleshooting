package com.donga.qlhotro.config;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "smart.ai")
public class SmartAiProperties {

    private static final Logger log = LoggerFactory.getLogger(SmartAiProperties.class);

    private boolean enabled = true;
    private String provider = "gemini";
    private String endpoint = "https://generativelanguage.googleapis.com/v1beta/models";
    private String model = "gemini-2.0-flash";
    private String apiKey = "";
    private int timeoutMs = 10000;
    private double confidenceThreshold = 0.65;
    private int maxActiveWorkload = 8;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getProvider() {
        return provider;
    }

    public void setProvider(String provider) {
        this.provider = provider;
    }

    public String getEndpoint() {
        return endpoint;
    }

    public void setEndpoint(String endpoint) {
        this.endpoint = endpoint;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        if (apiKey == null) {
            this.apiKey = "";
            return;
        }
        String trimmed = apiKey.trim();
        if ((trimmed.startsWith("\"") && trimmed.endsWith("\""))
                || (trimmed.startsWith("'") && trimmed.endsWith("'"))) {
            if (trimmed.length() >= 2) {
                trimmed = trimmed.substring(1, trimmed.length() - 1).trim();
            }
        }
        this.apiKey = trimmed;
    }

    @PostConstruct
    public void logConfigurationStatus() {
        log.info("Smart Request AI Configuration -> enabled={}, provider={}, model={}, endpoint={}, apiKeyConfigured={}, timeoutMs={}, confidenceThreshold={}",
                enabled, provider, model, endpoint, isConfigured(), timeoutMs, confidenceThreshold);
    }

    public int getTimeoutMs() {
        return timeoutMs;
    }

    public void setTimeoutMs(int timeoutMs) {
        this.timeoutMs = timeoutMs;
    }

    public double getConfidenceThreshold() {
        return confidenceThreshold;
    }

    public void setConfidenceThreshold(double confidenceThreshold) {
        this.confidenceThreshold = confidenceThreshold;
    }

    public int getMaxActiveWorkload() {
        return maxActiveWorkload;
    }

    public void setMaxActiveWorkload(int maxActiveWorkload) {
        this.maxActiveWorkload = maxActiveWorkload;
    }

    public boolean isConfigured() {
        return enabled && apiKey != null && !apiKey.isBlank();
    }
}
