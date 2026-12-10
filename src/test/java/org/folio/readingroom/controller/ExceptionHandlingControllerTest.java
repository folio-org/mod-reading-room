package org.folio.readingroom.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.sql.SQLException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

class ExceptionHandlingControllerTest {

  private static final String FIXED_CONFLICT_MESSAGE =
    "Data integrity violation: the record conflicts with existing data.";

  private final ExceptionHandlingController controller = new ExceptionHandlingController();

  @Test
  void handleDataIntegrityViolation_hidesDatabaseText() {
    var ex = new DataIntegrityViolationException("could not execute statement",
      new SQLException("ERROR: duplicate key value violates unique constraint \"pk_accesslog_id\"  Detail: Key "
        + "(id)=(7a5abc9f-f3d7-4856-b8d7-6712462ca008) already exists."));

    var error = controller.handleDataIntegrityViolationException(ex).getErrors().get(0);

    assertEquals(FIXED_CONFLICT_MESSAGE, error.getMessage());
    assertEquals("DUPLICATE_ERROR", error.getCode());
    assertFalse(error.getMessage().contains("pk_accesslog_id"));
  }

  @Test
  void handleDataIntegrityViolation_keepsForeignKeyMessage() {
    var ex = new DataIntegrityViolationException("could not execute statement",
      new SQLException("ERROR: insert or update on table \"access_log\" violates foreign key constraint "
        + "\"fk_rr_accessLog_id\""));

    var error = controller.handleDataIntegrityViolationException(ex).getErrors().get(0);

    assertEquals("Foreign key constraint violation: The referenced data does not exist.", error.getMessage());
    assertEquals("DUPLICATE_ERROR", error.getCode());
  }

  @Test
  void handleDataIntegrityViolation_withoutRootCause_returnsFixedText() {
    var ex = new DataIntegrityViolationException("x");

    var error = controller.handleDataIntegrityViolationException(ex).getErrors().get(0);

    assertEquals(FIXED_CONFLICT_MESSAGE, error.getMessage());
  }
}
