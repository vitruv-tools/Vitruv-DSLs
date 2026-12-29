package tools.vitruv.dsls.reactions.analysis.cli;

/** The analysis can't run, for example because a Reactions file has errors. */
final class AnalysisException extends Exception {
  private static final long serialVersionUID = 1L;

  AnalysisException(String message) {
    super(message);
  }

  AnalysisException(String message, Throwable cause) {
    super(message, cause);
  }
}
