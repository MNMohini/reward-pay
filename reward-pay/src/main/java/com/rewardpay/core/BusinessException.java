package com.rewardpay.core;

/** User ko dikhane layak error. httpStatus web layer use karti hai. */
public class BusinessException extends RuntimeException {
    private final int httpStatus;

    public BusinessException(int httpStatus, String message) {
        super(message);
        this.httpStatus = httpStatus;
    }

    public int httpStatus() {
        return httpStatus;
    }

    public static BusinessException invalid(String message) {
        return new BusinessException(400, message);
    }

    public static BusinessException conflict(String message) {
        return new BusinessException(409, message);
    }

    public static BusinessException notFound(String message) {
        return new BusinessException(404, message);
    }

    public static BusinessException tooMany(String message) {
        return new BusinessException(429, message);
    }
}
