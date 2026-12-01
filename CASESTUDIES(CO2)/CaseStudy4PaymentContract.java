import java.util.*;

/**
 * Case Study 4: E-Commerce Order Processing System - Contract Testing and Debugging
 * Aligned with Case_Study_4.pdf: PaymentProcessor, explicit result states,
 * three processors, shared contract tests, defect demonstration and idempotency.
 *
 * Compile: javac CaseStudy4PaymentContract.java
 * Run:     java CaseStudy4PaymentContract
 */
public class CaseStudy4PaymentContract {
    enum PaymentStatus { SUCCESS, FAILED, PENDING }

    record PaymentRequest(String requestId, String orderId, double amount,
                          String currency, String customerReference) {
        PaymentRequest {
            if (requestId == null || requestId.isBlank()
                    || orderId == null || orderId.isBlank()
                    || customerReference == null || customerReference.isBlank())
                throw new IllegalArgumentException("Request, order and customer references are required");
            if (!Double.isFinite(amount) || amount <= 0)
                throw new IllegalArgumentException("Amount must be positive and finite");
            if (currency == null || !currency.matches("[A-Z]{3}"))
                throw new IllegalArgumentException("Currency must be a three-letter uppercase code");
        }
    }

    record PaymentResult(PaymentStatus status, String transactionId,
                         double confirmedAmount, String message) {
        PaymentResult {
            Objects.requireNonNull(status);
            if (status == PaymentStatus.SUCCESS
                    && (transactionId == null || transactionId.isBlank()))
                throw new IllegalArgumentException("Successful payment needs a transaction ID");
            if (status != PaymentStatus.SUCCESS && transactionId != null)
                throw new IllegalArgumentException("Unsuccessful or pending payment cannot claim a transaction ID");
        }
    }

    interface PaymentProcessor {
        PaymentResult pay(PaymentRequest request);
        String processorName();
    }

    /**
     * In-memory idempotency store for this practical demonstration.
     * Production systems would persist this key with the payment transaction.
     */
    abstract static class AbstractPaymentProcessor implements PaymentProcessor {
        private final Map<String, PaymentResult> processedRequests = new HashMap<>();

        @Override public synchronized PaymentResult pay(PaymentRequest request) {
            Objects.requireNonNull(request, "Payment request is required");
            PaymentResult previous = processedRequests.get(request.requestId());
            if (previous != null) return previous; // retry does not charge twice
            PaymentResult result = processValidatedRequest(request);
            validateResult(request, result);
            processedRequests.put(request.requestId(), result);
            return result;
        }

        protected abstract PaymentResult processValidatedRequest(PaymentRequest request);

        protected PaymentResult success(PaymentRequest request, String channel) {
            return new PaymentResult(PaymentStatus.SUCCESS,
                    channel + "-" + UUID.randomUUID(), request.amount(), "Payment approved");
        }

        protected PaymentResult failed(PaymentRequest request, String reason) {
            return new PaymentResult(PaymentStatus.FAILED, null, 0, reason);
        }

        protected PaymentResult pending(PaymentRequest request, String reason) {
            return new PaymentResult(PaymentStatus.PENDING, null, 0, reason);
        }
    }

    static void validateResult(PaymentRequest request, PaymentResult result) {
        Objects.requireNonNull(result, "Processor must return a result");
        if (result.status() == PaymentStatus.SUCCESS
                && Math.abs(result.confirmedAmount() - request.amount()) > 0.0001)
            throw new IllegalStateException("Successful result must confirm the requested amount");
        if (result.status() != PaymentStatus.SUCCESS && result.confirmedAmount() != 0)
            throw new IllegalStateException("Failed or pending result cannot confirm a charge");
    }

    static final class CreditCardProcessor extends AbstractPaymentProcessor {
        public String processorName() { return "Credit Card"; }
        protected PaymentResult processValidatedRequest(PaymentRequest r) {
            return r.amount() <= 50000 ? success(r, "CARD") : failed(r, "Card limit exceeded");
        }
    }

    static final class UpiProcessor extends AbstractPaymentProcessor {
        public String processorName() { return "UPI"; }
        protected PaymentResult processValidatedRequest(PaymentRequest r) {
            return r.amount() <= 100000 ? success(r, "UPI") : failed(r, "UPI limit exceeded");
        }
    }

    static final class NetBankingProcessor extends AbstractPaymentProcessor {
        public String processorName() { return "Net Banking"; }
        protected PaymentResult processValidatedRequest(PaymentRequest r) {
            if (r.amount() > 200000) return failed(r, "Bank transfer limit exceeded");
            if (r.amount() > 150000) return pending(r, "Awaiting bank confirmation");
            return success(r, "NB");
        }
    }

    /** Saboteur violates the postcondition by claiming success without a transaction reference. */
    static final class SaboteurProcessor implements PaymentProcessor {
        public String processorName() { return "Saboteur"; }
        public PaymentResult pay(PaymentRequest r) {
            return new PaymentResult(PaymentStatus.SUCCESS, null, r.amount(), "Fake success");
        }
    }

    static void contractTest(PaymentProcessor processor) {
        PaymentRequest validRequest = new PaymentRequest(
                "REQ-" + UUID.randomUUID(), "ORDER-100", 1000, "INR", "CUSTOMER-1");
        PaymentResult result = processor.pay(validRequest);
        validateResult(validRequest, result);

        // Invalid amounts are caller precondition violations and must be rejected.
        try {
            new PaymentRequest("BAD-1", "ORDER-101", 0, "INR", "CUSTOMER-1");
            throw new AssertionError("Zero amount was accepted");
        } catch (IllegalArgumentException expected) { }

        // Verify retry idempotency for the same request ID.
        PaymentResult retry = processor.pay(validRequest);
        if (!result.equals(retry))
            throw new AssertionError("Retry created a different result; idempotency failed");

        // A declined/failed transaction must not be reported as successful.
        PaymentRequest highValue = new PaymentRequest(
                "REQ-HIGH-" + UUID.randomUUID(), "ORDER-HIGH", 300000, "INR", "CUSTOMER-1");
        PaymentResult failure = processor.pay(highValue);
        if (failure.status() == PaymentStatus.SUCCESS)
            throw new AssertionError("High-value declined payment was reported as success");
        validateResult(highValue, failure);
    }

    public static void main(String[] args) {
        List<PaymentProcessor> processors = List.of(
                new CreditCardProcessor(), new UpiProcessor(), new NetBankingProcessor());

        for (PaymentProcessor processor : processors) {
            contractTest(processor);
            PaymentRequest demo = new PaymentRequest(
                    "DEMO-" + processor.processorName(), "ORDER-DEMO", 1500, "INR", "CUSTOMER-1");
            PaymentResult result = processor.pay(demo);
            System.out.println(processor.processorName() + " -> " + result.status()
                    + " | transaction=" + result.transactionId());
            System.out.println("Shared contract tests passed.");
        }

        try {
            PaymentRequest request = new PaymentRequest("SAB-1", "ORDER-SAB", 1000, "INR", "CUSTOMER-1");
            PaymentResult result = new SaboteurProcessor().pay(request);
            validateResult(request, result);
        } catch (RuntimeException e) {
            System.out.println("Saboteur detected: " + e.getMessage());
        }

        System.out.println("Payment statuses supported: SUCCESS, FAILED and PENDING.");
    }
}
