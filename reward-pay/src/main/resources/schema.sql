-- Amount hamesha paise mein (BIGINT). Time hamesha IST, application se aata hai.

CREATE TABLE IF NOT EXISTS campaign (
  id             BIGINT AUTO_INCREMENT PRIMARY KEY,
  name           VARCHAR(120) NOT NULL,
  starts_on      DATE NOT NULL,
  ends_on        DATE NOT NULL,
  max_per_mobile INT NOT NULL,
  active         BOOLEAN NOT NULL,
  created_at     DATETIME NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS reward_code (
  id           BIGINT AUTO_INCREMENT PRIMARY KEY,
  campaign_id  BIGINT NOT NULL,
  code         VARCHAR(16) CHARACTER SET ascii NOT NULL,
  amount_paise BIGINT NOT NULL,
  used         BOOLEAN NOT NULL,
  created_at   DATETIME NOT NULL,
  UNIQUE KEY uk_code (code),
  CONSTRAINT fk_code_campaign FOREIGN KEY (campaign_id) REFERENCES campaign (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS otp_challenge (
  id               CHAR(32) CHARACTER SET ascii PRIMARY KEY,
  code_id          BIGINT NOT NULL,
  mobile           CHAR(10) CHARACTER SET ascii NOT NULL,
  otp_hash         CHAR(64) CHARACTER SET ascii NOT NULL,
  attempts         INT NOT NULL,
  claim_token_hash CHAR(64) CHARACTER SET ascii NULL,
  created_at       DATETIME NOT NULL,
  expires_at       DATETIME NOT NULL,
  UNIQUE KEY uk_claim_token (claim_token_hash),
  KEY ix_otp_mobile (mobile, created_at),
  KEY ix_otp_code (code_id, created_at),
  CONSTRAINT fk_otp_code FOREIGN KEY (code_id) REFERENCES reward_code (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- UNIQUE(code_id): ek code se do claim database level par bhi namumkin
CREATE TABLE IF NOT EXISTS claim (
  id           BIGINT AUTO_INCREMENT PRIMARY KEY,
  reference    VARCHAR(16) CHARACTER SET ascii NOT NULL,
  code_id      BIGINT NOT NULL,
  campaign_id  BIGINT NOT NULL,
  mobile       CHAR(10) CHARACTER SET ascii NOT NULL,
  name         VARCHAR(80) NOT NULL,
  upi_id       VARCHAR(120) NOT NULL,
  amount_paise BIGINT NOT NULL,
  status       VARCHAR(12) NOT NULL,
  note         VARCHAR(255) NULL,
  created_at   DATETIME NOT NULL,
  updated_at   DATETIME NOT NULL,
  UNIQUE KEY uk_reference (reference),
  UNIQUE KEY uk_claim_code (code_id),
  KEY ix_claim_status (status, id),
  KEY ix_claim_mobile (campaign_id, mobile),
  CONSTRAINT fk_claim_code FOREIGN KEY (code_id) REFERENCES reward_code (id),
  CONSTRAINT fk_claim_campaign FOREIGN KEY (campaign_id) REFERENCES campaign (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Har payment attempt ki ek row. idempotency_key hi double payment rokti hai.
CREATE TABLE IF NOT EXISTS payout (
  id              BIGINT AUTO_INCREMENT PRIMARY KEY,
  claim_id        BIGINT NOT NULL,
  idempotency_key CHAR(36) CHARACTER SET ascii NOT NULL,
  gateway         VARCHAR(20) NOT NULL,
  gateway_id      VARCHAR(64) NULL,
  utr             VARCHAR(64) NULL,
  state           VARCHAR(12) NOT NULL,
  message         VARCHAR(255) NULL,
  created_at      DATETIME NOT NULL,
  updated_at      DATETIME NOT NULL,
  UNIQUE KEY uk_idem (idempotency_key),
  KEY ix_payout_claim (claim_id, id),
  CONSTRAINT fk_payout_claim FOREIGN KEY (claim_id) REFERENCES claim (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS admin_user (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  username      VARCHAR(60) NOT NULL,
  password_hash VARCHAR(200) NOT NULL,
  failed_logins INT NOT NULL,
  locked_until  DATETIME NULL,
  UNIQUE KEY uk_username (username)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS admin_session (
  token_hash CHAR(64) CHARACTER SET ascii PRIMARY KEY,
  admin_id   BIGINT NOT NULL,
  expires_at DATETIME NOT NULL,
  CONSTRAINT fk_session_admin FOREIGN KEY (admin_id) REFERENCES admin_user (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS audit_log (
  id         BIGINT AUTO_INCREMENT PRIMARY KEY,
  username   VARCHAR(60) NOT NULL,
  action     VARCHAR(40) NOT NULL,
  target     VARCHAR(60) NOT NULL,
  detail     VARCHAR(255) NULL,
  created_at DATETIME NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
