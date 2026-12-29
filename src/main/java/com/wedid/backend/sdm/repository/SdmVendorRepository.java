package com.wedid.backend.sdm.repository;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 스드메 업체 원본 정보. 예식장(wedding_venues)은 읽지 않는다. 가격은 {@link SdmBasePriceRepository}가 읽는다. */
@Repository
public class SdmVendorRepository {

    private static final String SELECT = """
            SELECT v.id, v.name, v.category, v.sido_raw, v.sigungu_raw, v.address, v.phone, v.notes,
                   v.official_url, v.source_agency_count
            FROM public.vendors v
            WHERE v.source_dataset = 'sdm_vendors'
              AND v.category IN ('STUDIO', 'DRESS', 'MAKEUP')
            """;

    private static final RowMapper<SdmVendorRow> MAPPER = (rs, rowNum) -> {
        int agencyCount = rs.getInt("source_agency_count");
        Integer sourceAgencyCount = rs.wasNull() ? null : agencyCount;
        return new SdmVendorRow(
                rs.getLong("id"),
                rs.getString("name"),
                rs.getString("category"),
                rs.getString("sido_raw"),
                rs.getString("sigungu_raw"),
                rs.getString("address"),
                rs.getString("phone"),
                rs.getString("notes"),
                rs.getString("official_url"),
                sourceAgencyCount);
    };

    private final NamedParameterJdbcTemplate jdbc;

    public SdmVendorRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** 세 유형의 스드메 업체 전부. 업체 ID 순. */
    public List<SdmVendorRow> findAll() {
        return jdbc.query(SELECT + " ORDER BY v.id", Map.of(), MAPPER);
    }

    public Optional<SdmVendorRow> findById(long id) {
        return jdbc.query(SELECT + " AND v.id = :id", Map.of("id", id), MAPPER).stream().findFirst();
    }
}
