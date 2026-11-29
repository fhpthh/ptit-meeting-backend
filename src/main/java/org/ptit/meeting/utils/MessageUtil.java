package org.ptit.meeting.utils;

import java.util.Locale;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Component;

@Component
public class MessageUtil {

  private final MessageSource messageSource;

  public MessageUtil(MessageSource messageSource) {
    this.messageSource = messageSource;
  }

  public String getMessage(String key, Object... args) {
    return messageSource.getMessage(key, args, key, LocaleContextHolder.getLocale());
  }

  // Dùng cho background scheduler/bot (không có HTTP Accept-Language header).
  public String getMessage(String key, Locale locale, Object... args) {
    Locale targetLocale = locale != null ? locale : LocaleContextHolder.getLocale();
    return messageSource.getMessage(key, args, key, targetLocale);
  }
}
