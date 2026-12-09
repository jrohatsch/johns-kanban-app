package com.github.jrohatsch.kanban.service;

import java.io.IOException;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Service
public class SseBroadcastService {
    private static final Logger logger = LoggerFactory.getLogger(SseBroadcastService.class);

    private final Set<SseEmitter> emitters = new CopyOnWriteArraySet<>();

    public SseEmitter subscribe() {
        SseEmitter emitter = new SseEmitter(0L);
        emitters.add(emitter);

        emitter.onCompletion(() -> emitters.remove(emitter));
        emitter.onTimeout(() -> {
            emitters.remove(emitter);
            emitter.complete();
        });
        emitter.onError(error -> emitters.remove(emitter));

        return emitter;
    }

    public void notifyBackendUpdated() {
        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(SseEmitter.event()
                        .name("tasks-updated")
                        .data("updated"));
            } catch (IOException | IllegalStateException e) {
                logger.warn("SSE emitter failed: {}", e.getMessage());
                emitters.remove(emitter);
                try {
                    emitter.complete();
                } catch (IllegalStateException ignored) {
                    // The response may already have failed; it must not affect the mutation.
                }
            }
        }
    }

    public Set<SseEmitter> getEmitters() {
        return emitters;
    }
}
