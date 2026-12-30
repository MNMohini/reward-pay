package com.rewardpay.sms;

/** Apne SMS provider (DLT approved template) ke liye isko implement karein. */
public interface SmsSender {
    void sendOtp(String mobile, String otp);
}
