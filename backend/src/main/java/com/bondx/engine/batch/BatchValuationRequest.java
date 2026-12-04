package com.bondx.engine.batch;

import com.bondx.validation.DomainInvariants;
import com.bondx.validation.DomainValidationException;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Immutable batch pricing request wrapping a non-empty list of independent items
 * with unique correlation identifiers.
 */
public record BatchValuationRequest(
        List<BatchValuationItem> items
) {
    public BatchValuationRequest {
        DomainInvariants.requireNonEmpty(items, "items");
        List<BatchValuationItem> validatedItems = new ArrayList<>(items.size());
        Set<String> seenIds = new HashSet<>(items.size());

        for (int i = 0; i < items.size(); i++) {
            BatchValuationItem item = items.get(i);
            if (item == null) {
                throw new DomainValidationException("Batch item at index " + i + " must not be null");
            }
            if (!seenIds.add(item.correlationId())) {
                throw new DomainValidationException(
                        "Duplicate correlationId in batch request: " + item.correlationId()
                );
            }
            validatedItems.add(item);
        }

        items = List.copyOf(validatedItems);
    }
}
