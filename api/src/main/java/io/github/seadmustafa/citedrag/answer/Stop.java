package io.github.seadmustafa.citedrag.answer;

import java.util.function.Supplier;

/**
 * Lets another thread end an answer that nobody reads any more. It interrupts the worker only while that waits for the model.
 * A database connection that is interrupted would be lost.
 */
public final class Stop {
  /** Thrown inside the answer once it was asked to stop. */
  static final class Stopped extends RuntimeException { Stopped() { super(null, null, false, false); } }

  private volatile boolean asked;
  private Thread waiting;

  public synchronized void ask() {
    asked = true;
    if (waiting != null) waiting.interrupt();
  }

  void check() { if (asked) throw new Stopped(); }

  <T> T whileWaiting(Supplier<T> call) {
    synchronized (this) { check(); waiting = Thread.currentThread(); }
    try { return call.get(); }
    catch (RuntimeException e) { check(); throw e; }
    finally {
      synchronized (this) { waiting = null; }
      Thread.interrupted();
    }
  }
}
