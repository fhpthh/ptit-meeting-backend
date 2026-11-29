package org.ptit.meeting.modules.notification.constant;

public final class NotificationErrorConstants {

  public static final String NOT_FOUND = "error.notification.not-found";
  public static final String RECIPIENT_NOT_FOUND = "error.notification.recipient-not-found";
  public static final String ACCESS_DENIED = "error.notification.access-denied";
  public static final String CLASS_SECTION_FORBIDDEN = "error.notification.class-section-forbidden";
  public static final String TARGET_SCOPE_INVALID = "error.notification.target-scope-invalid";
  public static final String TARGET_ROLE_INVALID = "error.notification.target-role-invalid";
  public static final String TARGET_DEPARTMENT_REQUIRED = "error.notification.target-department-required";
  public static final String TARGET_CLASS_SECTIONS_REQUIRED = "error.notification.target-class-sections-required";
  public static final String TARGET_USERS_REQUIRED = "error.notification.target-users-required";
  public static final String TARGET_USER_EMAILS_NOT_FOUND = "error.notification.target-user-emails-not-found";
  public static final String RECIPIENTS_EMPTY = "error.notification.recipients-empty";
  public static final String RECIPIENTS_LIMIT_EXCEEDED = "error.notification.recipients-limit-exceeded";
  public static final String STUDENT_NOT_IN_CLASS_SECTIONS = "error.notification.student-not-in-class-sections";
  public static final String REMINDER_MINUTES_INVALID = "error.notification.reminder-minutes-invalid";
  public static final String ZALO_DISABLED = "error.notification.zalo.disabled";
  public static final String ZALO_WEBHOOK_UNAUTHORIZED = "error.notification.zalo.webhook-unauthorized";
  public static final String ZALO_OTP_INVALID = "error.notification.zalo.otp-invalid";
  public static final String ZALO_LINK_NOT_FOUND = "error.notification.zalo.link-not-found";

  private NotificationErrorConstants() {
  }
}
