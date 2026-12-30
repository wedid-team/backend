package com.wedid.backend.roadmap.repository;

import com.wedid.backend.roadmap.entity.PlanContractVendor;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface PlanContractVendorRepository extends JpaRepository<PlanContractVendor, Long> {

    List<PlanContractVendor> findByPlanStepId(UUID planStepId);

    List<PlanContractVendor> findByPlanStepIdIn(Collection<UUID> planStepIds);
}
