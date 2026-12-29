package ec.rehabelite.auth.mail;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.mail.autoconfigure.MailHealthContributorAutoConfiguration;
import org.springframework.boot.mail.autoconfigure.MailSenderAutoConfiguration;
import org.springframework.boot.mail.health.MailHealthIndicator;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.mail.javamail.JavaMailSender;

/**
 * TEC-07: {@code /actuator/health} never depends on the SMTP server. On Render the emails go through the HTTP API and
 * nothing listens on {@code spring.mail.host}, so the mail check answered 503 and the deployment failed.
 */
class MailHealthTests {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withConfiguration(AutoConfigurations.of(MailSenderAutoConfiguration.class,
                    MailHealthContributorAutoConfiguration.class));

    @Test
    void theHealthCheckIgnoresTheMailServer() {
        runner.run(context -> assertThat(context).hasSingleBean(JavaMailSender.class)
                .doesNotHaveBean(MailHealthIndicator.class));
    }

    /** Without the property of application.yml Spring Boot adds the check: the test above would notice its removal. */
    @Test
    void springBootAddsTheCheckUnlessItIsDisabled() {
        runner.withPropertyValues("management.health.mail.enabled=true")
                .run(context -> assertThat(context).hasSingleBean(MailHealthIndicator.class));
    }

}
