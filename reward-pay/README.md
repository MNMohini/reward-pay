# Reward Pay

Reward claim aur UPI payout microsite. Java 17+, Spring Boot 4.1.4, JDBC, MySQL 8.

| Page | URL |
|---|---|
| Claim page | `http://localhost:8080/` (QR link: `/?code=XXXX-XXXX-XXXX`) |
| Admin | `http://localhost:8080/admin.html` |

## Chalana

1. MySQL: `docker compose up -d`, ya apne MySQL mein:
   ```sql
   CREATE DATABASE rewardpay CHARACTER SET utf8mb4;
   CREATE USER 'rewardpay'@'%' IDENTIFIED BY 'rewardpay_local';
   GRANT ALL ON rewardpay.* TO 'rewardpay'@'%';
   ```
2. App: `mvn spring-boot:run` (tables apne aap banti hain)
3. Admin password pehli baar log mein aata hai: `First admin created. username=admin password=...`
   Apna rakhna ho to pehle start se pehle `ADMIN_PASSWORD` set karein (kam se kam 10 characters).
4. Admin mein campaign banayein, codes add karein, CSV download karein, phir claim page par code daalein.
   OTP server log mein `[DEV SMS]` ke saath dikhega.

Browser HTTP localhost par sign-in na rakhe (jaise Safari), to local ke liye `COOKIE_SECURE=false`.

## Test payouts

Default gateway `mock` hai, koi paisa nahi jaata. UPI ID se result chunein:
`fail@upi` fail hota hai, `pending@upi` Processing mein jaata hai, baaki sab Paid.

## Environment variables

| Variable | Kaam |
|---|---|
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | MySQL |
| `ADMIN_USERNAME`, `ADMIN_PASSWORD` | Pehla admin (sirf khaali database par) |
| `REWARD_BRAND`, `REWARD_SUPPORT` | Page par naam aur helpline |
| `REWARD_SECRET` | OTP hashing key. Ek se zyada server hon to sab par same rakhein |
| `PAYOUT_GATEWAY` | `mock` ya `razorpayx` |
| `RAZORPAYX_KEY_ID`, `RAZORPAYX_KEY_SECRET`, `RAZORPAYX_ACCOUNT_NUMBER` | RazorpayX |

## Live jaane se pehle

- [ ] SMS: `SmsSender` implement karke `AppConfig.smsSender()` mein lagayein. Tab tak OTP log mein likha jaata hai.
- [ ] RazorpayX: pehle `rzp_test_` key se test karein, server ka IP dashboard mein allowlist karein.
- [ ] HTTPS lagayein aur `COOKIE_SECURE=true` rehne dein.
- [ ] Database ke default password badlein.
- [ ] Nginx/WAF par `/api/` ki rate limit lagayein.
- [ ] Reward par TDS aur data privacy (naam, mobile, UPI) apne CA/legal se confirm karein.

## Code

| Package | Kaam |
|---|---|
| `core` | Pure Java: records, validation, OTP, hashing |
| `service` | Business rules (`ClaimService`, `PayoutService`, `CampaignService`, `AdminAuth`) |
| `data` | SQL (JdbcTemplate) |
| `payout`, `sms` | Bahar ke provider, interface ke peeche |
| `web` | REST API aur config |

Payout ka result pata na chale (timeout) to claim **Processing** mein rehta hai. "Check status" usi
idempotency key se dobara poochta hai. "Mark failed" sirf tab karein jab gateway dashboard par
dekh liya ho ki paisa nahi gaya.
