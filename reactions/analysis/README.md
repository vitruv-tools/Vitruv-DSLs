# Impact Analysis of Reactions

This module computes what a change can affect in a V-SUM, without running it: which reactions can run, which changes they can make, also through chains of reactions across metamodels, and which reactions may form a cycle or a conflict.

The results are over-approximations. They can contain something that never happens, because conditions in the code aren't evaluated, but nothing that can happen should be missing. Where the analysis has to assume something, for example because a reaction calls a Java method, the result says so.

## Command Line

`tools.vitruv.dsls.reactions.analysis.cli.ImpactAnalysisCli` has two commands. Its classpath has to contain this module with its dependencies and, for `analyze`, everything that the Reactions need to compile: the code generated for the metamodels and the utility classes they use.

`analyze` writes a report about the Reactions of a V-SUM:

```sh
java -cp <classpath> tools.vitruv.dsls.reactions.analysis.cli.ImpactAnalysisCli analyze \
    --reactions src/main/reactions --output target/impact.json
```

| Option | Meaning |
| ------ | ------- |
| `--reactions <path>` | A Reactions file, or a folder with Reactions files. Can be given several times. |
| `--output <file>` | Where to write the report. |
| `--metamodel <metamodel>` | The namespace URI or the `.ecore` file of a metamodel that the V-SUM has, but that no Reactions file imports. Can be given several times. |
| `--specification <name>` | A reactions segment whose change propagation specification the V-SUM uses. Can be given several times. By default, these are all segments. If some segments are only imported by others, naming the used ones makes the result more precise. |

`query` answers what a change can affect, using only the report:

```sh
# What can happen if the name of a person changes?
java -cp <classpath> tools.vitruv.dsls.reactions.analysis.cli.ImpactAnalysisCli query \
    --report target/impact.json --element 'http://example.org/persons#Person.name' --change ATTRIBUTE_REPLACED

# Which reactions and routines deal with this attribute, in case it changes in the metamodel?
java -cp <classpath> tools.vitruv.dsls.reactions.analysis.cli.ImpactAnalysisCli query \
    --report target/impact.json --element 'http://example.org/persons#Person.name'
```

The exit code is 0 if the command succeeds, also if the report contains cycles or conflicts, 1 if the analysis fails, for example because of errors in the Reactions, and 2 if the command line is wrong.

## Java API

`AnalysisReport` reads a report and answers the same queries. It needs neither the Reactions nor the code of the metamodels.

```java
AnalysisReport report = AnalysisReport.read(reader);
ChangeImpact impact = report.impactOfChange(ChangeKind.ATTRIBUTE_REPLACED,
    "http://example.org/persons#Person.name", ChangePropagationMode.TRANSITIVE_CYCLIC);
SpecificationImpact affected = report.impactOfElement(
    "http://example.org/persons#Person.name", ChangePropagationMode.TRANSITIVE_CYCLIC);
```

`report.analysis()` has further queries, for example for several changes at once.

## Report

The report is a JSON file with the metamodels, the footprints of all reactions and routines with their files and lines, the reaction graph, the possible cycles and conflicts, and everything the analysis had to assume. [analysis-report.schema.json](src/main/resources/tools/vitruv/dsls/reactions/analysis/report/analysis-report.schema.json) describes the format.

- `formatVersion` only changes when older readers can't read a report correctly any more. Readers have to ignore properties they don't know.
- Signatures, sets of signatures and fallbacks occur in many places. They are written once, and other places refer to them by their position in the list.
- The conflicts are pairs of reactions that are triggered by the same change. Pairs that a chain of other reactions leads to can be thousands if a V-SUM has cycles, so they are not in the report. `report.analysis().conflicts(ChangePropagationMode.TRANSITIVE_CYCLIC)` computes them.
- Footprints of OCL constraints and view types are not part of the report yet.
