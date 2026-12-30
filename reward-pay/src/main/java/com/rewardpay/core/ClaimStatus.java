package com.rewardpay.core;

/**
 * PENDING    -> admin approval baaki
 * PROCESSING -> gateway ko bheja gaya, final result baaki
 * PAID / FAILED / REJECTED -> FAILED ko dobara approve kar sakte hain
 */
public enum ClaimStatus {
    PENDING, PROCESSING, PAID, FAILED, REJECTED
}
