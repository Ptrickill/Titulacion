package ec.rehabelite.sessions.domain;

import ec.rehabelite.clinicalrecords.SessionCatalog;
import ec.rehabelite.clinicalrecords.SessionCatalog.Entry;
import ec.rehabelite.clinicalrecords.SessionCatalog.InterventionEntry;
import ec.rehabelite.shared.domain.EquipmentType;
import ec.rehabelite.shared.domain.InvalidRequestException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * The SOAP details of a therapy session (MEJ-10), besides the fields every session has (the EVA of the day is the
 * pain score, the response is the progress status with its short note, and the note of the exercises is the patient
 * instructions):
 * <ul>
 * <li>S: how the patient compares with the previous session;</li>
 * <li>O: key measurements of range of motion (degrees) or strength (Daniels, 0 to 5), optional;</li>
 * <li>A: the tolerance to the session;</li>
 * <li>P: the interventions applied, with their duration, and the home exercises, with their dose.</li>
 * </ul>
 * Normalized: the lists in the order of the catalogs, each item once (a measurement once per side), every code from
 * its catalog and every value inside its range; any other request is a 400 in Spanish. Codes only, no free text.
 */
public record SoapDetails(SessionComparison comparedToPrevious, Tolerance tolerance, List<Measurement> measurements,
        List<AppliedIntervention> interventions, List<HomeExercisePrescription> homeExercises) {

    /** A session without SOAP details, as before MEJ-10. */
    public static final SoapDetails NONE = new SoapDetails(null, null, List.of(), List.of(), List.of());

    static final int MAX_ITEMS = 30;

    public SoapDetails {
        measurements = normalize(measurements, Measurement::position, m -> m.kind() + ":" + m.code() + ":" + m.side(),
                "Una medición se repite en el mismo lado.");
        interventions = normalize(interventions, AppliedIntervention::position, AppliedIntervention::code,
                "Una intervención se repite en la sesión.");
        homeExercises = normalize(homeExercises, HomeExercisePrescription::position, HomeExercisePrescription::code,
                "Un ejercicio para casa se repite en la sesión.");
    }

    /** Whether there is any SOAP detail at all (only a completed session may have them). */
    public boolean isEmpty() {
        return comparedToPrevious == null && tolerance == null && measurements.isEmpty() && interventions.isEmpty()
                && homeExercises.isEmpty();
    }

    /** The invasive interventions applied (MEJ-10, D64: they need the clinical consent of the procedure). */
    public List<String> invasiveInterventions() {
        return interventions.stream().filter(AppliedIntervention::invasive).map(AppliedIntervention::code).toList();
    }

    /** The units of equipment used in the interventions (MEJ-12). */
    public Set<Long> equipmentUnitIds() {
        Set<Long> ids = new HashSet<>();
        interventions.forEach(intervention -> {
            if (intervention.equipmentUnitId() != null) {
                ids.add(intervention.equipmentUnitId());
            }
        });
        return ids;
    }

    private static <T> List<T> normalize(List<T> items, Function<T, Integer> position, Function<T, String> key,
            String repeated) {
        List<T> list = items == null ? List.of() : List.copyOf(items);
        require(list.size() <= MAX_ITEMS, "Una sesión admite como máximo " + MAX_ITEMS + " elementos por lista.");
        Set<String> keys = new HashSet<>();
        for (T item : list) {
            require(keys.add(key.apply(item)), repeated);
        }
        return list.stream().sorted(Comparator.comparing(position)).toList();
    }

    static void require(boolean condition, String message) {
        if (!condition) {
            throw new InvalidRequestException(message);
        }
    }

    /**
     * A key measurement: a movement of the goniometry in degrees (-90 to 200) or a muscle group of the Daniels scale
     * (0 to 5), on its side when it has one.
     */
    public record Measurement(MeasurementKind kind, String code, MeasurementSide side, int value) {

        public Measurement {
            require(kind != null && code != null && side != null, "Indique el tipo, el código y el lado de la medición.");
            Entry entry = entry(kind, code);
            if (entry.sided()) {
                require(side != MeasurementSide.NONE,
                        "Indique el lado (izquierdo o derecho) de " + entry.label() + ".");
            } else {
                require(side == MeasurementSide.NONE, entry.label() + " no tiene lado.");
            }
            if (kind == MeasurementKind.ROM) {
                require(value >= -90 && value <= 200, "Los grados deben estar entre -90 y 200.");
            } else {
                require(value >= 0 && value <= 5, "La fuerza muscular (escala de Daniels) va de 0 a 5.");
            }
        }

        private static Entry entry(MeasurementKind kind, String code) {
            return (kind == MeasurementKind.ROM ? SessionCatalog.movement(code) : SessionCatalog.muscleGroup(code))
                    .orElseThrow(() -> new InvalidRequestException(kind == MeasurementKind.ROM
                            ? "El movimiento no existe en el catálogo."
                            : "El grupo muscular no existe en el catálogo."));
        }

        public String label() {
            return entry(kind, code).label();
        }

        /** Range of motion first, then strength, each in the order of its catalog, then the side. */
        int position() {
            return kind.ordinal() * 10_000 + entry(kind, code).position() * 10 + side.ordinal();
        }
    }

    /**
     * An intervention of the catalog of the plan, applied for 1 to 120 minutes and, since MEJ-12, optionally with the
     * unit of equipment used (only an intervention that needs equipment; the unit's type is checked by the service)
     * and, since MEJ-18, the material used (not reservable, codes of the catalog, each once, in its order).
     */
    public record AppliedIntervention(String code, int durationMinutes, Long equipmentUnitId,
            List<String> materials) {

        public AppliedIntervention {
            require(code != null, "Elija la intervención aplicada.");
            InterventionEntry entry = entry(code);
            require(durationMinutes >= 1 && durationMinutes <= 120,
                    "La duración de una intervención va de 1 a 120 minutos.");
            require(equipmentUnitId == null || entry.equipmentType() != null,
                    entry.label() + " no usa un equipo.");
            materials = normalizeMaterials(materials);
        }

        public AppliedIntervention(String code, int durationMinutes) {
            this(code, durationMinutes, null, List.of());
        }

        public AppliedIntervention(String code, int durationMinutes, Long equipmentUnitId) {
            this(code, durationMinutes, equipmentUnitId, List.of());
        }

        private static List<String> normalizeMaterials(List<String> materials) {
            if (materials == null) {
                return List.of();
            }
            Set<String> codes = new HashSet<>();
            List<Entry> entries = new ArrayList<>();
            for (String material : materials) {
                require(material != null, "Elija el material usado.");
                entries.add(material(material));
                require(codes.add(material), "Un material se repite en la intervención.");
            }
            return entries.stream().sorted(Comparator.comparingInt(Entry::position)).map(Entry::code).toList();
        }

        private static Entry material(String code) {
            return SessionCatalog.material(code)
                    .orElseThrow(() -> new InvalidRequestException("El material no existe en el catálogo."));
        }

        /** The labels of the material used, e.g. "Pesas" and "Banda elástica". */
        public List<String> materialLabels() {
            return materials.stream().map(material -> material(material).label()).toList();
        }

        /** The type of equipment the intervention needs, or null. */
        public EquipmentType equipmentType() {
            return entry(code).equipmentType();
        }

        private static InterventionEntry entry(String code) {
            return SessionCatalog.intervention(code)
                    .orElseThrow(() -> new InvalidRequestException("La intervención no existe en el catálogo."));
        }

        public String label() {
            return entry(code).label();
        }

        boolean invasive() {
            return entry(code).invasive();
        }

        int position() {
            return entry(code).position();
        }
    }

    /** A home exercise from its template, with its dose: 1 to 10 sets of 1 to 100 repetitions, 1 to 5 times a day. */
    public record HomeExercisePrescription(String code, int sets, int repetitions, int timesPerDay) {

        public HomeExercisePrescription {
            require(code != null, "Elija el ejercicio para casa.");
            entry(code);
            require(sets >= 1 && sets <= 10, "Las series de un ejercicio van de 1 a 10.");
            require(repetitions >= 1 && repetitions <= 100, "Las repeticiones de un ejercicio van de 1 a 100.");
            require(timesPerDay >= 1 && timesPerDay <= 5, "Un ejercicio se hace de 1 a 5 veces al día.");
        }

        private static Entry entry(String code) {
            return SessionCatalog.homeExercise(code)
                    .orElseThrow(() -> new InvalidRequestException("El ejercicio no existe en el catálogo."));
        }

        public String label() {
            return entry(code).label();
        }

        /** The dose as the patient reads it, e.g. "3 series de 10 repeticiones, 2 veces al día". */
        public String dosage() {
            return sets + (sets == 1 ? " serie" : " series") + " de " + repetitions
                    + (repetitions == 1 ? " repetición" : " repeticiones") + ", " + timesPerDay
                    + (timesPerDay == 1 ? " vez al día" : " veces al día");
        }

        int position() {
            return entry(code).position();
        }
    }

    /**
     * The details as label and text, for the clinical export (MEJ-10): only the parts that were recorded, e.g.
     * "Tolerancia" and "Buena", or "Intervenciones" and "Terapia manual (15 min); Fortalecimiento (20 min, material:
     * Pesas)".
     */
    public List<List<String>> describe() {
        List<List<String>> lines = new ArrayList<>();
        if (comparedToPrevious != null) {
            lines.add(List.of("Comparado con la sesión anterior", comparedToPrevious.label()));
        }
        if (!measurements.isEmpty()) {
            lines.add(List.of("Mediciones", String.join("; ", measurements.stream().map(m -> m.label()
                    + (m.side() == MeasurementSide.NONE ? "" : " " + m.side().label()) + ": " + m.value()
                    + (m.kind() == MeasurementKind.ROM ? "°" : "/5")).toList())));
        }
        if (tolerance != null) {
            lines.add(List.of("Tolerancia", tolerance.label()));
        }
        if (!interventions.isEmpty()) {
            lines.add(List.of("Intervenciones", String.join("; ", interventions.stream()
                    .map(i -> i.label() + " (" + i.durationMinutes() + " min"
                            + (i.materials().isEmpty() ? "" : ", material: " + String.join(", ", i.materialLabels()))
                            + ")")
                    .toList())));
        }
        if (!homeExercises.isEmpty()) {
            lines.add(List.of("Ejercicios para casa", String.join("; ", homeExercises.stream()
                    .map(e -> e.label() + ": " + e.dosage()).toList())));
        }
        return lines;
    }

    /** Never print clinical data, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "SoapDetails[...]";
    }

}
