package io.github.seadmustafa.citedrag.access;

/** A rule forbids it. The message is written for the person who tried. */
public class Refused extends RuntimeException {
  public Refused(String reason) { super(reason); }
}
