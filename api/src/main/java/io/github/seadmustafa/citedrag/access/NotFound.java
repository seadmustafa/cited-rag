package io.github.seadmustafa.citedrag.access;

/** It is not there, or this person may not know that it is. The two are never told apart. */
public class NotFound extends RuntimeException {
  public NotFound() { super("There is nothing here that you can open."); }
}
