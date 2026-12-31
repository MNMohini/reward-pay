package com.rewardpay.sms;

import java.util.logging.Logger;




/** Sirf development: OTP ko SMS ki jagah server log mein likhta hai. */
public class ConsoleSmsSender implements SmsSender {
    private static final Logger LOG = Logger.getLogger(ConsoleSmsSender.class.getName());


    @Override
    public void sendOtp(String mobile, String otp) {
        LOG.info("[DEV SMS] to=" + mobile + " OTP=" + otp);
    }
}
