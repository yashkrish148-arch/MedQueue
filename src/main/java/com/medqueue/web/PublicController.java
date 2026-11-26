package com.medqueue.web;

import com.medqueue.config.*;
import com.medqueue.model.*;
import com.medqueue.repo.*;
import com.medqueue.service.QueueService;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

/** Hospital wall screens. No login, and only tokens are shown, never names or reasons. */
@RestController
@RequestMapping("/api/public")
public class PublicController {
  private final QueueService queue;

  public PublicController(QueueService queue) {
    this.queue = queue;
  }

  @GetMapping("/screens")
  public List<Object> screens() {
    List<Object> out = new ArrayList<>();
    for (String key : queue.allKeys()) {
      QueueService.QInfo q = queue.info(key);
      out.add(Json.m("key", key, "name", q.name, "room", q.room));
    }
    return out;
  }

  @GetMapping("/screens/{key}")
  public Map<String, Object> screen(@PathVariable String key) {
    if (!queue.allKeys().contains(key)) throw new ApiException(404, "No such screen");
    QueueService.QInfo q = queue.info(key);
    List<String> now = new ArrayList<>();
    for (QueueEntry e : queue.serving(key)) now.add(e.tokenLabel);
    List<String> next = new ArrayList<>();
    for (QueueEntry e : queue.waiting(key)) {
      if (next.size() < 8) next.add(e.tokenLabel);
    }
    boolean onLeave = q.doctor != null && queue.onLeave(q.doctor);
    return Json.m("key", key, "name", q.name, "room", q.room, "onLeave", onLeave, "nowServing", now, "next", next,
        "time", Tm.now().toLocalTime().withSecond(0).toString());
  }
}
