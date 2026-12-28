package com.mycompany.tiktok;

import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;
import javax.swing.SwingUtilities;

final class Following {
    private final ReentrantLock desktop = new ReentrantLock(true);
    private final List<Thread> workers;
    private int seconds;
    private int limit;
    private boolean limitReached;
    private final Consumer<String> progress;
    private volatile boolean stopped;
    private int clicks;
    private String failure;

    Following(List<VysorWindows.Window> devices, int seconds, int limit, Consumer<String> progress) {
        this.seconds = seconds;
        this.limit = limit;
        this.progress = progress;
        workers = devices.stream()
                .map(device -> new Thread(() -> run(device), "Follow " + device.title()))
                .toList();
    }

    void start(Consumer<String> finished) {
        workers.forEach(Thread::start);
        new Thread(() -> {
            try {
                for (Thread worker : workers) {
                    worker.join();
                }
            } catch (InterruptedException ex) {
                stop();
                Thread.currentThread().interrupt();
                return;
            }
            String result = limitReached ? "Limit reached" : "Stopped";
            if (failure != null && !limitReached) {
                result = failure;
            }
            String message = result + " (" + clicks + " clicks sent)";
            SwingUtilities.invokeLater(() -> finished.accept(message));
        }, "Follow completion").start();
    }

    synchronized void setSeconds(int seconds) {
        this.seconds = seconds;
        notifyAll();
    }

    synchronized void setLimit(int limit) {
        if (!stopped) {
            this.limit = limit;
            reportProgress();
        }
    }

    private synchronized void reportProgress() {
        String message = clicks + " / " + limit + " clicks sent";
        SwingUtilities.invokeLater(() -> progress.accept(message));
        if (clicks >= limit) {
            limitReached = true;
            stop();
        }
    }

    private synchronized void waitAfterClick(long clickedAt) throws InterruptedException {
        while (!stopped) {
            long remaining = TimeUnit.SECONDS.toNanos(seconds) - (System.nanoTime() - clickedAt);
            if (remaining <= 0) {
                return;
            }
            TimeUnit.NANOSECONDS.timedWait(this, remaining);
        }
    }

    synchronized void stop() {
        stopped = true;
        workers.forEach(Thread::interrupt);
    }

    private void run(VysorWindows.Window device) {
        try {
            while (!stopped) {
                boolean clicked;
                long clickedAt = 0;
                desktop.lockInterruptibly();
                try {
                    if (stopped) {
                        return;
                    }
                    clicked = device.clickFollow(true);
                    if (clicked) {
                        clickedAt = System.nanoTime();
                        synchronized (this) {
                            clicks++;
                            reportProgress();
                        }
                    }
                } catch (InterruptedException ex) {
                    throw ex;
                } catch (Exception ex) {
                    failure = "Could not control " + device.title();
                    String message = failure;
                    SwingUtilities.invokeLater(() -> progress.accept(message));
                    return;
                } finally {
                    desktop.unlock();
                }
                if (clicked) {
                    waitAfterClick(clickedAt);
                } else {
                    Thread.sleep(500);
                }
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}
