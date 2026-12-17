package com.trackberry.examples.erpworker;

import com.trackberry.AuthenticationException;
import com.trackberry.PermissionException;
import com.trackberry.Trackberry;
import com.trackberry.TrackberryException;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Runs the worker against the demo ERP. Reads the token from {@code TRACKBERRY_API_TOKEN} and
 * refuses any organization that is not an ERP sandbox: the demo ERP would mark real shipments as
 * imported. {@code --once} runs both polls and exits; otherwise it runs until Ctrl+C.
 *
 * <p>Options: {@code --once}, {@code --state FILE} (default erp-worker-state.json), {@code --erp
 * FILE} (default demo-erp.json). {@code TRACKBERRY_BASE_URL} points the client elsewhere (for tests).
 *
 * <p>Exit codes: 0 done, 1 stopped (bad token, production organization, unreadable file, or a
 * {@code --once} pass that was cut short or has a shipment to retry), 2 bad arguments.
 */
public final class Main {
  static final Duration WORK_EVERY = Duration.ofMinutes(5);
  static final Duration DATES_EVERY = Duration.ofMinutes(30);
  /** How long a SIGTERM waits for the pass in progress. The state is saved after each shipment anyway. */
  static final Duration STOP_GRACE = Duration.ofSeconds(30);

  private Main() {}

  public static void main(String[] args) {
    System.exit(run(args, System.getenv(), Clock.systemUTC(), System.err));
  }

  static int run(String[] args, Map<String, String> env, Clock clock, PrintStream err) {
    boolean once = false;
    Path stateFile = Path.of("erp-worker-state.json");
    Path erpFile = Path.of("demo-erp.json");
    for (int i = 0; i < args.length; i++) {
      if (args[i].equals("--once")) {
        once = true;
      } else if (args[i].equals("--state") && i + 1 < args.length) {
        stateFile = Path.of(args[++i]);
      } else if (args[i].equals("--erp") && i + 1 < args.length) {
        erpFile = Path.of(args[++i]);
      } else {
        err.println("Usage: Main [--once] [--state FILE] [--erp FILE]");
        return 2;
      }
    }

    String token = env.get(Trackberry.TOKEN_ENV);
    if (token == null || token.isBlank()) {
      err.println(Trackberry.TOKEN_ENV + " is not set. Create an API token with write access in an ERP sandbox"
          + " organization (Settings, API & webhooks) and export it.");
      return 1;
    }
    Trackberry.Builder builder = Trackberry.builder().token(token);
    if (env.get("TRACKBERRY_BASE_URL") != null) builder.baseUrl(env.get("TRACKBERRY_BASE_URL"));
    Trackberry client = builder.build();

    ErpWorker worker;
    try {
      DemoErp erp = new DemoErp(erpFile);
      erp.find(""); // reads the file now: an unreadable one stops us here, naming it
      worker = new ErpWorker(client, erp, WorkerState.load(stateFile), clock);
    } catch (UncheckedIOException e) {
      err.println(e.getMessage() + ". Fix or move the file and start again.");
      return 1;
    }

    try {
      return once ? runOnce(client, worker, err) : runForever(client, worker, clock, err);
    } catch (AuthenticationException | PermissionException e) {
      err.println("The API refused the token (HTTP " + e.getStatusCode() + ", request id " + e.getRequestId()
          + "): " + e.getMessage() + " Check that it is current and has write access. Stopping.");
      return 1;
    }
  }

  /** True when the token belongs to a sandbox; says why and returns false when it does not. */
  private static boolean sandboxOnly(Trackberry client, PrintStream err) {
    if (client.isSandbox()) return true;
    err.println("This token belongs to a production organization. The demo ERP would mark real shipments"
        + " as imported, so this example only runs against an ERP sandbox. Refusing to start.");
    return false;
  }

  private static int runOnce(Trackberry client, ErpWorker worker, PrintStream err) {
    try {
      if (!sandboxOnly(client, err)) return 1;
    } catch (AuthenticationException | PermissionException e) {
      throw e;
    } catch (TrackberryException e) {
      err.println("Could not check the organization: " + e.getMessage() + " (request id " + e.getRequestId() + ")");
      return 1;
    }
    try {
      boolean work = worker.workPoll();
      boolean dates = worker.datesPoll();
      return work && dates ? 0 : 1;
    } catch (AuthenticationException | PermissionException e) {
      throw e;
    } catch (RuntimeException e) {
      err.println("The pass failed: " + e);
      return 1;
    }
  }

  /**
   * Work every 5 minutes, dates every 30. An unexpected error of a pass is logged and the next
   * interval tries again; a refused token stops the loop. Ctrl+C or SIGTERM lets the pass in
   * progress finish, then exits.
   */
  private static int runForever(Trackberry client, ErpWorker worker, Clock clock, PrintStream err) {
    CountDownLatch stop = new CountDownLatch(1); // counted down by the signal
    CountDownLatch done = new CountDownLatch(1); // counted down when the loop is over, however it ended
    // The JVM exits when the hooks end, so the hook waits for the loop (bounded) instead of for the
    // main thread: main may be inside System.exit, waiting for this very hook.
    Runtime.getRuntime().addShutdownHook(new Thread(() -> {
      stop.countDown();
      try {
        done.await(STOP_GRACE.toSeconds(), TimeUnit.SECONDS);
      } catch (InterruptedException ignored) {
        // exiting anyway
      }
    }));
    String reason = "Stopped.";
    try {
      boolean sandbox = false;
      Instant nextDates = clock.instant();
      do {
        if (stop.getCount() == 0) break; // asked to stop before (or between) passes
        try {
          // Checked until it succeeds: a network error or a 5xx at startup is tried again next interval.
          if (!sandbox) {
            if (!sandboxOnly(client, err)) return 1;
            sandbox = true;
          }
          worker.workPoll();
          if (stop.getCount() == 0) break;
          if (!clock.instant().isBefore(nextDates)) {
            worker.datesPoll();
            nextDates = clock.instant().plus(DATES_EVERY);
          }
        } catch (AuthenticationException | PermissionException e) {
          throw e;
        } catch (RuntimeException e) {
          err.println("A pass failed, trying again in " + WORK_EVERY.toMinutes() + " minutes: " + e);
        }
      } while (!stop.await(WORK_EVERY.toSeconds(), TimeUnit.SECONDS));
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    } catch (AuthenticationException | PermissionException e) {
      reason = "Stopped: the token was refused.";
      throw e;
    } finally {
      // Written to err directly: java.util.logging resets its handlers in its own shutdown hook, so a
      // log line written while the JVM is stopping can be lost.
      err.println(reason);
      done.countDown();
    }
    return 0;
  }
}
