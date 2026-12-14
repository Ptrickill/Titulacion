package ec.rehabelite.auth.application;

import ec.rehabelite.auth.ConsentCodeMail;
import ec.rehabelite.shared.domain.ExternalServiceException;
import lombok.RequiredArgsConstructor;
import org.springframework.mail.MailException;
import org.springframework.stereotype.Service;

/** Sends the consent requests of the patients (MEJ-16) with the {@link AccountMailer}, as account emails. */
@Service
@RequiredArgsConstructor
class ConsentCodeMailer implements ConsentCodeMail {

    static final String CONSENT_MAIL_FAILED =
            "No se pudo enviar el código de consentimiento. Intente nuevamente en unos minutos.";

    private final AccountMailer mailer;

    @Override
    public void send(ConsentCodeEmail email) {
        try {
            mailer.sendConsentCode(email);
        } catch (MailException ex) {
            throw new ExternalServiceException(CONSENT_MAIL_FAILED, ex);
        }
    }

}
