# Manual world-offset regression

After building NeoForge classes, run with JDK 21:

```
JAVA_HOME=/workspace/.setup/jdks/java21 bash checks/world-offset/run.sh
```

Compiles the actual current ContinentGenerator against built dependencies. Three seeds are checked against independently constructed generators, first in A-B-A sequence and then from three concurrent callers. This check is outside the build pipeline and uses no mocks.

`--baseline` compiles the generator from revision 9fa22168f0c675a5e55c17f8ba11613b7be7499b instead; it fails because the first seed's offset is reused for the second. Override the revision with OFFSET_BASELINE_REF.

Spawn selection is unchanged. The existing positive-y-only spawn-neighborhood check remains a separate candidate for review because changing it would move world origins.
