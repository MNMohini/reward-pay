package com.rewardpay.core;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** Database rows ke immutable records. */
public final class Model {
    private Model() {
    }

    public record Campaign(long id, String name, LocalDate startsOn, LocalDate endsOn,
                           int maxPerMobile, boolean active) {
        public boolean openOn(LocalDate day) {
            return active && !day.isBefore(startsOn) && !day.isAfter(endsOn);
        }
    }

    public record RewardCode(long id, long campaignId, String code, long amountPaise, boolean used) {
    }

    public record OtpChallenge(String id, long codeId, String mobile, String otpHash, LocalDateTime expiresAt) {
    }

    public record Claim(long id, String reference, long codeId, long campaignId, String campaignName,
                        String mobile, String name, String upiId, long amountPaise, ClaimStatus status,
                        String note, String utr, LocalDateTime createdAt, LocalDateTime updatedAt) {
    }

    public record Payout(long id, long claimId, String idempotencyKey, String gatewayId) {
    }

    public record Admin(long id, String username, String passwordHash, LocalDateTime lockedUntil) {
    }
}
