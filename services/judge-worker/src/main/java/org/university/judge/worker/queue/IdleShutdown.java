package org.university.judge.worker.queue;

import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ApplicationContext;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;
import org.university.judge.worker.config.ScalingProperties;

/**
 * Scale-to-zero: when {@code judge.worker.scaling.idle-shutdown} is set, the worker exits with status 0
 * after that long with an empty queue and no running evaluation. Shutdown goes through the normal
 * Spring lifecycle, so {@link WorkerLoop#stop()} still lets in-flight work finish and anything
 * unfinished stays pending in Redis for the next worker.
 */
@Component
public class IdleShutdown implements SmartLifecycle {

    private static final Logger LOG = LoggerFactory.getLogger(IdleShutdown.class);

    private final WorkerLoop loop;
    private final ScalingProperties scaling;
    private final ApplicationContext context;
    private volatile boolean running;
    private Thread watcher;

    public IdleShutdown(WorkerLoop loop, ScalingProperties scaling, ApplicationContext context) {
        this.loop = loop;
        this.scaling = scaling;
        this.context = context;
    }

    @Override
    public void start() {
        running = true;
        if (scaling.idleShutdown().isZero()) return;
        LOG.info("Idle shutdown enabled after {}", scaling.idleShutdown());
        watcher = Thread.ofPlatform().daemon().name("judge-idle-shutdown").start(this::watch);
    }

    private void watch() {
        Duration check = Duration.ofSeconds(Math.max(1, Math.min(5, scaling.idleShutdown().toSeconds())));
        while (running) {
            try {
                Thread.sleep(check);
            } catch (InterruptedException stopped) {
                return;
            }
            if (running && loop.isRunning() && loop.idleFor().compareTo(scaling.idleShutdown()) >= 0) {
                LOG.info("No work for {}; exiting so the autoscaler can release this worker", scaling.idleShutdown());
                running = false;
                // A separate non-daemon thread: closing the context stops this watcher's lifecycle too.
                Thread.ofPlatform().name("judge-idle-exit").start(() -> System.exit(SpringApplication.exit(context, () -> 0)));
                return;
            }
        }
    }

    @Override
    public void stop() {
        running = false;
        if (watcher != null) watcher.interrupt();
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    /** Lower phase than WorkerLoop: started first, stopped last; it only acts while the loop is running. */
    @Override
    public int getPhase() {
        return Integer.MAX_VALUE - 100;
    }
}
