package ec.rehabelite.clinicalrecords.domain;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface Icd10DiagnosisRepository extends JpaRepository<Icd10Diagnosis, String> {

    /**
     * MEJ-23 (D169): up to {@code limit} codes that a treatment can take, whose code without the dot starts with
     * {@code codePrefix} (null to match no code) or whose description contains {@code text} ignoring accents and case
     * (normalize_text; empty lists the catalog). The frequent codes go first, then the codes that start with the
     * prefix, then the rest, each by code. The predicates use the expressions of ix_icd10_diagnoses_code_prefix and
     * ix_icd10_diagnoses_description_trgm.
     */
    @Query(nativeQuery = true, value = """
            SELECT d.* FROM icd10_diagnoses d
            WHERE d.selectable
              AND (replace(d.code, '.', '') LIKE CAST(:codePrefix AS text) || '%'
                   OR normalize_text(d.description) LIKE '%' || normalize_text(:text) || '%')
            ORDER BY d.frequent DESC,
                     COALESCE(replace(d.code, '.', '') LIKE CAST(:codePrefix AS text) || '%', false) DESC,
                     d.code
            LIMIT :limit""")
    List<Icd10Diagnosis> search(@Param("codePrefix") String codePrefix, @Param("text") String text,
            @Param("limit") int limit);

}
