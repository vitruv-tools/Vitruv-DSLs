package tools.vitruv.dsls.reactions.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tools.vitruv.change.propagation.ChangePropagationMode.SINGLE_STEP;
import static tools.vitruv.change.propagation.ChangePropagationMode.TRANSITIVE_CYCLIC;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.CLASS;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.CLASS_RENAMED;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.FAMILY;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.FAMILY_RENAMED;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.INDEX;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.LAST_NAME;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.MALE;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.MEMBER;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.MEMBER_RENAMED;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.ON_CLASS;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.ON_FAMILY;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.ON_MEMBER;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.ON_PERSON;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.PERSON;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.PERSON_RENAMED;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.UML;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.created;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.fallback;
import static tools.vitruv.dsls.reactions.analysis.ExampleNetwork.reaction;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.common.collect.ImmutableSet;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EcorePackage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import tools.vitruv.dsls.reactions.analysis.report.AnalysisReport;

/** Tests that {@link AnalysisReport} can be stored, and answers queries afterwards. */
class AnalysisReportTest {
  private static final String PERSON_ID = MetaclassId.of(PERSON).toString();
  private static final String MALE_ID = MetaclassId.of(MALE).toString();

  /** The same assumed changes in another order. */
  private static final Fallback FIRST_FALLBACK = new Fallback("uml", 12, "helper(\"<a>\")",
      Fallback.Reason.UNKNOWN_CODE, ImmutableSet.of(MEMBER_RENAMED, FAMILY_RENAMED));
  private static final Fallback SECOND_FALLBACK = new Fallback("uml", 0, "list += x",
      Fallback.Reason.UNKNOWN_COLLECTION, ImmutableSet.of(FAMILY_RENAMED, MEMBER_RENAMED));

  private static final ReactionFootprint GUARDED = reaction("umlToAll", "Guarded")
      .on(CLASS_RENAMED).withPrecondition()
      .making(PERSON_RENAMED, CLASS_RENAMED).assuming(FIRST_FALLBACK, SECOND_FALLBACK)
      .reading(CLASS, MEMBER).reading(LAST_NAME).build();
  /** Can trigger itself, but only because the same specification also changes the UML model. */
  private static final ReactionFootprint UNTYPED = reaction("umlToAll", "Untyped")
      .onAny(ChangeKind.CREATED, UML).making(created(MEMBER)).build();
  /** Can trigger itself, but only with an assumed change. */
  private static final ReactionFootprint ASSUMING = reaction("familiesToUml", "Assuming")
      .on(created(FAMILY)).assuming(fallback(created(FAMILY))).build();

  private static final RoutineFootprint ROUTINE = new RoutineFootprint(
      new RoutineId("umlToAll", "uml", "update"), 12,
      new ReadFootprint(Set.of(MetaclassId.of(CLASS)), Set.of()),
      new WriteFootprint(Set.of(),
          ImmutableSet.of(new CorrespondenceChange(CorrespondenceChange.Kind.ADDED, ""),
              new CorrespondenceChange(CorrespondenceChange.Kind.ADDED, "tag"),
              new CorrespondenceChange(CorrespondenceChange.Kind.REMOVED, null)),
          List.of(SECOND_FALLBACK)));

  /** Has cycles, conflicts and every kind of imprecision. */
  private static final AnalysisReport REPORT = AnalysisReport.of(
      INDEX,
      new Footprints(
          List.of(ON_PERSON, ON_MEMBER, ON_FAMILY, ON_CLASS, GUARDED, UNTYPED, ASSUMING),
          List.of(ROUTINE)),
      Map.of("uml", "folder/uml.reactions"));

  private static String write(AnalysisReport report) {
    StringBuilder result = new StringBuilder();
    report.write(result);
    return result.toString();
  }

  private static AnalysisReport read(String json) {
    return AnalysisReport.read(new StringReader(json));
  }

  private static AnalysisReport storeAndRead(AnalysisReport report) {
    return read(write(report));
  }

  private static AnalysisReport reportFor(EPackage... metamodels) {
    return AnalysisReport.of(MetamodelIndex.of(List.of(metamodels)),
        new Footprints(List.of(), List.of()), Map.of());
  }

