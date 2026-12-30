package com.rewardpay.service;

import com.rewardpay.core.BusinessException;
import com.rewardpay.core.ClaimStatus;
import com.rewardpay.core.Inputs;
import com.rewardpay.core.Model.Claim;
import com.rewardpay.core.Model.Payout;
import com.rewardpay.data.AdminRepository;
import com.rewardpay.data.ClaimRepository;
import com.rewardpay.payout.PayoutGateway;
import com.rewardpay.payout.PayoutGateway.Order;
import com.rewardpay.payout.PayoutGateway.OutcomeUnknownException;
import com.rewardpay.payout.PayoutGateway.Result;
import com.rewardpay.payout.PayoutGateway.State;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Double payment se bachne ke niyam:
 * 1. PENDING/FAILED -> PROCESSING ek atomic UPDATE hai; do click mein se ek hi jeetta hai.
 * 2. idempotency key gateway call se PEHLE commit hoti hai; app crash ho to bhi wahi key dobara jaati hai.
 * 3. Result pata na ho to claim PROCESSING mein rehta hai. Nayi key tabhi banti hai jab claim pakka FAILED ho.
 */
@Service
public class PayoutService {
    private static final int MARK_FAILED_AFTER_MINUTES = 5;

    private final ClaimRepository claims;
    private final AdminRepository admins;
    private final PayoutGateway gateway;
    private final TransactionTemplate tx;
    private final Clock clock;

    public PayoutService(ClaimRepository claims, AdminRepository admins, PayoutGateway gateway,
                         TransactionTemplate tx, Clock clock) {
        this.claims = claims;
        this.admins = admins;
        this.gateway = gateway;
        this.tx = tx;
        this.clock = clock;
    }

    public Claim approve(long id, String admin) {
        Claim before = get(id);
        if (before.status() != ClaimStatus.PENDING && before.status() != ClaimStatus.FAILED) {
            throw changed();
        }
        LocalDateTime now = now();
        tx.execute(s -> {
            if (!claims.move(id, before.status(), ClaimStatus.PROCESSING, null, now)) {
                throw changed();
            }
            claims.insertPayout(id, UUID.randomUUID().toString(), gateway.name(), now);
            admins.audit(admin, "APPROVE", before.reference(), "from " + before.status(), now);
            return null;
        });
        return send(id, true);
    }

    /** PROCESSING claim ka result gateway se poochta hai. */
    public Claim refresh(long id) {
        requireProcessing(get(id));
        Payout payout = claims.latestPayout(id).orElseThrow();
        if (payout.gatewayId() == null) {
            return send(id, false);
        }
        try {
            return save(id, payout, gateway.status(payout.gatewayId()));
        } catch (OutcomeUnknownException e) {
            return unknown(id, e.getMessage());
        }
    }

    public Claim reject(long id, String rawReason, String admin) {
        String reason = Inputs.text(rawReason, "Reason", 200);
        Claim claim = get(id);
        if ((claim.status() != ClaimStatus.PENDING && claim.status() != ClaimStatus.FAILED)
                || !claims.move(id, claim.status(), ClaimStatus.REJECTED, reason, now())) {
            throw changed();
        }
        admins.audit(admin, "REJECT", claim.reference(), reason, now());
        return get(id);
    }

    /** Aakhri upay: admin ne gateway dashboard par dekh liya ki paisa nahi gaya. */
    public Claim markFailed(long id, String rawReason, String admin) {
        String reason = Inputs.text(rawReason, "Reason", 200);
        Claim claim = get(id);
        requireProcessing(claim);
        if (claim.updatedAt().isAfter(now().minusMinutes(MARK_FAILED_AFTER_MINUTES))) {
            throw BusinessException.conflict("Payment may still be running. Wait " + MARK_FAILED_AFTER_MINUTES
                    + " minutes after the last update, then try again.");
        }
        if (!claims.move(id, ClaimStatus.PROCESSING, ClaimStatus.FAILED, reason, now())) {
            throw changed();
        }
        admins.audit(admin, "MARK_FAILED", claim.reference(), reason, now());
        return get(id);
    }

    public Claim changeUpi(long id, String rawUpi, String admin) {
        String upi = Inputs.upi(rawUpi);
        Claim claim = get(id);
        if (!claims.changeUpi(id, upi, now())) {
            throw changed();
        }
        admins.audit(admin, "CHANGE_UPI", claim.reference(), claim.upiId() + " -> " + upi, now());
        return get(id);
    }

    private Claim send(long id, boolean firstAttempt) {
        Claim c = get(id);
        Payout payout = claims.latestPayout(id).orElseThrow();
        try {
            Result result = gateway.send(new Order(payout.idempotencyKey(), c.reference(), c.name(), c.mobile(),
                    c.upiId(), c.amountPaise()));
            if (!firstAttempt && result.state() == State.FAILED && result.gatewayId() == null) {
                // Pehla request shayad pahunch chuka tha; is refusal se uska result pata nahi chalta
                return unknown(id, result.message());
            }
            return save(id, payout, result);
        } catch (OutcomeUnknownException e) {
            return unknown(id, e.getMessage());
        }
    }

    private Claim save(long id, Payout payout, Result result) {
        LocalDateTime now = now();
        tx.execute(s -> {
            claims.savePayout(payout.id(), result, now);
            ClaimStatus to = ClaimStatus.valueOf(result.state().name());
            boolean moved = claims.move(id, ClaimStatus.PROCESSING, to, result.message(), now);
            if (!moved && to == ClaimStatus.PAID) {
                // Admin ne beech mein Mark failed kiya, par paisa chala gaya: PAID hi sach hai
                claims.move(id, ClaimStatus.FAILED, ClaimStatus.PAID, null, now);
            }
            return null;
        });
        return get(id);
    }

    private Claim unknown(long id, String message) {
        claims.move(id, ClaimStatus.PROCESSING, ClaimStatus.PROCESSING, "Result not confirmed: " + message, now());
        return get(id);
    }

    private Claim get(long id) {
        return claims.byId(id).orElseThrow(() -> BusinessException.notFound("Claim not found."));
    }

    private static void requireProcessing(Claim claim) {
        if (claim.status() != ClaimStatus.PROCESSING) {
            throw changed();
        }
    }

    private static BusinessException changed() {
        return BusinessException.conflict("This claim's status has changed. Reload the list.");
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }
}
