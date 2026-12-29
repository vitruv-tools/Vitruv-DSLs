package tools.vitruv.dsls.reactions.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.inject.Injector;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.xtext.EcoreUtil2;
import org.eclipse.xtext.resource.XtextResourceSet;
import tools.vitruv.dsls.reactions.ReactionsLanguageStandaloneSetup;
import tools.vitruv.dsls.reactions.language.toplevelelements.ReactionsFile;
import tools.vitruv.dsls.reactions.language.toplevelelements.ReactionsSegment;

/** Parses Reactions for the tests. */
final class TestReactions {
  private static final Injector INJECTOR =
      new ReactionsLanguageStandaloneSetup().createInjectorAndDoEMFRegistration();

  private TestReactions() {}

  /** Parses the files together and returns the segment of the first one. */
  static ReactionsSegment parse(String... files) {
    return parseAll(files).get(0);
  }

  /** Parses the files together and returns the segment of each one. */
  static List<ReactionsSegment> parseAll(String... files) {
    List<Resource> resources = load(files);
    for (Resource resource : resources) {
      EcoreUtil2.resolveAll(resource);
      assertEquals(List.of(), resource.getErrors());
    }
    return resources.stream().map(TestReactions::segmentOf).toList();
  }

  /** Like {@link #parse(String...)}, for files whose references can't be resolved. */
  static ReactionsSegment parseWithUnresolvedReferences(String... files) {
    return segmentOf(load(files).get(0));
  }

  private static List<Resource> load(String... files) {
    XtextResourceSet resourceSet = INJECTOR.getInstance(XtextResourceSet.class);
    List<Resource> resources = new ArrayList<>();
    for (String file : files) {
      Resource resource =
          resourceSet.createResource(URI.createURI("test" + resources.size() + ".reactions"));
      try {
        resource.load(
            new ByteArrayInputStream(file.getBytes(StandardCharsets.UTF_8)), Map.of());
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
      assertEquals(List.of(), resource.getErrors());
      resources.add(resource);
    }
    return resources;
  }

  private static ReactionsSegment segmentOf(Resource resource) {
    return ((ReactionsFile) resource.getContents().get(0)).getReactionsSegments().get(0);
  }
}
