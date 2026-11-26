package com.medqueue.config;

import java.util.LinkedHashMap;
import java.util.Map;

public final class Json {
  private Json() {}

  /** Builds an ordered map from key, value, key, value ... (null values are allowed). */
  public static Map<String, Object> m(Object... kv) {
    Map<String, Object> out = new LinkedHashMap<>();
    for (int i = 0; i + 1 < kv.length; i += 2) {
      out.put(String.valueOf(kv[i]), kv[i + 1]);
    }
    return out;
  }
}
