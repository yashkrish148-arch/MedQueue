package com.medqueue.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Development sender: prints the SMS in the server log instead of sending it. */
@Service
public class LogSmsSender implements SmsSender {
  private static final Logger log = LoggerFactory.getLogger(LogSmsSender.class);

  @Override
  public void send(String mobile, String text) {
    log.info("SMS to {}: {}", mobile, text);
  }
}
