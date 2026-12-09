package com.example.customers.customer;

import com.example.customers.customer.dto.CreateCustomerRequest;
import com.example.customers.customer.validation.CustomerDraft;
import com.example.customers.customer.validation.CustomerNormalizer;
import com.example.customers.customer.validation.CustomerValidator;
import com.example.customers.customer.validation.RuleViolation;
import com.example.customers.customer.validation.rules.EmailUniquenessRule;
import com.example.customers.exception.CustomerNotFoundException;
import com.example.customers.exception.CustomerRuleViolationException;
import com.example.customers.trace.TraceContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class CustomerService {

    private static final Logger log = LoggerFactory.getLogger(CustomerService.class);

    private final CustomerRepository repository;
    private final CustomerNormalizer normalizer;
    private final CustomerValidator validator;

    public CustomerService(CustomerRepository repository,
                           CustomerNormalizer normalizer,
                           CustomerValidator validator) {
        this.repository = repository;
        this.normalizer = normalizer;
        this.validator = validator;
    }

    /**
     * Flow: normalize -> validate business rules -> persist. If any rule fails, an exception is
     * thrown before the entity is saved, and the transaction rolls back with nothing committed.
     */
    @Transactional
    public Customer create(CreateCustomerRequest request) {
        log.info("Creating customer");

        CustomerDraft draft = normalizer.normalize(request);
        validator.validate(draft);

        Customer customer = new Customer(
                draft.fullName(), draft.email(), draft.phone(), TraceContext.current());

        try {
            // saveAndFlush forces the INSERT now, so a unique-constraint race surfaces here
            Customer saved = repository.saveAndFlush(customer);
            log.info("Customer created id={}", saved.getId());
            return saved;
        } catch (DataIntegrityViolationException ex) {
            // Two concurrent requests passed the uniqueness rule; the DB constraint caught the loser
            throw new CustomerRuleViolationException(List.of(
                    new RuleViolation(EmailUniquenessRule.CODE, EmailUniquenessRule.MESSAGE)));
        }
    }

    @Transactional(readOnly = true)
    public Customer get(UUID id) {
        return repository.findById(id).orElseThrow(() -> new CustomerNotFoundException(id));
    }
}
