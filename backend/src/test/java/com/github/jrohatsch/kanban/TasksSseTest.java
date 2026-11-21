package com.github.jrohatsch.kanban;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.io.IOException;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.github.jrohatsch.kanban.service.SseBroadcastService;

class TasksSseTest {

    @SuppressWarnings("unchecked")
    private Set<SseEmitter> emitters(SseBroadcastService service) throws Exception {
        Field field = SseBroadcastService.class.getDeclaredField("emitters");
        field.setAccessible(true);
        return (Set<SseEmitter>) field.get(service);
    }

    @Test
    void supports100ConcurrentConnections() throws Exception {
        SseBroadcastService service = new SseBroadcastService();
        ExecutorService executor = Executors.newFixedThreadPool(20);
        List<Future<SseEmitter>> connections = new ArrayList<>();

        try {
            for (int i = 0; i < 100; i++) {
                connections.add(executor.submit(service::subscribe));
            }

            for (Future<SseEmitter> connection : connections) {
                assertThat(connection.get(5, TimeUnit.SECONDS)).isNotNull();
            }

            assertThat(emitters(service)).hasSize(100);

            for (SseEmitter emitter : emitters(service)) {
                emitter.complete();
            }
        } finally {
            executor.shutdownNow();
            assertThat(executor.awaitTermination(5, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void broadcastsToAllMockedConnections() throws Exception {
        SseBroadcastService service = new SseBroadcastService();
        Set<SseEmitter> emitters = emitters(service);

        for (int i = 0; i < 100; i++) {
            emitters.add(mock(SseEmitter.class));
        }

        service.notifyBackendUpdated();

        for (SseEmitter emitter : emitters) {
            verify(emitter).send(any(SseEmitter.SseEventBuilder.class));
        }
    }

    @Test
    void removesMockedConnectionWhenBroadcastFails() throws Exception {
        SseBroadcastService service = new SseBroadcastService();

        SseEmitter healthyEmitter = mock(SseEmitter.class);
        SseEmitter failedEmitter = mock(SseEmitter.class);
        doThrow(new IOException("connection closed")).when(failedEmitter)
                .send(any(SseEmitter.SseEventBuilder.class));

        Set<SseEmitter> emitters = emitters(service);
        emitters.add(healthyEmitter);
        emitters.add(failedEmitter);

        service.notifyBackendUpdated();

        assertThat(emitters).containsExactly(healthyEmitter);
        verify(healthyEmitter).send(any(SseEmitter.SseEventBuilder.class));
        verify(failedEmitter).completeWithError(any(IOException.class));
    }
}
