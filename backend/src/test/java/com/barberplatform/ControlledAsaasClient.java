package com.barberplatform;

import com.barberplatform.billing.AsaasClient;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

public class ControlledAsaasClient implements AsaasClient {

    private final AtomicInteger sequence = new AtomicInteger(0);
    private final List<CreateCustomerCommand> customerCalls = new ArrayList<>();
    private final List<CreateSubscriptionCommand> subscriptionCalls = new ArrayList<>();
    private final List<String> cancelledSubscriptions = new ArrayList<>();
    private RuntimeException nextCancelFailure;

    @Override
    public String createCustomer(CreateCustomerCommand command) {
        customerCalls.add(command);
        return "cus_test_" + sequence.incrementAndGet();
    }

    @Override
    public CreatedSubscription createMonthlySubscription(CreateSubscriptionCommand command) {
        subscriptionCalls.add(command);
        int id = sequence.incrementAndGet();
        String asaasSubscriptionId = "sub_test_" + id;
        String initialPaymentId = "pay_test_" + id;
        String checkoutUrl = "https://asaas.invalid/pay/" + initialPaymentId;
        return new CreatedSubscription(
                asaasSubscriptionId,
                initialPaymentId,
                checkoutUrl,
                command.nextDueDate(),
                "PENDING"
        );
    }

    @Override
    public void cancelSubscription(String asaasSubscriptionId) {
        if (nextCancelFailure != null) {
            RuntimeException failure = nextCancelFailure;
            nextCancelFailure = null;
            throw failure;
        }
        cancelledSubscriptions.add(asaasSubscriptionId);
    }

    public void failNextCancelWith(RuntimeException exception) {
        this.nextCancelFailure = exception;
    }

    public List<CreateCustomerCommand> customerCalls() {
        return Collections.unmodifiableList(customerCalls);
    }

    public List<CreateSubscriptionCommand> subscriptionCalls() {
        return Collections.unmodifiableList(subscriptionCalls);
    }

    public List<String> cancelledSubscriptions() {
        return Collections.unmodifiableList(cancelledSubscriptions);
    }

    public void reset() {
        sequence.set(0);
        customerCalls.clear();
        subscriptionCalls.clear();
        cancelledSubscriptions.clear();
        nextCancelFailure = null;
    }
}
