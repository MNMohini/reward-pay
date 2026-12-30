package com.rewardpay.payout;

/**
 * Test gateway: koi paisa nahi jaata.
 * fail@...    -> payout fail
 * pending@... -> pehle PROCESSING, "Check status" par PAID
 */
public class MockPayoutGateway implements PayoutGateway {
    @Override
    public String name() {
        return "mock";
    }

    @Override
    public boolean testMode() {
        return true;
    }

    @Override
    public Result send(Order order) {
        String id = "mock_" + order.idempotencyKey();
        if (order.upiId().startsWith("fail@")) {
            return new Result(State.FAILED, id, null, "Test: UPI ID not found");
        }
        if (order.upiId().startsWith("pending@")) {
            return new Result(State.PROCESSING, id, null, "Test: waiting for bank");
        }
        return status(id);
    }

    @Override
    public Result status(String gatewayId) {
        return new Result(State.PAID, gatewayId, "TEST" + Math.abs((long) gatewayId.hashCode()), null);
    }
}