  @Test
  void storedReportHasTheSameContent() {
    assertFalse(REPORT.cycles().isEmpty());
    assertFalse(REPORT.conflicts().isEmpty());
    Set<Class<?>> imprecisions = REPORT.cycles().stream()
        .flatMap(cycle -> cycle.example().imprecisions().stream())
        .map(Object::getClass)
        .collect(Collectors.toSet());
    assertEquals(Set.of(Imprecision.class.getPermittedSubclasses()), imprecisions);

    AnalysisReport stored = storeAndRead(REPORT);
    assertEquals(REPORT.footprints(), stored.footprints());
    assertEquals(REPORT.cycles(), stored.cycles());
    assertEquals(REPORT.conflicts(), stored.conflicts());
    assertEquals(REPORT.files(), stored.files());
    assertEquals(REPORT.analysis().graph().edges(), stored.analysis().graph().edges());
    assertEquals(write(REPORT), write(stored));
  }

  @Test
  void storedReportGivesTheSameAnswers() {
    AnalysisReport stored = storeAndRead(REPORT);
    for (MetaclassId id : INDEX.classes()) {
      assertEquals(REPORT.impactOfElement(id.toString(), TRANSITIVE_CYCLIC),
          stored.impactOfElement(id.toString(), TRANSITIVE_CYCLIC));
      for (ChangeSignature change : INDEX.signaturesOf(id)) {
        ChangeImpact expected =
            REPORT.analysis().impactOf(Set.of(change), TRANSITIVE_CYCLIC);
        ChangeImpact actual = stored.analysis().impactOf(Set.of(change), TRANSITIVE_CYCLIC);
        assertEquals(expected, actual);
        assertEquals(List.copyOf(expected.reactions().keySet()),
            List.copyOf(actual.reactions().keySet()));
      }
    }
  }

  /** The order decides which one of several equally long chains is reported. */
  @Test
  void storedReportKeepsTheOrderOfAssumedChanges() {
    ReactionFootprint guarded = storeAndRead(REPORT).footprints().reactions().get(4);
    List<List<ChangeSignature>> assumed = guarded.writes().fallbacks().stream()
        .map(fallback -> List.copyOf(fallback.signatures()))
        .toList();
    assertEquals(List.of(List.of(MEMBER_RENAMED, FAMILY_RENAMED),
        List.of(FAMILY_RENAMED, MEMBER_RENAMED)), assumed);
  }

  @Test
  void storedReportHasTheSameFactsAboutTheMetamodels() {
    assertSameFacts(reportFor(
        TestMetamodels.PERSONS, TestMetamodels.FAMILIES, TestMetamodels.GENERIC));
  }

  @Test
  void metamodelsCanUseEcore() {
    EPackage docs = TestMetamodels.createPackage("docs", "http://vitruv.tools/test/docs");
    EClass note = TestMetamodels.createClass(
        docs, "Note", false, EcorePackage.Literals.EMODEL_ELEMENT);
    TestMetamodels.createReference(note, "about", EcorePackage.Literals.EOBJECT, true, false);
    assertSameFacts(reportFor(docs));
  }

  @Test
  void metamodelsCanBeEmpty() {
    EPackage empty = TestMetamodels.createPackage("empty", "http://vitruv.tools/test/empty");
    assertEquals(Set.of(empty.getNsURI()),
        storeAndRead(reportFor(empty)).metamodels().metamodels());
  }

  private static void assertSameFacts(AnalysisReport report) {
    MetamodelIndex expected = report.metamodels();
    MetamodelIndex actual = storeAndRead(report).metamodels();
    assertEquals(expected.metamodels(), actual.metamodels());
    assertEquals(List.copyOf(expected.classes()), List.copyOf(actual.classes()));
    for (MetaclassId id : expected.classes()) {
      assertEquals(expected.metamodelOf(id), actual.metamodelOf(id));
      assertEquals(expected.eClass(id).isAbstract(), actual.eClass(id).isAbstract());
      assertEquals(expected.supertypesOf(id), actual.supertypesOf(id));
      assertEquals(expected.subtypesOf(id), actual.subtypesOf(id));
      assertEquals(expected.containmentsThatCanHold(id), actual.containmentsThatCanHold(id));
      assertEquals(expected.containmentClosureOf(id), actual.containmentClosureOf(id));
      assertEquals(expected.reachableFrom(id), actual.reachableFrom(id));
      assertEquals(expected.signaturesOf(id), actual.signaturesOf(id));
      expected.eClass(id).getEStructuralFeatures().stream().map(FeatureId::of).forEach(
          feature -> assertEquals(expected.oppositeOf(feature), actual.oppositeOf(feature)));
    }
  }

