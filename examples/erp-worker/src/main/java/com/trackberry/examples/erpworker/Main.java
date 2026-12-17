package com.trackberry.examples.erpworker;

import com.trackberry.AuthenticationException;
import com.trackberry.PermissionException;
import com.trackberry.Trackberry;
import com.trackberry.TrackberryException;
import java.io.PrintStream;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Runs the worker against the demo ERP. Reads the token from {@code TRACKBERRY_API_TOKEN} and
 * refuses any organization that is not an ERP sandbox: the demo ERP would mark real shipments as
 * imported. {@code --once} runs both polls and exits; otherwise it runs until Ctrl+C.
 *
 * <p>Options: {@code --once}, {@code --state FILE} (default worker-state.json), {@code --erp FILE}
 * (default demo-erp.json). {@code TRACKBERRY_BASE_URL} points the client elsewhere (for tests).
 */
public final class Main {
  static final Duration WORK_EVERY = Duration.ofMinutes(5);
  static final Duration DATES_EVERY = Duration.ofMinutes(30);

  private Main() {}

  public static void main(String[] args) {
    System.exit(run(args, System.getenv(), Clock.systemUTC(), System.err));
  }

  static int run(String[] args, Map<String, String> env, Clock clock, PrintStream err) {
    boolean once = false;
    Path stateFile = Path.of("worker-state.json");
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

    try {
      if (!client.isSandbox()) {
        err.println("This token belongs to a production organization. The demo ERP would mark real shipments"
            + " as imported, so this example only runs against an ERP sandbox. Refusing to start.");
        return 1;
      }
      ErpWorker worker = new ErpWorker(client, new DemoErp(erpFile), WorkerState.load(stateFile), clock);
      return once ? runOnce(worker) : runForever(worker, clock);
    } catch (AuthenticationException | PermissionException e) {
      err.println("The API refused the token (HTTP " + e.getStatusCode() + ", request id " + e.getRequestId()
          + "): " + e.getMessage() + " Check that it is current and has write access. Stopping.");
      return 1;
    } catch (TrackberryException e) {
      err.println("Could not reach Trackberry: " + e.getMessage() + " (request id " + e.getRequestId() + ")");
      return 1;
    }
  }

  private static int runOnce(ErpWorker worker) {
    boolean work = worker.workPoll();
    boolean dates = worker.datesPoll();
    return work && dates ? 0 : 1;
  }

  /** Work every 5 minutes, dates every 30. Ctrl+C lets the pass in progress finish, then exits. */
  private static int runForever(ErpWorker worker, Clock clock) {
    CountDownLatch stop = new CountDownLatch(1);
    Thread main = Thread.currentThread();
    Runtime.getRuntime().addShutdownHook(new Thread(() -> {
      stop.countDown();
      try {
        main.join(); // the JVM exits when hooks end: wait for the pass in progress
      } catch (InterruptedException ignored) {
        // exiting anyway
      }
    }));
    java.time.Instant nextDates = clock.instant();
    try {
      do {
        worker.workPoll();
        if (!clock.instant().isBefore(nextDates)) {
          worker.datesPoll();
          nextDates = clock.instant().plus(DATES_EVERY);
        }
      } while (!stop.await(WORK_EVERY.toSeconds(), TimeUnit.SECONDS));
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    return 0;
  }
}
