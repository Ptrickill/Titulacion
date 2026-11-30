package ec.rehabelite.clinicalrecords.domain.assessment;

/** Catalogs of the patient's medical history (MEJ-08, tab "Antecedentes"). */
public final class BackgroundCatalog {

    private BackgroundCatalog() {
    }

    public enum PhysicalActivityLevel implements CatalogOption {
        SEDENTARY("Sedentario"),
        OCCASIONAL("Ocasional (1 o 2 veces por semana)"),
        REGULAR("Regular (3 o más veces por semana)"),
        ATHLETE("Deportista");

        private final String label;

        PhysicalActivityLevel(String label) {
            this.label = label;
        }

        @Override
        public String label() {
            return label;
        }
    }

    public enum SmokingStatus implements CatalogOption {
        NEVER("No fuma"),
        FORMER("Exfumador"),
        CURRENT("Fuma");

        private final String label;

        SmokingStatus(String label) {
            this.label = label;
        }

        @Override
        public String label() {
            return label;
        }
    }

    public enum SleepQuality implements CatalogOption {
        GOOD("Bueno"),
        FAIR("Regular"),
        POOR("Malo");

        private final String label;

        SleepQuality(String label) {
            this.label = label;
        }

        @Override
        public String label() {
            return label;
        }
    }

    /** Physical demand of the patient's work. */
    public enum WorkDemand implements CatalogOption {
        SEDENTARY("Sedentaria"),
        LIGHT("Ligera"),
        MODERATE("Moderada"),
        HEAVY("Pesada");

        private final String label;

        WorkDemand(String label) {
            this.label = label;
        }

        @Override
        public String label() {
            return label;
        }
    }

    /** Whose history a condition is. */
    public enum ConditionKind implements CatalogOption {
        PERSONAL("Personal"),
        FAMILY("Familiar");

        private final String label;

        ConditionKind(String label) {
            this.label = label;
        }

        @Override
        public String label() {
            return label;
        }
    }

    /** Conditions of the personal and the family history; OTHER takes a short text. */
    public enum MedicalCondition implements CatalogOption {
        HYPERTENSION("Hipertensión arterial"),
        DIABETES("Diabetes mellitus"),
        HEART_DISEASE("Cardiopatía"),
        ASTHMA_COPD("Asma o EPOC"),
        OSTEOPOROSIS("Osteoporosis"),
        OSTEOARTHRITIS("Artrosis"),
        RHEUMATOID_ARTHRITIS("Artritis reumatoide"),
        THYROID_DISEASE("Enfermedad tiroidea"),
        OBESITY("Obesidad"),
        DEPRESSION_ANXIETY("Depresión o ansiedad"),
        CANCER("Cáncer"),
        STROKE("Accidente cerebrovascular"),
        KIDNEY_DISEASE("Enfermedad renal"),
        OTHER("Otra");

        private final String label;

        MedicalCondition(String label) {
            this.label = label;
        }

        @Override
        public String label() {
            return label;
        }
    }

}
