package com.rewardpay.service;

import com.rewardpay.core.BusinessException;
import com.rewardpay.core.Inputs;
import com.rewardpay.core.Model.Campaign;
import com.rewardpay.core.Model.RewardCode;
import com.rewardpay.core.Secrets;
import com.rewardpay.data.AdminRepository;
import com.rewardpay.data.RewardRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class CampaignService {
    private static final int MAX_CODES = 10_000;
    private static final int MAX_RUPEES = 10_000;

    private final RewardRepository rewards;
    private final AdminRepository admins;
    private final TransactionTemplate tx;
    private final Clock clock;

    public CampaignService(RewardRepository rewards, AdminRepository admins, TransactionTemplate tx, Clock clock) {
        this.rewards = rewards;
        this.admins = admins;
        this.tx = tx;
        this.clock = clock;
    }

    public List<Map<String, Object>> list() {
        return rewards.campaignList();
    }

    public long create(String rawName, String startsOn, String endsOn, int maxPerMobile, String admin) {
        String name = Inputs.text(rawName, "Campaign name", 120);
        LocalDate from = date(startsOn);
        LocalDate to = date(endsOn);
        if (to.isBefore(from)) {
            throw BusinessException.invalid("End date must be on or after the start date.");
        }
        range(maxPerMobile, 1, 1000, "Claims per mobile");
        long id = rewards.insertCampaign(name, from, to, maxPerMobile, now());
        admins.audit(admin, "CREATE_CAMPAIGN", "campaign " + id, name, now());
        return id;
    }

    public void setActive(long id, boolean active, String admin) {
        get(id);
        rewards.setCampaignActive(id, active);
        admins.audit(admin, active ? "RESUME_CAMPAIGN" : "PAUSE_CAMPAIGN", "campaign " + id, null, now());
    }

    public void generateCodes(long id, int count, int amountRupees, String admin) {
        get(id);
        range(count, 1, MAX_CODES, "Number of codes");
        range(amountRupees, 1, MAX_RUPEES, "Amount");
        Set<String> codes = new LinkedHashSet<>();
        while (codes.size() < count) {
            codes.add(Secrets.readable(Secrets.CODE_LENGTH));
        }
        tx.execute(s -> {
            rewards.insertCodes(id, new ArrayList<>(codes), amountRupees * 100L, now());
            admins.audit(admin, "GENERATE_CODES", "campaign " + id, count + " x Rs " + amountRupees, now());
            return null;
        });
    }

    public List<RewardCode> codes(long id, String admin) {
        get(id);
        admins.audit(admin, "EXPORT_CODES", "campaign " + id, null, now());
        return rewards.codes(id);
    }

    private Campaign get(long id) {
        return rewards.campaign(id).orElseThrow(() -> BusinessException.notFound("Campaign not found."));
    }

    private static LocalDate date(String raw) {
        try {
            return LocalDate.parse(raw == null ? "" : raw);
        } catch (DateTimeParseException e) {
            throw BusinessException.invalid("Choose a start date and an end date.");
        }
    }

    private static void range(int value, int min, int max, String label) {
        if (value < min || value > max) {
            throw BusinessException.invalid(label + " must be between " + min + " and " + max + ".");
        }
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }
}
