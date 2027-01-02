package ec.rehabelite.shared.web;

import java.util.Optional;
import org.apache.coyote.BadRequestException;
import org.apache.tomcat.util.http.InvalidParameterException;
import org.apache.tomcat.util.http.fileupload.FileUploadException;
import org.apache.tomcat.util.http.fileupload.InvalidFileNameException;
import org.apache.tomcat.util.http.fileupload.MultipartStream.MalformedStreamException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.multipart.MultipartException;

/**
 * Tells who caused a multipart body that could not be read. Spring wraps every failure in a {@link MultipartException},
 * and only the causes listed here are of the client: a cause that is not known counts as a failure of the server, so a
 * full disk or a missing temporary folder is never answered as a wrong request.
 */
final class MultipartFailures {

    private MultipartFailures() {
    }

    /** @return the 4xx status of a failure caused by the request, or empty if the server caused it */
    static Optional<HttpStatusCode> clientStatus(MultipartException failure) {
        Throwable root = failure;
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof InvalidParameterException invalid) {
                return Optional.of(HttpStatusCode.valueOf(invalid.getErrorCode()))
                        .filter(HttpStatusCode::is4xxClientError);
            }
            // A body cut short or out of format, or a connection that the client closed
            if (cause instanceof MalformedStreamException || cause instanceof BadRequestException
                    || cause instanceof InvalidFileNameException) {
                return Optional.of(HttpStatus.BAD_REQUEST);
            }
            root = cause;
        }
        // The parser rejected the request by itself, e.g. without a boundary. When the disk fails, it wraps the
        // IOException, which is then the root
        return root instanceof FileUploadException ? Optional.of(HttpStatus.BAD_REQUEST) : Optional.empty();
    }

}
