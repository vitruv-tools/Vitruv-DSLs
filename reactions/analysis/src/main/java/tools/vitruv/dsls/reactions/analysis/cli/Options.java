package tools.vitruv.dsls.reactions.analysis.cli;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** The options of a command. Every option has a value and can be given several times. */
final class Options {
  private final Map<String, List<String>> values = new LinkedHashMap<>();

  /** The command line is wrong. */
  static final class UsageException extends Exception {
    private static final long serialVersionUID = 1L;

    UsageException(String message) {
      super(message);
    }
  }

  /**
   * Reads the options.
   *
   * @param args option names, each followed by its value
   * @param allowed the names of the options that the command has
   */
  Options(List<String> args, Set<String> allowed) throws UsageException {
    for (int i = 0; i < args.size(); i += 2) {
      String name = args.get(i);
      if (!allowed.contains(name)) {
        throw new UsageException("unknown option " + name);
      }
      if (i + 1 == args.size()) {
        throw new UsageException("the value of " + name + " is missing");
      }
      values.computeIfAbsent(name, option -> new ArrayList<>()).add(args.get(i + 1));
    }
  }

  /** Returns all values of an option, which can be none. */
  List<String> all(String name) {
    return values.getOrDefault(name, List.of());
  }

  /** Returns the value of an option that can be left out, but not given several times. */
  Optional<String> optional(String name) throws UsageException {
    List<String> given = all(name);
    if (given.size() > 1) {
      throw new UsageException(name + " can only be given once");
    }
    return given.stream().findFirst();
  }

  /** Returns the value of an option that has to be given exactly once. */
  String required(String name) throws UsageException {
    return optional(name).orElseThrow(() -> new UsageException(name + " is missing"));
  }
}
