package com.rewardpay.payout;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

/** RazorpayX composite payout API (UPI). Server IP ko RazorpayX dashboard mein allowlist karna zaroori hai. */
public class RazorpayXGateway implements PayoutGateway {
    private final RestTemplate http;
    private final String baseUrl;
    private final String keyId;
    private final String auth;
    private final String accountNumber;

    public RazorpayXGateway(String baseUrl, String keyId, String keySecret, String accountNumber) {
        if (keyId.isBlank() || keySecret.isBlank() || accountNumber.isBlank()) {
            throw new IllegalStateException(
                    "PAYOUT_GATEWAY=razorpayx needs RAZORPAYX_KEY_ID, RAZORPAYX_KEY_SECRET and RAZORPAYX_ACCOUNT_NUMBER");
        }
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5_000);
        factory.setReadTimeout(20_000);
        this.http = new RestTemplate(factory);
        this.baseUrl = baseUrl;
        this.keyId = keyId;
        this.accountNumber = accountNumber;
        this.auth = "Basic " + Base64.getEncoder()
                .encodeToString((keyId + ":" + keySecret).getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public String name() {
        return "razorpayx";
    }

    @Override
    public boolean testMode() {
        return keyId.startsWith("rzp_test_");
    }

    @Override
    public Result send(Order o) {
        Map<String, Object> contact = new LinkedHashMap<>();
        contact.put("name", o.name());
        contact.put("contact", o.mobile());
        contact.put("type", "customer");
        Map<String, Object> fund = new LinkedHashMap<>();
        fund.put("account_type", "vpa");
        fund.put("vpa", Map.of("address", o.upiId()));
        fund.put("contact", contact);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("account_number", accountNumber);
        body.put("amount", o.amountPaise());
        body.put("currency", "INR");
        body.put("mode", "UPI");
        body.put("purpose", "cashback");
        body.put("fund_account", fund);
        body.put("queue_if_low_balance", false);
        body.put("reference_id", o.reference());
        body.put("narration", "Reward payout");

        HttpHeaders headers = headers();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-Payout-Idempotency", o.idempotencyKey());
        try {
            return parse(http.exchange(baseUrl + "/v1/payouts", HttpMethod.POST,
                    new HttpEntity<Object>(body, headers), Map.class).getBody());
        } catch (HttpClientErrorException e) {
            int code = e.getStatusCode().value();
            if (code == 408 || code == 409 || code == 429) {
                throw new OutcomeUnknownException("Gateway busy (HTTP " + code + ")");
            }
            return new Result(State.FAILED, null, null, "Gateway refused the request (HTTP " + code + "): "
                    + e.getResponseBodyAsString());
        } catch (RestClientException e) {
            throw new OutcomeUnknownException("No clear reply from gateway");
        }
    }

    @Override
    public Result status(String gatewayId) {
        try {
            return parse(http.exchange(baseUrl + "/v1/payouts/" + gatewayId, HttpMethod.GET,
                    new HttpEntity<Object>(headers()), Map.class).getBody());
        } catch (RestClientException e) {
            throw new OutcomeUnknownException("Could not read status from gateway");
        }
    }

    private HttpHeaders headers() {
        HttpHeaders headers = new HttpHeaders();
        headers.set("Authorization", auth);
        return headers;
    }

    private static Result parse(Map<?, ?> body) {
        if (body == null || body.get("id") == null) {
            throw new OutcomeUnknownException("Unexpected reply from gateway");
        }
        String status = String.valueOf(body.get("status"));
        State state = switch (status) {
            case "processed" -> State.PAID;
            case "rejected", "cancelled", "failed", "reversed" -> State.FAILED;
            default -> State.PROCESSING;
        };
        String message = text(body.get("failure_reason"));
        if (message == null && body.get("status_details") instanceof Map<?, ?> details) {
            message = text(details.get("description"));
        }
        return new Result(state, text(body.get("id")), text(body.get("utr")),
                state == State.PAID ? null : message == null ? "Gateway status: " + status : message);
    }

    private static String text(Object value) {
        return value == null || value.toString().isBlank() ? null : value.toString();
    }
}
