package io.github.seadmustafa.citedrag.research;

import io.github.seadmustafa.citedrag.answer.Answers;
import io.github.seadmustafa.citedrag.answer.Event;
import io.github.seadmustafa.citedrag.answer.Event.State;
import io.github.seadmustafa.citedrag.retrieval.Retrieval;
import io.github.seadmustafa.citedrag.retrieval.Trace;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * A hard question in at most six steps. Each step is an ordinary search and an ordinary answer, for the same reader.
 * A step that finds nothing stays in the list, so the reader sees what is missing.
 */
@Component
public class Research implements Answers.Course {
  public static final int MOST_STEPS = 6;
  private static final Logger log = LoggerFactory.getLogger(Research.class);

  private final Retrieval retrieval;

  Research(Retrieval retrieval) { this.retrieval = retrieval; }

  @Override public String mode() { return "research"; }
  @Override public String fingerprint() { return Plan.TASK + Plan.MOST + "/" + MOST_STEPS; }

  /** What is searched for when no model can divide the question. */
  public static List<String> withoutModel(String question) { return Plan.split(question); }

  /**
   * @param read the passages behind a reference, or null for a step that searches
   * @param part the planned question it belongs to
   */
  private record Task(String question, String because, List<Trace.Found> read, String part) {
    String toAnswer() { return read == null ? part : "What does %s add to the answer to this question? %s".formatted(question.substring("Read ".length()), part); }
  }

  @Override
  public void take(Answers.Run run) {
    var tasks = new ArrayList<Task>();
    for (var part : plan(run)) tasks.add(new Task(part, null, null, part));
    var states = new ArrayList<State>(tasks.stream().map(_ -> State.WAITING).toList());
    run.show(steps(tasks, states));

    var given = new HashMap<UUID, Trace.Found>();
    var cited = new HashSet<UUID>();
    var followed = new HashSet<String>();
    for (int i = 0; i < tasks.size(); i++) {
      var task = tasks.get(i);
      states.set(i, State.SEARCHING);
      run.show(steps(tasks, states));

      var passages = task.read() != null ? task.read() : run.search(task.question(), i + 1).kept();
      passages.forEach(p -> given.put(p.passageId(), p));
      var written = run.write(task.toAnswer(), passages, i + 1);
      states.set(i, passages.isEmpty() ? State.NOTHING : written.quoted() ? State.QUOTED : written.claims().isEmpty() ? State.NOTHING : State.FOUND);

      // Only what an answer rests on is followed. A quote may have nothing to do with the question.
      if (!written.quoted()) {
        var sources = written.claims().stream().flatMap(c -> c.passageIds().stream()).distinct().toList();
        cited.addAll(sources);
        for (var source : sources) for (var next : follow(given.get(source), task, cited, followed)) if (tasks.size() < MOST_STEPS) { tasks.add(next); states.add(State.WAITING); }
      }
      run.show(steps(tasks, states));
    }
  }

  private static List<String> plan(Answers.Run run) {
    var reply = run.reply(Plan.TASK, run.question());
    var plan = reply.flatMap(Plan::read);
    if (reply.isPresent() && plan.isEmpty()) log.warn("The plan could not be used. The question is divided by rule.");
    return plan.orElseGet(() -> Plan.split(run.question()));
  }

  private List<Task> follow(Trace.Found source, Task from, Set<UUID> cited, Set<String> followed) {
    var tasks = new ArrayList<Task>();
    for (var to : References.in(source.text())) {
      if (!followed.add(source.documentId() + " " + to.number())) continue;
      var passages = retrieval.numbered(source.passageId(), to.number());
      if (passages.stream().allMatch(p -> cited.contains(p.passageId()))) continue;
      tasks.add(new Task("Read " + to, References.because(to, source.heading()), passages, from.part()));
    }
    return tasks;
  }

  private static Event.Steps steps(List<Task> tasks, List<State> states) {
    var steps = new ArrayList<Event.Step>();
    for (int i = 0; i < tasks.size(); i++) steps.add(new Event.Step(i + 1, tasks.get(i).question(), tasks.get(i).because(), states.get(i)));
    return new Event.Steps(List.copyOf(steps));
  }
}
