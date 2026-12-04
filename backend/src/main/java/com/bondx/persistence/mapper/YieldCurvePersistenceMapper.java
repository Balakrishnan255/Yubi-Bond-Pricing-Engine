package com.bondx.persistence.mapper;

import com.bondx.entity.MarketDataSnapshotEntity;
import com.bondx.entity.YieldCurveEntity;
import com.bondx.entity.YieldCurvePointEntity;
import com.bondx.model.market.YieldCurve;
import com.bondx.model.market.YieldCurvePoint;
import com.bondx.validation.DomainInvariants;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

/**
 * Explicit mapper between {@link YieldCurve}/{@link YieldCurvePoint} domain records
 * and {@link YieldCurveEntity}/{@link YieldCurvePointEntity}.
 */
@Component
public class YieldCurvePersistenceMapper {

    public YieldCurveEntity toEntity(YieldCurve curve, MarketDataSnapshotEntity optionalSnapshot) {
        DomainInvariants.requireNonNull(curve, "curve");

        YieldCurveEntity entity = new YieldCurveEntity(
                curve.curveId(),
                optionalSnapshot,
                curve.curveDate(),
                curve.currency().getCurrencyCode(),
                curve.compoundingConvention(),
                curve.interpolationMethod(),
                Instant.now()
        );

        for (YieldCurvePoint point : curve.points()) {
            entity.addPoint(toEntity(point));
        }

        return entity;
    }

    public YieldCurvePointEntity toEntity(YieldCurvePoint point) {
        DomainInvariants.requireNonNull(point, "yieldCurvePoint");
        return new YieldCurvePointEntity(point.maturityDate(), point.yield());
    }

    public YieldCurvePoint toDomain(YieldCurvePointEntity entity) {
        DomainInvariants.requireNonNull(entity, "yieldCurvePointEntity");
        return new YieldCurvePoint(entity.getMaturityDate(), entity.getYield());
    }

    /**
     * Reconstructs {@link YieldCurve} from a curve entity and explicitly loaded points.
     */
    public YieldCurve toDomain(YieldCurveEntity entity, List<YieldCurvePointEntity> pointEntities) {
        DomainInvariants.requireNonNull(entity, "yieldCurveEntity");
        DomainInvariants.requireNonEmpty(pointEntities, "pointEntities");

        List<YieldCurvePoint> points = pointEntities.stream()
                .map(this::toDomain)
                .toList();

        return new YieldCurve(
                entity.getCurveId(),
                entity.getCurveDate(),
                BondPersistenceMapper.parseCurrency(entity.getCurrency()),
                entity.getCompoundingConvention(),
                entity.getInterpolationMethod(),
                points
        );
    }
}
