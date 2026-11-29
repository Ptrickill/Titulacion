/**
 * Patient portal.
 * <p>
 * Read-only access for patients to their own treatment and, since MEJ-07, to their upcoming appointments.
 * Only types in this root package are the module's public API; web, application and domain are internal.
 */
@ApplicationModule(displayName = "Patient portal")
package ec.rehabelite.portal;

import org.springframework.modulith.ApplicationModule;
