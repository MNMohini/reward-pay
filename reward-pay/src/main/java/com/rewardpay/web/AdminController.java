package com.rewardpay.web;

import com.rewardpay.core.BusinessException;
import com.rewardpay.core.ClaimStatus;
import com.rewardpay.core.Model.Claim;
import com.rewardpay.core.Model.RewardCode;
import com.rewardpay.data.ClaimRepository;
import com.rewardpay.service.AdminAuth;
import com.rewardpay.service.CampaignService;
import com.rewardpay.service.PayoutService;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Har method ki pehli line admin check hai. Write calls par X-Reward-Admin header bhi chahiye (CSRF). */
@RestController
@RequestMapping("/api/admin")
public class AdminController {
    private static final String COOKIE = "reward_admin";
    private static final String CSRF = "X-Reward-Admin";
    private static final int PAGE = 25;
    private static final int EXPORT_LIMIT = 50_000;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    public record LoginRequest(String username, String password) {
    }

    public record NoteRequest(String note) {
    }

    public record UpiRequest(String upiId) {
    }

    public record CampaignRequest(String name, String startsOn, String endsOn, int maxPerMobile) {
    }

    public record ActiveRequest(boolean active) {
    }

    public record CodesRequest(int count, int amountRupees) {
    }

    private final AdminAuth auth;
    private final PayoutService payouts;
    private final CampaignService campaigns;
    private final ClaimRepository claims;
    private final String cookieFlags;

    public AdminController(AdminAuth auth, PayoutService payouts, CampaignService campaigns, ClaimRepository claims,
                           @Value("${reward.cookie-secure:true}") boolean secure) {
        this.auth = auth;
        this.payouts = payouts;
        this.campaigns = campaigns;
        this.claims = claims;
        this.cookieFlags = "; Path=/api/admin; HttpOnly; SameSite=Strict" + (secure ? "; Secure" : "");
    }

    private String write(String token, String csrf) {
        if (csrf == null) {
            throw new BusinessException(403, "Request blocked.");
        }
        return auth.require(token);
    }

    // ---- session ----
    @PostMapping("/login")
    public ResponseEntity<Map<String, Object>> login(@RequestBody LoginRequest r) {
        String token = auth.login(r.username(), r.password());
        return ResponseEntity.ok()
                .header("Set-Cookie", COOKIE + "=" + token + "; Max-Age=" + AdminAuth.SESSION_HOURS * 3600 + cookieFlags)
                .body(Map.of("username", auth.require(token)));
    }

    @PostMapping("/logout")
    public ResponseEntity<Map<String, Object>> logout(@CookieValue(value = COOKIE, required = false) String token,
                                                      @RequestHeader(value = CSRF, required = false) String csrf) {
        write(token, csrf);
        auth.logout(token);
        return ResponseEntity.ok().header("Set-Cookie", COOKIE + "=; Max-Age=0" + cookieFlags).body(Map.of("ok", true));
    }

    @GetMapping("/me")
    public Map<String, Object> me(@CookieValue(value = COOKIE, required = false) String token) {
        return Map.of("username", auth.require(token));
    }

    // ---- claims ----
    @GetMapping("/claims")
    public Map<String, Object> list(@CookieValue(value = COOKIE, required = false) String token,
                                    @RequestParam(value = "status", defaultValue = "") String status,
                                    @RequestParam(value = "q", defaultValue = "") String q,
                                    @RequestParam(value = "page", defaultValue = "0") int page) {
        auth.require(token);
        ClaimStatus filter = filter(status);
        int offset = Math.max(0, Math.min(page, 100_000)) * PAGE;
        List<Map<String, Object>> rows = claims.search(filter, q, PAGE, offset).stream().map(AdminController::view).toList();
        return Map.of("rows", rows, "total", claims.count(filter, q), "pageSize", PAGE, "totals", claims.totals());
    }

    @PostMapping("/claims/{id}/approve")
    public Map<String, Object> approve(@CookieValue(value = COOKIE, required = false) String token,
                                       @RequestHeader(value = CSRF, required = false) String csrf,
                                       @PathVariable("id") long id) {
        return view(payouts.approve(id, write(token, csrf)));
    }

    @PostMapping("/claims/{id}/refresh")
    public Map<String, Object> refresh(@CookieValue(value = COOKIE, required = false) String token,
                                       @RequestHeader(value = CSRF, required = false) String csrf,
                                       @PathVariable("id") long id) {
        write(token, csrf);
        return view(payouts.refresh(id));
    }

    @PostMapping("/claims/{id}/reject")
    public Map<String, Object> reject(@CookieValue(value = COOKIE, required = false) String token,
                                      @RequestHeader(value = CSRF, required = false) String csrf,
                                      @PathVariable("id") long id, @RequestBody NoteRequest r) {
        return view(payouts.reject(id, r.note(), write(token, csrf)));
    }

    @PostMapping("/claims/{id}/mark-failed")
    public Map<String, Object> markFailed(@CookieValue(value = COOKIE, required = false) String token,
                                          @RequestHeader(value = CSRF, required = false) String csrf,
                                          @PathVariable("id") long id, @RequestBody NoteRequest r) {
        return view(payouts.markFailed(id, r.note(), write(token, csrf)));
    }

