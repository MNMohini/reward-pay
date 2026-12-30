package com.rewardpay.payout;

/** Payment provider ka contract. Naya provider jodna ho to bas isko implement karein. */
public interface PayoutGateway {
    enum State { PROCESSING, PAID, FAILED }

    record Order(String idempotencyKey, String reference, String name, String mobile,
                 String upiId, long amountPaise) {
    }

    record Result(State state, String gatewayId, String utr, String message) {
    }

    /** Result pata nahi (timeout, 5xx). Paisa gaya bhi ho sakta hai, isliye FAILED nahi maante. */
    class OutcomeUnknownException extends RuntimeException {
        public OutcomeUnknownException(String message) {
            super(message);
        }
    }

    String name();

    boolean testMode();

    /** Same idempotencyKey ke saath dobara call karna safe hona chahiye. */
    Result send(Order order);

    Result status(String gatewayId);
}
