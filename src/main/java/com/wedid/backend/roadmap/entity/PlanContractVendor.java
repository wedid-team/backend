package com.wedid.backend.roadmap.entity;

import com.wedid.backend.roadmap.entity.RoadmapStepTemplate.CostKind;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.Objects;
import java.util.UUID;

/**
 * 로드맵 단계별 계약 업체(sql/041). 한 단계에 칸(slot)마다 업체 하나.
 * 예식장 단계는 VENUE, 스드메 단계는 STUDIO · DRESS · MAKEUP 칸을 쓴다.
 * 우리 DB 업체를 고르면 vendor_id와 그때의 업체 이름을 저장하고, 직접 입력하면 vendor_id 없이 이름만 저장한다.
 */
@Entity
@Table(name = "plan_contract_vendors", schema = "public")
public class PlanContractVendor {

    /** 계약 업체 칸. 단계의 금액 구분(cost_kind)과 고를 수 있는 업체 유형(vendors.category)이 정해져 있다. */
    public enum Slot {
        VENUE(CostKind.VENUE, "WEDDING_HALL"),
        STUDIO(CostKind.SDM, "STUDIO"),
        DRESS(CostKind.SDM, "DRESS"),
        MAKEUP(CostKind.SDM, "MAKEUP");

        private final CostKind costKind;
        private final String vendorCategory;

        Slot(CostKind costKind, String vendorCategory) {
            this.costKind = costKind;
            this.vendorCategory = vendorCategory;
        }

        /** 경로의 칸 이름. 대문자 이름만 받는다. */
        public static Slot from(String value) {
            return Arrays.stream(values())
                    .filter(slot -> slot.name().equals(value))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException(
                            "계약 업체 유형은 VENUE, STUDIO, DRESS, MAKEUP 중 하나여야 해요: " + value));
        }

        /** 이 칸을 쓰는 단계의 금액 구분 */
        public CostKind costKind() {
            return costKind;
        }

        /** 이 칸에 고를 수 있는 업체 유형(vendors.category) */
        public String vendorCategory() {
            return vendorCategory;
        }
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "plan_step_id", nullable = false, updatable = false)
    private UUID planStepId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private Slot slot;

    /** 우리 DB 업체를 고른 경우만. 직접 입력한 업체는 null */
    @Column(name = "vendor_id")
    private Long vendorId;

    @Column(nullable = false)
    private String name;

    /** 원 단위. 모르면 null */
    private BigDecimal amount;

    private String link;

    @Column(name = "updated_by", nullable = false)
    private UUID updatedBy;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    protected PlanContractVendor() {
    }

    /** 값은 검증 · 정리된 것을 받는다. */
    public static PlanContractVendor create(
            UUID planStepId,
            Slot slot,
            Long vendorId,
            String name,
            BigDecimal amount,
            String link,
            UUID userId,
            OffsetDateTime now
    ) {
        PlanContractVendor vendor = new PlanContractVendor();
        vendor.planStepId = planStepId;
        vendor.slot = slot;
        vendor.vendorId = vendorId;
        vendor.name = name;
        vendor.amount = amount;
        vendor.link = link;
        vendor.updatedBy = userId;
        vendor.updatedAt = now;
        return vendor;
    }

    /**
     * 업체 정보를 통째로 바꾼다(보내지 않은 금액 · 링크는 지운다). 같은 내용이면 수정 기록을 남기지 않는다.
     *
     * @return 바뀐 것이 있는지
     */
    public boolean update(Long vendorId, String name, BigDecimal amount, String link, UUID userId, OffsetDateTime now) {
        if (Objects.equals(this.vendorId, vendorId)
                && Objects.equals(this.name, name)
                && sameAmount(this.amount, amount)
                && Objects.equals(this.link, link)) {
            return false;
        }
        this.vendorId = vendorId;
        this.name = name;
        this.amount = amount;
        this.link = link;
        this.updatedBy = userId;
        this.updatedAt = now;
        return true;
    }

    /** 금액이 같은지. 둘 다 없으면 같다. numeric 자릿수(scale) 차이는 무시한다. */
    public static boolean sameAmount(BigDecimal a, BigDecimal b) {
        if (a == null || b == null) {
            return a == b;
        }
        return a.compareTo(b) == 0;
    }

    public Long getId() {
        return id;
    }

    public UUID getPlanStepId() {
        return planStepId;
    }

    public Slot getSlot() {
        return slot;
    }

    public Long getVendorId() {
        return vendorId;
    }

    public String getName() {
        return name;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getLink() {
        return link;
    }

    public UUID getUpdatedBy() {
        return updatedBy;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }
}
