package com.stoneawakening.launcher.service;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;

/** Запущенный процесс Minecraft: остановка, хвост лога и уведомление о завершении. */
public final class LaunchHandle {

    private static final int TAIL_CAPACITY = 1000;

    private final Process process;
    private final OfflineSkinServer offlineSkinServer;
    private final List<String> warnings;
    private final Path logFile;
    private final Deque<String> tail = new ArrayDeque<>();
    private final CompletableFuture<Integer> exitFuture = new CompletableFuture<>();
    private final AtomicBoolean stopRequested = new AtomicBoolean(false);

    LaunchHandle(Process process, OfflineSkinServer offlineSkinServer, List<String> warnings, Path logFile) {
        this.process = process;
        this.offlineSkinServer = offlineSkinServer == null ? null : offlineSkinServer;
        this.warnings = warnings == null ? List.of() : List.copyOf(warnings);
        this.logFile = logFile;
    }

    public long pid() {
        return process.pid();
    }

    public Path logFile() {
        return logFile;
    }

    public List<String> warnings() {
        return warnings;
    }

    public boolean isAlive() {
        return process.isAlive();
    }

    public boolean isStopRequested() {
        return stopRequested.get();
    }

    public CompletableFuture<Integer> exitFuture() {
        return exitFuture;
    }

    /** Регистрирует обработчик завершения. Если игра уже завершилась, обработчик вызовется сразу. */
    public void onExit(BiConsumer<Integer, List<String>> callback) {
        exitFuture.thenAccept(code -> callback.accept(code, lastLines(100)));
    }

    public List<String> lastLines(int maxLines) {
        synchronized (tail) {
            int skip = Math.max(0, tail.size() - Math.max(0, maxLines));
            List<String> result = new ArrayList<>(Math.max(0, tail.size() - skip));
            int index = 0;
            for (String line : tail) {
                if (index++ >= skip) {
                    result.add(line);
                }
            }
            return result;
        }
    }

    public List<String> lastLines() {
        return lastLines(100);
    }

    /** Мягко останавливает игру: сначала destroy(), через 5 секунд — destroyForcibly(). */
    public void stop() {
        if (!stopRequested.compareAndSet(false, true)) {
            return;
        }
        try {
            process.descendants().forEach(ProcessHandle::destroy);
            process.destroy();
        } catch (Exception ignored) {
            // процесс уже завершился
        }
        CompletableFuture.delayedExecutor(5, TimeUnit.SECONDS).execute(() -> {
            if (process.isAlive()) {
                process.descendants().forEach(ProcessHandle::destroyForcibly);
                process.destroyForcibly();
            }
        });
    }

    Process process() {
        return process;
    }

    void addLine(String line) {
        synchronized (tail) {
            tail.addLast(line);
            while (tail.size() > TAIL_CAPACITY) {
                tail.removeFirst();
            }
        }
    }

    void complete(int exitCode) {
        if (offlineSkinServer != null) {
            offlineSkinServer.stop();
        }
        exitFuture.complete(exitCode);
    }
}
