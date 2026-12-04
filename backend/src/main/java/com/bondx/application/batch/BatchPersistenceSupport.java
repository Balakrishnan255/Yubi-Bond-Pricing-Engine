package com.bondx.application.batch;

import com.bondx.entity.BatchRunEntity;
import com.bondx.entity.BondEntity;
import com.bondx.repository.BatchRunEntityRepository;
import com.bondx.repository.BondEntityRepository;
import com.bondx.validation.DomainInvariants;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Short-lived transactional persistence boundary for {@link BatchApplicationService},
 * preventing database connections from remaining open during CPU-intensive batch execution.
 */
@Service
public class BatchPersistenceSupport {

    private final BondEntityRepository bondRepository;
    private final BatchRunEntityRepository batchRunRepository;

    public BatchPersistenceSupport(
            BondEntityRepository bondRepository,
            BatchRunEntityRepository batchRunRepository) {
        this.bondRepository = DomainInvariants.requireNonNull(bondRepository, "bondRepository");
        this.batchRunRepository = DomainInvariants.requireNonNull(batchRunRepository, "batchRunRepository");
    }

    @Transactional(readOnly = true)
    public Map<String, BondEntity> loadCatalogBondsById(Collection<String> bondIds) {
        DomainInvariants.requireNonNull(bondIds, "bondIds");
        Map<String, BondEntity> loaded = new LinkedHashMap<>();
        for (BondEntity entity : bondRepository.findAllById(bondIds)) {
            loaded.put(entity.getBondId(), entity);
        }
        return loaded;
    }

    @Transactional
    public BatchRunEntity persistBatchRun(BatchRunEntity batchRunEntity) {
        DomainInvariants.requireNonNull(batchRunEntity, "batchRunEntity");
        return batchRunRepository.save(batchRunEntity);
    }
}
