package com.medqueue.service;

/** Plug in MSG91, Twilio or Firebase here. India needs DLT-registered templates for OTP SMS. */
public interface SmsSender {
  void send(String mobile, String text);
}
