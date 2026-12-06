package com.ratchetrelay.ui.config;

import java.sql.SQLException;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.support.SQLExceptionTranslator;
import org.sqlite.SQLiteErrorCode;
import org.sqlite.SQLiteException;

/**
 * SQLite's unique and primary key violations as {@link DuplicateKeyException}, as on PostgreSQL.
 * The SQLite driver gives no SQL state, so Spring's own translators cannot tell them from other
 * errors. Anything else goes to the translator Spring would use.
 */
public final class SqliteExceptionTranslator implements SQLExceptionTranslator {

    private final SQLExceptionTranslator fallback;

    public SqliteExceptionTranslator(SQLExceptionTranslator fallback) {
        this.fallback = fallback;
    }

    @Override
    public DataAccessException translate(String task, String sql, SQLException ex) {
        if (ex instanceof SQLiteException e
                && (e.getResultCode() == SQLiteErrorCode.SQLITE_CONSTRAINT_UNIQUE
                        || e.getResultCode() == SQLiteErrorCode.SQLITE_CONSTRAINT_PRIMARYKEY)) {
            return new DuplicateKeyException(task + "; " + e.getMessage(), e);
        }

        return fallback.translate(task, sql, ex);
    }
}