    @PostMapping("/claims/{id}/upi")
    public Map<String, Object> changeUpi(@CookieValue(value = COOKIE, required = false) String token,
                                         @RequestHeader(value = CSRF, required = false) String csrf,
                                         @PathVariable("id") long id, @RequestBody UpiRequest r) {
        return view(payouts.changeUpi(id, r.upiId(), write(token, csrf)));
    }

    @GetMapping("/claims-export")
    public ResponseEntity<byte[]> exportClaims(@CookieValue(value = COOKIE, required = false) String token,
                                               @RequestParam(value = "status", defaultValue = "") String status) {
        auth.require(token);
        StringBuilder csv = new StringBuilder("Reference,Campaign,Name,Mobile,UPI ID,Amount (Rs),Status,UTR,Note,Created,Updated\r\n");
        for (Claim c : claims.search(filter(status), "", EXPORT_LIMIT, 0)) {
            csv.append(row(c.reference(), c.campaignName(), c.name(), c.mobile(), c.upiId(), rupees(c.amountPaise()),
                    c.status().name(), c.utr(), c.note(), TIME.format(c.createdAt()), TIME.format(c.updatedAt())));
        }
        return csv("claims.csv", csv);
    }

    // ---- campaigns ----
    @GetMapping("/campaigns")
    public List<Map<String, Object>> campaigns(@CookieValue(value = COOKIE, required = false) String token) {
        auth.require(token);
        return campaigns.list();
    }

    @PostMapping("/campaigns")
    public Map<String, Object> create(@CookieValue(value = COOKIE, required = false) String token,
                                      @RequestHeader(value = CSRF, required = false) String csrf,
                                      @RequestBody CampaignRequest r) {
        String admin = write(token, csrf);
        return Map.of("id", campaigns.create(r.name(), r.startsOn(), r.endsOn(), r.maxPerMobile(), admin));
    }

    @PostMapping("/campaigns/{id}/active")
    public Map<String, Object> active(@CookieValue(value = COOKIE, required = false) String token,
                                      @RequestHeader(value = CSRF, required = false) String csrf,
                                      @PathVariable("id") long id, @RequestBody ActiveRequest r) {
        campaigns.setActive(id, r.active(), write(token, csrf));
        return Map.of("ok", true);
    }

    @PostMapping("/campaigns/{id}/codes")
    public Map<String, Object> codes(@CookieValue(value = COOKIE, required = false) String token,
                                     @RequestHeader(value = CSRF, required = false) String csrf,
                                     @PathVariable("id") long id, @RequestBody CodesRequest r) {
        campaigns.generateCodes(id, r.count(), r.amountRupees(), write(token, csrf));
        return Map.of("ok", true);
    }

    @GetMapping("/campaigns/{id}/codes-export")
    public ResponseEntity<byte[]> exportCodes(@CookieValue(value = COOKIE, required = false) String token,
                                              @PathVariable("id") long id) {
        String admin = auth.require(token);
        StringBuilder csv = new StringBuilder("Code,Amount (Rs),Used\r\n");
        for (RewardCode c : campaigns.codes(id, admin)) {
            csv.append(row(c.code().replaceAll("(.{4})(?=.)", "$1-"), rupees(c.amountPaise()), c.used() ? "Yes" : "No"));
        }
        return csv("campaign-" + id + "-codes.csv", csv);
    }

    // ---- helpers ----
    private static ClaimStatus filter(String status) {
        try {
            return status.isBlank() ? null : ClaimStatus.valueOf(status);
        } catch (IllegalArgumentException e) {
            throw BusinessException.invalid("Unknown status.");
        }
    }

    private static Map<String, Object> view(Claim c) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", c.id());
        out.put("reference", c.reference());
        out.put("campaign", c.campaignName());
        out.put("name", c.name());
        out.put("mobile", c.mobile());
        out.put("upiId", c.upiId());
        out.put("amountPaise", c.amountPaise());
        out.put("status", c.status().name());
        out.put("note", c.note());
        out.put("utr", c.utr());
        out.put("createdAt", TIME.format(c.createdAt()));
        return out;
    }

    private static String rupees(long paise) {
        return String.format("%d.%02d", paise / 100, paise % 100);
    }

    /** Excel formula injection rokne ke liye = + - @ se shuru hone wale cell ke aage ' lagta hai. */
    private static String row(String... cells) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < cells.length; i++) {
            String cell = cells[i] == null ? "" : cells[i];
            if (!cell.isEmpty() && "=+-@\t\r".indexOf(cell.charAt(0)) >= 0) {
                cell = "'" + cell;
            }
            out.append(i == 0 ? "" : ",").append('"').append(cell.replace("\"", "\"\"")).append('"');
        }
        return out.append("\r\n").toString();
    }

    private static ResponseEntity<byte[]> csv(String filename, StringBuilder body) {
        return ResponseEntity.ok()
                .header("Content-Type", "text/csv; charset=UTF-8")
                .header("Content-Disposition", "attachment; filename=\"" + filename + "\"")
                .header("Cache-Control", "no-store")
                .body(("\uFEFF" + body).getBytes(StandardCharsets.UTF_8));
    }
}
