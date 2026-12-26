package tools.vitruv.dsls.reactions.analysis.cli;

import com.google.inject.Injector;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.emf.ecore.xmi.impl.EcoreResourceFactoryImpl;
import org.eclipse.xtext.resource.XtextResourceSet;
import tools.vitruv.dsls.common.elements.MetamodelImport;
import tools.vitruv.dsls.reactions.ReactionsLanguageStandaloneSetup;
import tools.vitruv.dsls.reactions.language.toplevelelements.ReactionsFile;
import tools.vitruv.dsls.reactions.language.toplevelelements.ReactionsSegment;

/**
 * Loads Reactions files and the metamodels they use. The code generated for the metamodels and the
 * utility classes that the Reactions use have to be on the same classpath as this class, because
 * EMF and Xtext look for them there.
 */
final class ReactionsLoader {
  private static final String REACTIONS_EXTENSION = ".reactions";
  private static final String ECORE_EXTENSION = ".ecore";

  /** A reactions segment and the name of its file, as the report shows it. */
  record LoadedSegment(ReactionsSegment segment, String file) {}

  private ReactionsLoader() {}

  /** Returns the segments of the files, and of the Reactions files in the folders. */
  static List<LoadedSegment> loadReactions(Collection<Path> filesAndFolders)
      throws AnalysisException, IOException {
    Map<Path, String> files = new LinkedHashMap<>();
    for (Path path : filesAndFolders) {
      addReactionsFiles(path, files);
    }
    if (files.isEmpty()) {
      throw new AnalysisException("there are no Reactions files in " + filesAndFolders);
    }
    Injector injector = new ReactionsLanguageStandaloneSetup().createInjectorAndDoEMFRegistration();
    XtextResourceSet resourceSet = injector.getInstance(XtextResourceSet.class);
    // all files have to be loaded before the references between them can be resolved
    Map<Resource, String> resources = new LinkedHashMap<>();
    files.forEach((path, name) -> resources.put(
        resourceSet.getResource(URI.createFileURI(path.toAbsolutePath().toString()), true), name));
    List<String> errors = new ArrayList<>();
    List<LoadedSegment> segments = new ArrayList<>();
    resources.forEach((resource, name) -> {
      EcoreUtil.resolveAll(resource);
      resource.getErrors().forEach(error ->
          errors.add(name + ":" + error.getLine() + ": " + error.getMessage()));
      for (EObject content : resource.getContents()) {
        if (content instanceof ReactionsFile file) {
          file.getReactionsSegments()
              .forEach(segment -> segments.add(new LoadedSegment(segment, name)));
        }
      }
    });
    if (!errors.isEmpty()) {
      throw new AnalysisException(
          "the Reactions have errors:\n  " + String.join("\n  ", errors));
    }
    return segments;
  }

  private static void addReactionsFiles(Path path, Map<Path, String> result)
      throws AnalysisException, IOException {
    if (Files.isDirectory(path)) {
      try (Stream<Path> files = Files.walk(path)) {
        files.filter(file -> file.toString().endsWith(REACTIONS_EXTENSION))
            .filter(Files::isRegularFile)
            .sorted()
            .forEach(file -> result.putIfAbsent(file.toAbsolutePath().normalize(),
                path.relativize(file).toString().replace('\\', '/')));
      }
    } else if (Files.isRegularFile(path)) {
      result.putIfAbsent(path.toAbsolutePath().normalize(), path.getFileName().toString());
    } else {
      throw new AnalysisException("there is no Reactions file or folder " + path);
    }
  }

  /** Returns the packages that the files of the segments import. */
  static List<EPackage> metamodelsOf(Collection<LoadedSegment> segments) {
    return segments.stream()
        .map(loaded -> (ReactionsFile) loaded.segment().eContainer())
        .flatMap(file -> file.getMetamodelImports().stream())
        .map(MetamodelImport::getPackage)
        .distinct()
        .toList();
  }

  /**
   * Returns the packages of a metamodel.
   *
   * @param metamodel the namespace URI of the metamodel or the path of its Ecore file. The file
   *     only tells the namespace URI; the package is the one of the generated code.
   */
  static List<EPackage> metamodel(String metamodel) throws AnalysisException {
    List<String> nsUris =
        metamodel.endsWith(ECORE_EXTENSION) ? nsUrisIn(metamodel) : List.of(metamodel);
    List<EPackage> result = new ArrayList<>();
    for (String nsUri : nsUris) {
      EPackage ePackage = EPackage.Registry.INSTANCE.getEPackage(nsUri);
      if (ePackage == null) {
        throw new AnalysisException(
            "the classpath doesn't contain the generated code of the metamodel " + nsUri);
      }
      result.add(ePackage);
    }
    return result;
  }

  private static List<String> nsUrisIn(String ecoreFile) throws AnalysisException {
    ResourceSetImpl resourceSet = new ResourceSetImpl();
    resourceSet.getResourceFactoryRegistry().getExtensionToFactoryMap()
        .put("*", new EcoreResourceFactoryImpl());
    try {
      Resource resource = resourceSet.getResource(
          URI.createFileURI(Path.of(ecoreFile).toAbsolutePath().toString()), true);
      return resource.getContents().stream()
          .filter(EPackage.class::isInstance)
          .map(content -> ((EPackage) content).getNsURI())
          .toList();
    } catch (RuntimeException e) {
      throw new AnalysisException("can't read the metamodel " + ecoreFile, e);
    }
  }
}
