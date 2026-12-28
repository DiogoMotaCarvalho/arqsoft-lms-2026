# Glossary

## Delivery and quality

**Quality gate**
A pass/fail rule that a pipeline stage applies to a measured result. When the rule fails, the pipeline stops and later stages do not run.
_Avoid_: check, threshold (alone)

**Controlled failure**
A failure that we cause on purpose, in a reproducible way, to show that a quality gate blocks progression.
_Avoid_: broken build, red build

**Surviving mutant**
A mutant (a small, deliberate change to the code) that no test detects.
_Avoid_: missed mutation

**Equivalent mutant**
A surviving mutant whose behavior is the same as the original code, so no test can ever detect it.
_Avoid_: false survivor
