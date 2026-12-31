package io.github.seadmustafa.citedrag.web;

import io.github.seadmustafa.citedrag.access.NotFound;
import io.github.seadmustafa.citedrag.access.Refused;
import io.github.seadmustafa.citedrag.ingestion.AlreadyHere;
import io.github.seadmustafa.citedrag.ingestion.StoreUnavailable;
import io.github.seadmustafa.citedrag.ingestion.UnsupportedFile;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.PermissionDeniedDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** Errors in the format of RFC 9457. */
@RestControllerAdvice
class Problems extends ResponseEntityExceptionHandler {
  @ExceptionHandler
  ProblemDetail refused(Refused e) { return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, e.getMessage()); }

  @ExceptionHandler
  ProblemDetail notFound(NotFound e) { return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage()); }

  @ExceptionHandler
  ProblemDetail alreadyHere(AlreadyHere e) { return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage()); }

  @ExceptionHandler
  ProblemDetail unsupported(UnsupportedFile e) { return ProblemDetail.forStatusAndDetail(HttpStatus.UNSUPPORTED_MEDIA_TYPE, e.getMessage()); }

  /** Row security stopped something that Rules let through. Nothing leaked, but one of the two is wrong. */
  @ExceptionHandler
  ProblemDetail stoppedByTheDatabase(PermissionDeniedDataAccessException e) {
    LoggerFactory.getLogger(Problems.class).error("The database refused a change that the rules allowed", e);
    return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, "You are not allowed to do this.");
  }

  @ExceptionHandler({CannotCreateTransactionException.class, DataAccessResourceFailureException.class, StoreUnavailable.class})
  ProblemDetail notAvailable(Exception e) {
    LoggerFactory.getLogger(Problems.class).error("The database or the file store does not answer", e);
    return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, "The service is not available right now. Try again in a moment.");
  }
}
