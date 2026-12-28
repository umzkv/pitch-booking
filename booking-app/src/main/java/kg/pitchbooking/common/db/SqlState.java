package kg.pitchbooking.common.db;

import java.sql.SQLException;

/** PostgreSQL error codes that are part of normal concurrent operation. */
public final class SqlState {

    public static final String UNIQUE_VIOLATION = "23505";
    public static final String EXCLUSION_VIOLATION = "23P01";
    public static final String DEADLOCK_DETECTED = "40P01";

    private SqlState() {
    }

    /** Returns the SQLState of the underlying JDBC exception or an empty string. */
    public static String of(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sqlException && sqlException.getSQLState() != null) {
                return sqlException.getSQLState();
            }
        }
        return "";
    }
}
