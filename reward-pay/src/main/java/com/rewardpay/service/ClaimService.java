package com.rewardpay.service;

import com.rewardpay.core.BusinessException;
import com.rewardpay.core.Inputs;
import com.rewardpay.core.Model.Campaign;
import com.rewardpay.core.Model.Claim;
import com.rewardpay.core.Model.OtpChallenge;
import com.rewardpay.core.Model.RewardCode;
import com.rewardpay.core.Secrets;
import com.rewardpay.data.ClaimRepository;
import com.rewardpay.data.RewardRepository;
import com.rewardpay.sms.SmsSender;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Public flow: code + mobile -> OTP -> UPI details -> claim. */
@Service
public class ClaimService {
    private static final int OTP_MINUTES = 5;
    private static final int OTP_ATTEMPTS = 5;
    private static final int OTP_WAIT_SECONDS = 45;
    private static final int OTP_PER_MOBILE_HOUR = 5;
    private static final int OTP_PER_CODE_DAY = 10;
    private static final int CLAIM_MINUTES = 15;

    private final RewardRepository rewards;
    private final ClaimRepository claims;
    private final SmsSender sms;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final String secret;

    public ClaimService(RewardRepository rewards, ClaimRepository claims, SmsSender sms, TransactionTemplate tx,
                        Clock clock, @Value("${reward.secret:}") String secret) {
        this.rewards = rewards;
        this.claims = claims;
        this.sms = sms;
        this.tx = tx;
        this.clock = clock;
        this.secret = secret.isBlank() ? Secrets.hexToken(32) : secret;
    }

    public record Started(String challengeId, int resendAfterSeconds) {
    }

    public record Verified(String claimToken, String campaign, long amountPaise) {
    }

    /** SMS sirf valid, unused code par jaata hai, isliye koi form se random numbers ko SMS nahi bhej sakta. */
    public Started start(String rawCode, String rawMobile) {
        String mobile = Inputs.mobile(rawMobile);
        RewardCode code = rewards.codeByValue(Inputs.code(rawCode))
                .orElseThrow(() -> BusinessException.notFound("This code is not valid. Check it and try again."));
        requireClaimable(code, rewards.campaign(code.campaignId()).orElseThrow(), mobile);

        LocalDateTime now = LocalDateTime.now(clock);
        String otp = Secrets.otp();
        String id = Secrets.hexToken(16);
        tx.execute(s -> {
            rewards.lockCode(code.id());
            if (rewards.otpCountForMobile(mobile, now.minusSeconds(OTP_WAIT_SECONDS)) > 0) {
                throw BusinessException.tooMany("OTP already sent. Wait " + OTP_WAIT_SECONDS + " seconds before asking again.");
            }
            if (rewards.otpCountForMobile(mobile, now.minusHours(1)) >= OTP_PER_MOBILE_HOUR
                    || rewards.otpCountForCode(code.id(), now.minusDays(1)) >= OTP_PER_CODE_DAY) {
                throw BusinessException.tooMany("Too many OTP requests. Try again later.");
            }
            rewards.insertOtp(id, code.id(), mobile, Secrets.hmac(secret, id + otp), now, now.plusMinutes(OTP_MINUTES));
            return null;
        });
        sms.sendOtp(mobile, otp);
        return new Started(id, OTP_WAIT_SECONDS);
    }

    public Verified verify(String challengeId, String otp) {
        String id = challengeId == null ? "" : challengeId;
        LocalDateTime now = LocalDateTime.now(clock);
        if (!rewards.takeOtpAttempt(id, OTP_ATTEMPTS, now)) {
            throw BusinessException.invalid("This OTP has expired. Ask for a new one.");
        }
        OtpChallenge challenge = rewards.otp(id).orElseThrow();
        String entered = otp == null ? "" : otp.trim();
        if (!Secrets.same(challenge.otpHash(), Secrets.hmac(secret, id + entered))) {
            throw BusinessException.invalid("That OTP is not correct. Check the SMS and try again.");
        }
        String token = Secrets.hexToken(32);
        if (!rewards.setClaimToken(id, Secrets.sha256(token), now.plusMinutes(CLAIM_MINUTES))) {
            throw BusinessException.invalid("This OTP has already been used. Ask for a new one.");
        }
        RewardCode code = rewards.code(challenge.codeId()).orElseThrow();
        return new Verified(token, rewards.campaign(code.campaignId()).orElseThrow().name(), code.amountPaise());
    }

    public Claim claim(String token, String rawName, String rawUpi) {
        String name = Inputs.name(rawName);
        String upi = Inputs.upi(rawUpi);
        LocalDateTime now = LocalDateTime.now(clock);
        OtpChallenge challenge = rewards.otpByClaimToken(Secrets.sha256(token == null ? "" : token))
                .filter(c -> c.expiresAt().isAfter(now))
                .orElseThrow(() -> BusinessException.invalid("Your session has expired. Start again with your code."));
        String reference = "RW" + Secrets.readable(10);
        tx.execute(s -> {
            // Pehle dono rows lock, phir count: ek code ya ek mobile se parallel claims line mein lagte hain
            RewardCode code = rewards.lockCode(challenge.codeId()).orElseThrow();
            Campaign campaign = rewards.lockCampaign(code.campaignId()).orElseThrow();
            requireClaimable(code, campaign, challenge.mobile());
            claims.insert(reference, code.id(), campaign.id(), challenge.mobile(), name, upi, code.amountPaise(), now);
            rewards.markUsed(code.id());
            return null;
        });
        return claims.byReference(reference, challenge.mobile()).orElseThrow();
    }

    public Claim status(String rawReference, String rawMobile) {
        String reference = rawReference == null ? "" : rawReference.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
        return claims.byReference(reference, Inputs.mobile(rawMobile))
                .orElseThrow(() -> BusinessException.notFound("No claim found for this reference and mobile number."));
    }

    private void requireClaimable(RewardCode code, Campaign campaign, String mobile) {
        if (code.used()) {
            throw BusinessException.conflict("This code has already been used.");
        }
        if (!campaign.openOn(LocalDateTime.now(clock).toLocalDate())) {
            throw BusinessException.conflict("This offer is not open right now.");
        }
        if (claims.countForMobile(campaign.id(), mobile) >= campaign.maxPerMobile()) {
            throw BusinessException.conflict("This mobile number has reached the claim limit for this offer.");
        }
    }
}
