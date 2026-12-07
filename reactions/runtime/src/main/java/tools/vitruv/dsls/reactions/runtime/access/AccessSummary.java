package tools.vitruv.dsls.reactions.runtime.access;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EStructuralFeature;

/**
 * Over-approximation of what a piece of reactions code may read and write.
 *
 * <ul>
 *   <li>features: a structural feature on any instance of its declaring class (or a subclass);
 *       since a feature belongs to exactly one declaring class, equal features are the only way two
 *       feature accesses can touch the same slot,</li>
 *   <li>classes: any feature of instances of that class (reflective access, EOperations),</li>
 *   <li>{@code unknownRead}/{@code unknownWrite}: anything in the metamodels of the specification
 *       (calls the analysis cannot see into),</li>
 *   <li>correspondence tags, {@code *} for unknown or any tag.</li>
 * </ul>
 */
public final class AccessSummary {
  final Set<EStructuralFeature> readFeatures = new LinkedHashSet<>();
  final Set<EStructuralFeature> writtenFeatures = new LinkedHashSet<>();
  /** Writes of {@link #writtenFeatures} with receiver and value types, for trigger matching. */
  final Set<FeatureWrite> featureWrites = new LinkedHashSet<>();
  final Set<EClass> readClasses = new LinkedHashSet<>();
  final Set<EClass> writtenClasses = new LinkedHashSet<>();
  final Set<EClass> createdClasses = new LinkedHashSet<>();
  final Set<EClass> deletedClasses = new LinkedHashSet<>();
  final Set<String> correspondenceReads = new TreeSet<>();
  final Set<String> correspondenceWrites = new TreeSet<>();
  boolean unknownRead;
  boolean unknownWrite;
  /** Deletes of elements of unknown type. */
  boolean unknownDelete;
  /** Adds or removes resources or their root elements. */
  boolean persistsResources;
  boolean interactive;
  /** Calls that could not be analyzed. */
  final Set<String> opaqueCalls = new TreeSet<>();

  static String featureKey(EStructuralFeature feature) {
    return classKey(feature.getEContainingClass()) + "." + feature.getName();
  }

  static String classKey(EClass eClass) {
    return eClass.getEPackage().getNsURI() + "#" + eClass.getName();
  }

  void addAll(AccessSummary other) {
    readFeatures.addAll(other.readFeatures);
    writtenFeatures.addAll(other.writtenFeatures);
    featureWrites.addAll(other.featureWrites);
    readClasses.addAll(other.readClasses);
    writtenClasses.addAll(other.writtenClasses);
    createdClasses.addAll(other.createdClasses);
    deletedClasses.addAll(other.deletedClasses);
    correspondenceReads.addAll(other.correspondenceReads);
    correspondenceWrites.addAll(other.correspondenceWrites);
    unknownRead |= other.unknownRead;
    unknownWrite |= other.unknownWrite;
    unknownDelete |= other.unknownDelete;
    persistsResources |= other.persistsResources;
    interactive |= other.interactive;
    opaqueCalls.addAll(other.opaqueCalls);
  }

  void write(EStructuralFeature feature, EClass receiver, EClass value, ValueSide side) {
    writtenFeatures.add(feature);
    featureWrites.add(new FeatureWrite(feature, receiver, value, side));
  }

  /** Which value of a feature change a known value type refers to. */
  public enum ValueSide { NEW, OLD, NONE }

  /**
   * A write of {@code feature} on objects of static type {@code receiver} (or a subclass); for
   * references, the static type of the inserted ({@code NEW}) or removed ({@code OLD}) value, if
   * known ({@code null}: unknown).
   */
  public record FeatureWrite(EStructuralFeature feature, EClass receiver, EClass value,
      ValueSide side) {}

  void recordOpaque(String call) {
    opaqueCalls.add(call);
    unknownRead = true;
    unknownWrite = true;
  }

  public Set<EStructuralFeature> getReadFeatures() {
    return readFeatures;
  }

  public Set<EStructuralFeature> getWrittenFeatures() {
    return writtenFeatures;
  }

  public Set<EClass> getReadClasses() {
    return readClasses;
  }

  public Set<EClass> getWrittenClasses() {
    return writtenClasses;
  }

  public Set<EClass> getCreatedClasses() {
    return createdClasses;
  }

  public Set<EClass> getDeletedClasses() {
    return deletedClasses;
  }

  public Set<String> getCorrespondenceReads() {
    return correspondenceReads;
  }

  public Set<String> getCorrespondenceWrites() {
    return correspondenceWrites;
  }

  /**
   * Whether a read to an unknown element occurred.
   *
   * @return boolean
   */
  public boolean hasUnknownRead() {
    return unknownRead;
  }

  /**
   * Whether writes to an unknown element occurred.
   *
   * @return boolean
   */
  public boolean hasUnknownWrite() {
    return unknownWrite;
  }

  /**
   * Whether a model element with a unknown {@link EClass} could have been deleted.
   *
   * @return boolean
   */
  public boolean hasUnknownDelete() {
    return unknownDelete;
  }

  /**
   * Whether writes of model resources may occur.
   *
   * @return boolean
   */
  public boolean persistsResources() {
    return persistsResources;
  }

  public boolean isInteractive() {
    return interactive;
  }

  public Set<String> getOpaqueCalls() {
    return opaqueCalls;
  }

  private static String featuresToString(Set<EStructuralFeature> features) {
    return features.stream().map(AccessSummary::featureKey).sorted()
        .collect(Collectors.joining(", ", "[", "]"));
  }

  private static String classesToString(Set<EClass> classes) {
    return classes.stream().map(AccessSummary::classKey).sorted()
        .collect(Collectors.joining(", ", "[", "]"));
  }

  @Override
  public String toString() {
    return "readFeatures=" + featuresToString(readFeatures)
        + " writtenFeatures=" + featuresToString(writtenFeatures)
        + " readClasses=" + classesToString(readClasses)
        + " writtenClasses=" + classesToString(writtenClasses)
        + " creates=" + classesToString(createdClasses)
        + " deletes=" + classesToString(deletedClasses)
        + " corrReads=" + correspondenceReads + " corrWrites=" + correspondenceWrites
        + " unknownRead=" + unknownRead + " unknownWrite=" + unknownWrite
        + " unknownDelete=" + unknownDelete + " persists=" + persistsResources
        + " interactive=" + interactive + " opaque=" + opaqueCalls;
  }
}
