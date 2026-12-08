package com.ratchetrelay.ui.config.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.ratchetrelay.ui.exception.DatabaseOpenException.Reason;
import java.net.ConnectException;
import java.net.UnknownHostException;
import java.sql.SQLException;
import org.junit.jupiter.api.Test;

/** {@link DatabaseImpl#reason}: why a connection failed, from what the driver threw. */
public class DatabaseImplTest {

  @Test
  void theNetworkTheSqlStateOrElse() {
    assertEquals(
        Reason.DATABASE_UNREACHABLE,
        DatabaseImpl.reason(
            new RuntimeException(new SQLException("failed", "08001", new UnknownHostException()))));
    assertEquals(
        Reason.DATABASE_UNREACHABLE,
        DatabaseImpl.reason(new SQLException("failed", "08001", new ConnectException())));
    assertEquals(Reason.DATABASE_UNREACHABLE, DatabaseImpl.reason(new SQLException("x", "08006")));
    assertEquals(Reason.DATABASE_AUTH_FAILED, DatabaseImpl.reason(new SQLException("x", "28P01")));
    assertEquals(Reason.DATABASE_AUTH_FAILED, DatabaseImpl.reason(new SQLException("x", "28000")));
    assertEquals(Reason.DATABASE_NOT_FOUND, DatabaseImpl.reason(new SQLException("x", "3D000")));
    assertEquals(Reason.DATABASE_ERROR, DatabaseImpl.reason(new SQLException("x", "XX000")));
    assertEquals(Reason.DATABASE_ERROR, DatabaseImpl.reason(new IllegalStateException("x")));
  }
}