  @Test
  void changesAreGivenAsText() {
    AnalysisReport stored = storeAndRead(REPORT);
    assertEquals(
        REPORT.analysis().impactOf(Set.of(PERSON_RENAMED), TRANSITIVE_CYCLIC),
        stored.impactOfChange(
            ChangeKind.ATTRIBUTE_REPLACED, PERSON_ID + ".name", TRANSITIVE_CYCLIC));
    assertEquals(
        REPORT.analysis().impactOf(Set.of(created(CLASS)), SINGLE_STEP),
        stored.impactOfChange(
            ChangeKind.CREATED, MetaclassId.of(CLASS).toString(), SINGLE_STEP));
  }

  @Test
  void featuresCanBeInherited() {
    ChangeImpact ofChange =
        REPORT.impactOfChange(ChangeKind.ATTRIBUTE_REPLACED, MALE_ID + ".name", SINGLE_STEP);
    assertTrue(ofChange.reactions().containsKey(ON_PERSON.id()));

    assertEquals(REPORT.impactOfElement(PERSON_ID + ".name", SINGLE_STEP),
        REPORT.impactOfElement(MALE_ID + ".name", SINGLE_STEP));
  }

  @Test
  void elementsHaveToFitTheMetamodel() {
    for (Executable query : List.<Executable>of(
        () -> REPORT.impactOfElement("Person", SINGLE_STEP),
        () -> REPORT.impactOfElement(PERSON_ID + "s", SINGLE_STEP),
        () -> REPORT.impactOfElement(PERSON_ID + ".age", SINGLE_STEP),
        () -> REPORT.impactOfChange(ChangeKind.CREATED, PERSON_ID + ".name", SINGLE_STEP),
        () -> REPORT.impactOfChange(ChangeKind.ATTRIBUTE_REPLACED, PERSON_ID, SINGLE_STEP),
        () -> REPORT.impactOfChange(ChangeKind.INSERTED_IN, PERSON_ID + ".name", SINGLE_STEP))) {
      assertThrows(IllegalArgumentException.class, query);
    }
  }

  @Test
  void filesTellWhereTheSegmentsAre() {
    assertEquals(Optional.of("folder/uml.reactions"), REPORT.fileOf("uml"));
    assertEquals(Optional.empty(), REPORT.fileOf("other"));
  }

  @Test
  void onlyReportsOfThisVersionCanBeRead() {
    String json = write(REPORT);
    assertTrue(json.startsWith("{\"formatVersion\":1,"), json.substring(0, 40));
    for (String invalid : List.of(
        "",
        "[]",
        "{}",
        "{\"formatVersion\":1}",
        json.substring(0, json.length() / 2),
        json.replace("\"formatVersion\":1,", "\"formatVersion\":2,"),
        json.replace("\"start\":0", "\"start\":100000"))) {
      assertThrows(IllegalArgumentException.class, () -> read(invalid), invalid);
    }
  }

  @Test
  void laterVersionsCanAddSomething() {
    String json = write(REPORT).replaceFirst("\\{", "{\"constraints\":[{\"line\":3}],");
    assertEquals(REPORT.footprints(), read(json).footprints());
  }

  /** The schema allows unknown properties, but everything that is written has to be documented. */
  @Test
  void schemaDescribesTheReport() throws IOException {
    ObjectMapper mapper = new ObjectMapper();
    JsonNode schema;
    try (InputStream file =
        AnalysisReport.class.getResourceAsStream("analysis-report.schema.json")) {
      schema = mapper.readTree(file);
    }
    forbidUnknownProperties(schema);
    for (AnalysisReport report : List.of(REPORT, reportFor(
        TestMetamodels.PERSONS, TestMetamodels.FAMILIES, TestMetamodels.GENERIC))) {
      assertEquals(Set.of(), JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
          .getSchema(schema).validate(mapper.readTree(write(report))));
    }
  }

  private static void forbidUnknownProperties(JsonNode schema) {
    if (schema instanceof ObjectNode object && object.path("type").asText().equals("object")) {
      object.put("additionalProperties", false);
    }
    schema.forEach(AnalysisReportTest::forbidUnknownProperties);
  }
}
