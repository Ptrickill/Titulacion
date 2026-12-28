package ec.rehabelite.clinicalrecords.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * ICD-10 catalog entry; read-only for the application. Descriptions are in Spanish. Since MEJ-23 (V30, V31) the
 * catalog is the full DEIS list: each code has its 3-character category ({@code parentCode}, null for a 3-character
 * code), its kind, whether a treatment can take it as its diagnosis ({@code selectable}) and whether it is frequent in
 * physiotherapy.
 */
@Entity
@Table(name = "icd10_diagnoses")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Icd10Diagnosis {

    @Id
    @Column(length = 7)
    private String code;

    @Column(nullable = false, length = 255)
    private String description;

    @Column(name = "parent_code", length = 3, insertable = false, updatable = false)
    private String parentCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "code_kind", nullable = false, length = 20, insertable = false, updatable = false)
    private Icd10CodeKind codeKind;

    @Column(nullable = false, insertable = false, updatable = false)
    private boolean selectable;

    @Column(nullable = false, insertable = false, updatable = false)
    private boolean frequent;

}
