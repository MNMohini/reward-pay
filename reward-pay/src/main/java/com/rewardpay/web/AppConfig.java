package com.rewardpay.web;

import com.rewardpay.payout.MockPayoutGateway;
import com.rewardpay.payout.PayoutGateway;
import com.rewardpay.payout.RazorpayXGateway;
import com.rewardpay.sms.ConsoleSmsSender;
import com.rewardpay.sms.SmsSender;
import java.time.Clock;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AppConfig {
    @Bean
    public Clock clock() {
        return Clock.system(ZoneId.of("Asia/Kolkata"));
    }

    /** Live jaane se pehle yahan apne SMS provider ka SmsSender lagayein. */
    @Bean
    public SmsSender smsSender() {
        return new ConsoleSmsSender();
    }

    @Bean
    public PayoutGateway payoutGateway(@Value("${reward.payout.gateway:mock}") String gateway,
                                       @Value("${reward.razorpayx.base-url:}") String baseUrl,
                                       @Value("${reward.razorpayx.key-id:}") String keyId,
                                       @Value("${reward.razorpayx.key-secret:}") String keySecret,
                                       @Value("${reward.razorpayx.account-number:}") String accountNumber) {
        return switch (gateway) {
            case "mock" -> new MockPayoutGateway();
            case "razorpayx" -> new RazorpayXGateway(baseUrl, keyId, keySecret, accountNumber);
            default -> throw new IllegalStateException("Unknown PAYOUT_GATEWAY: " + gateway);
        };
    }
}
