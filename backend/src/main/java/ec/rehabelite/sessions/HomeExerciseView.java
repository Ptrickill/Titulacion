package ec.rehabelite.sessions;

/**
 * A home exercise of a therapy session as its patient may read it (MEJ-10, D66): the name of its template and the
 * dose, e.g. "Puente de glúteos" and "3 series de 10 repeticiones, 2 veces al día".
 */
public record HomeExerciseView(String name, String dosage) {
}
