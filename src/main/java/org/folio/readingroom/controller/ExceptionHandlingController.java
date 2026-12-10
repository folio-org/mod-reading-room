package org.folio.readingroom.controller;

import static org.folio.readingroom.utils.ErrorHelper.ErrorCode.BAD_GATEWAY;
import static org.folio.readingroom.utils.ErrorHelper.ErrorCode.DUPLICATE_ERROR;
import static org.folio.readingroom.utils.ErrorHelper.ErrorCode.INTERNAL_SERVER_ERROR;
import static org.folio.readingroom.utils.ErrorHelper.ErrorCode.NOT_FOUND_ERROR;
import static org.folio.readingroom.utils.ErrorHelper.ErrorCode.VALIDATION_ERROR;
import static org.folio.readingroom.utils.ErrorHelper.createError;
import static org.folio.readingroom.utils.ErrorHelper.createErrors;
import static org.folio.readingroom.utils.ErrorHelper.createExternalError;
import static org.folio.readingroom.utils.ErrorHelper.createInternalError;

import java.util.Arrays;
import java.util.UUID;
import lombok.extern.log4j.Log4j2;
import org.folio.readingroom.domain.dto.Error;
import org.folio.readingroom.domain.dto.Errors;
import org.folio.readingroom.domain.dto.Parameter;
import org.folio.readingroom.exception.IdMismatchException;
import org.folio.readingroom.exception.ResourceAlreadyExistException;
import org.folio.readingroom.exception.ServicePointException;
import org.folio.readingroom.utils.ErrorHelper;
import org.folio.spring.exception.NotFoundException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import tools.jackson.databind.DatabindException;
import tools.jackson.databind.exc.MismatchedInputException;
import tools.jackson.databind.exc.ValueInstantiationException;

@RestControllerAdvice
@Log4j2
public class ExceptionHandlingController {

  @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
  @ExceptionHandler(Exception.class)
  public Errors handleGlobalException(Exception ex) {
    logExceptionMessage(ex);
    return createExternalError(ex.getMessage(), INTERNAL_SERVER_ERROR);
  }

  @ResponseStatus(HttpStatus.NOT_FOUND)
  @ExceptionHandler({
    NotFoundException.class
  })
  public Errors handleNotFoundException(Exception ex) {
    logExceptionMessage(ex);
    return createExternalError(ex.getMessage(), NOT_FOUND_ERROR);
  }

  @ResponseStatus(HttpStatus.CONFLICT)
  @ExceptionHandler({
    ResourceAlreadyExistException.class
  })
  public Errors handleAlreadyExistException(Exception ex) {
    logExceptionMessage(ex);
    return createExternalError(ex.getMessage(), DUPLICATE_ERROR);
  }

  @ResponseStatus(HttpStatus.CONFLICT)
  @ExceptionHandler({DataIntegrityViolationException.class})
  public Errors handleDataIntegrityViolationException(DataIntegrityViolationException ex) {
    logExceptionMessage(ex);
    Throwable rootCause = ex.getRootCause();
    if (rootCause != null && rootCause.getMessage() != null
      && rootCause.getMessage().contains("violates foreign key constraint")) {
      return createExternalError("Foreign key constraint violation:"
        + " The referenced data does not exist.", DUPLICATE_ERROR);
    }
    return createExternalError("Data integrity violation: the record conflicts with existing data.", DUPLICATE_ERROR);
  }

  @ResponseStatus(HttpStatus.BAD_GATEWAY)
  @ExceptionHandler(HttpServerErrorException.BadGateway.class)
  public Errors handleBadGatewayException(HttpServerErrorException.BadGateway ex) {
    logExceptionMessage(ex);
    return createInternalError(ex.getMessage(), BAD_GATEWAY);
  }

  @ResponseStatus(HttpStatus.BAD_REQUEST)
  @ExceptionHandler({
    MissingServletRequestParameterException.class,
    MethodArgumentTypeMismatchException.class,
    IllegalArgumentException.class
  })
  public Errors handleValidationErrors(Exception ex) {
    logExceptionMessage(ex);
    return createExternalError(ex.getMessage(), VALIDATION_ERROR);
  }

