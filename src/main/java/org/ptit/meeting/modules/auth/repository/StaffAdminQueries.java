package org.ptit.meeting.modules.auth.repository;

public final class StaffAdminQueries {
  public static final String SEARCH = """
      SELECT u FROM User u WHERE u.accountType = :type
        AND (:status IS NULL OR u.status = :status)
        AND (:keyword IS NULL OR LOWER(u.fullName) LIKE :keyword ESCAPE '!'
          OR LOWER(u.email) LIKE :keyword ESCAPE '!'
          OR LOWER(u.code) LIKE :keyword ESCAPE '!'
          OR LOWER(u.department) LIKE :keyword ESCAPE '!')
      """;

  private StaffAdminQueries() {}
}
