package com.rewardpay.web;

import com.rewardpay.core.ClaimStatus;
import com.rewardpay.core.Inputs;
import com.rewardpay.core.Model.Claim;
import com.rewardpay.payout.PayoutGateway;
import com.rewardpay.service.ClaimService;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/public")
public class PublicController {
    public record StartRequest(String code, String mobile) {
    }

    public record VerifyRequest(String challengeId, String otp) {
    }

    public record ClaimRequest(String claimToken, String name, String upiId) {
    }

    public record StatusRequest(String reference, String mobile) {
    }

    private final ClaimService service;
    private final Map<String, Object> config;

    public PublicController(ClaimService service, PayoutGateway gateway,
                            @Value("${reward.brand:Reward Pay}") String brand,
                            @Value("${reward.support:}") String support) {
        this.service = service;
        this.config = Map.of("brand", brand, "support", support, "testMode", gateway.testMode());
    }

    @GetMapping("/config")
    public Map<String, Object> config() {
        return config;
    }

    @PostMapping("/start")
    public ClaimService.Started start(@RequestBody StartRequest r) {
        return service.start(r.code(), r.mobile());
    }

    @PostMapping("/verify")
    public ClaimService.Verified verify(@RequestBody VerifyRequest r) {
        return service.verify(r.challengeId(), r.otp());
    }

    @PostMapping("/claim")
    public Map<String, Object> claim(@RequestBody ClaimRequest r) {
        return view(service.claim(r.claimToken(), r.name(), r.upiId()));
    }

    @PostMapping("/status")
    public Map<String, Object> status(@RequestBody StatusRequest r) {
        return view(service.status(r.reference(), r.mobile()));
    }

    /** Public ko sirf zaroori baat: gateway ke andar ke error message nahi jaate. */
    private static Map<String, Object> view(Claim c) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("reference", c.reference());
        out.put("campaign", c.campaignName());
        out.put("amountPaise", c.amountPaise());
        out.put("upiId", Inputs.maskUpi(c.upiId()));
        out.put("status", c.status().name());
        out.put("utr", c.status() == ClaimStatus.PAID ? c.utr() : null);
        out.put("reason", c.status() == ClaimStatus.REJECTED ? c.note() : null);
        return out;
    }
}