  @ResponseStatus(HttpStatus.BAD_REQUEST)
  @ExceptionHandler(HttpMessageNotReadableException.class)
  public Errors handleHttpMessageNotReadableException(HttpMessageNotReadableException ex) {
    logExceptionMessage(ex);
    // only a value Jackson could not bind names a field; a JSON syntax error keeps the parser's own message
    if (ex.getCause() instanceof DatabindException databindException) {
      var field = fieldPath(databindException);
      if (!field.isEmpty()) {
        var message = field + describeExpectedValue(targetType(databindException));
        return createErrors(createError(message, ErrorHelper.ErrorType.EXTERNAL, VALIDATION_ERROR)
          .addParametersItem(new Parameter().key(field)));
      }
    }
    return createExternalError(ex.getMessage(), VALIDATION_ERROR);
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  @ResponseStatus(HttpStatus.UNPROCESSABLE_CONTENT)
  public Errors handleMethodArgumentNotValidException(MethodArgumentNotValidException ex) {
    logExceptionMessage(ex);
    var errorList = ex.getBindingResult().getFieldErrors()
      .stream()
      .map(error -> new Error()
        // Extract the error message from MethodArgumentNotValidException
        .message(error.getField() + " " +  error.getDefaultMessage())
        .type(ErrorHelper.ErrorType.EXTERNAL.getTypeCode())
        .code(VALIDATION_ERROR.name())
        .addParametersItem(new Parameter().key(error.getField()).value(String.valueOf(error.getRejectedValue()))))
      .toList();

    return new Errors()
      .errors(errorList)
      .totalRecords(errorList.size());
  }

  @ExceptionHandler(ServicePointException.class)
  @ResponseStatus(HttpStatus.UNPROCESSABLE_CONTENT)
  public Errors handleInvalidServicePointException(ServicePointException ex) {
    logExceptionMessage(ex);
    var errorList = ex.getInvalidIds()
      .stream()
      .map(id -> new Error()
        // Extract the error message from the ServicePointException
        .message(String.format(ex.getMessage(), id))
        .type(ErrorHelper.ErrorType.EXTERNAL.getTypeCode())
        .code(VALIDATION_ERROR.name()))
      .toList();

    return new Errors()
      .errors(errorList)
      .totalRecords(errorList.size());
  }

  @ExceptionHandler(IdMismatchException.class)
  @ResponseStatus(HttpStatus.UNPROCESSABLE_CONTENT)
  public Errors handleIdMismatchException(IdMismatchException ex) {
    logExceptionMessage(ex);
    return createExternalError(ex.getMessage(), VALIDATION_ERROR);
  }

  /**
   * Returns the path of the field Jackson could not read, such as {@code userId} or
   * {@code metadata.createdByUserId}, so that the response neither leaves the field out nor shows Java class names.
   * Empty when the error has no field path.
   */
  private static String fieldPath(DatabindException ex) {
    var field = new StringBuilder();
    for (var reference : ex.getPath()) {
      if (reference.getPropertyName() != null) {
        field.append(field.isEmpty() ? "" : ".").append(reference.getPropertyName());
      } else if (reference.getIndex() >= 0) {
        field.append('[').append(reference.getIndex()).append(']');
      }
    }
    return field.toString();
  }

  private static Class<?> targetType(DatabindException ex) {
    if (ex instanceof MismatchedInputException mismatchedInput) {
      return mismatchedInput.getTargetType();
    }
    if (ex instanceof ValueInstantiationException valueInstantiation && valueInstantiation.getType() != null) {
      return valueInstantiation.getType().getRawClass();
    }
    return null;
  }

  private static String describeExpectedValue(Class<?> type) {
    if (UUID.class.equals(type)) {
      return " must be a valid UUID";
    }
    if (type != null && type.isEnum()) {
      return " must be one of " + Arrays.toString(type.getEnumConstants());
    }
    return " has an invalid value";
  }

  private void logExceptionMessage(Exception ex) {
    log.warn("Exception occurred ", ex);
  }

}
