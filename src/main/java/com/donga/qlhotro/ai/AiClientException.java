package com.donga.qlhotro.ai;

public class AiClientException extends RuntimeException {

    public enum ReasonCode {
        NOT_CONFIGURED,
        TIMEOUT,
        CONNECTION_ERROR,
        HTTP_ERROR,
        INVALID_RESPONSE
    }

    private final ReasonCode reasonCode;

    public AiClientException(ReasonCode reasonCode, String message) {
        super(message);
        this.reasonCode = reasonCode;
    }

    public AiClientException(ReasonCode reasonCode, String message, Throwable cause) {
        super(message, cause);
        this.reasonCode = reasonCode;
    }

    public ReasonCode getReasonCode() {
        return reasonCode;
    }
}
