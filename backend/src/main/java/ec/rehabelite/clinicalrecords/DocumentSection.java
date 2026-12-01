package ec.rehabelite.clinicalrecords;

import java.util.List;

/**
 * A section of the export of the clinical record (MEJ-08): a title and its entries already written in Spanish, so the
 * exporter of sessions prints them as they are, in the PDF and the JSON, without knowing the clinical catalogs.
 *
 * @param internalUse the section is for the physiotherapist only (the yellow flags): the export says so
 */
public record DocumentSection(String title, boolean internalUse, List<Entry> entries) {

    /** A line of the section: what and its value. */
    public record Entry(String label, String value) {

        /** Never print clinical data, e.g. in logs or debugger views. */
        @Override
        public String toString() {
            return "Entry[...]";
        }
    }

    /** Never print clinical data, e.g. in logs or debugger views. */
    @Override
    public String toString() {
        return "DocumentSection[" + title + "]";
    }

}
