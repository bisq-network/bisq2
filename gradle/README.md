# Gradle Notes

## Build JDK

`gradle.properties` holds the minimum Java version (`releaseBuild.javaVersion`) and vendor
(`releaseBuild.javaVendor`) of the JDK which runs Gradle, the same for every operating system.
The build requires Amazon Corretto 21 at or above `21.0.13.1`. Corretto `21.0.13.1.2` reports the Java runtime version
`21.0.13.1+2-LTS` and vendor `Amazon.com Inc.`. This release fixes CVE-2026-114938 (Java4Shell) and retains the removal
of the compromised emSign roots. See the [vendor release notes](https://github.com/corretto/corretto-21/blob/21.0.13.1.2/CHANGELOG.md).

`verifyBuildEnvironment` (part of `check` of the root, `apps`, `apps/desktop` and `network` builds) accepts the same
vendor and feature version at or above the minimum: `21.0.13.1+2` and `21.0.14+7` pass, while `21.0.13.0.3+1`,
`21.0.13+9` and `25.0.5.1` fail. The build number is not compared. `verifyReleaseEnvironment` runs the same check.
The task logs the Java runtime version and the Corretto distribution version.

The installers bundle the build JDK as their runtime. Build releases with the newest Corretto build of Java 21 and
raise the minimum when a release must not ship without a newer security fix. The compiler and packaging toolchains
also require Corretto. The Tor submodule uses the same vendor and minimum.

CI requests `java-version: '21'`, `distribution: 'corretto'` and `check-latest: true`, so every runner installs the
newest Corretto build for its platform. `verifyGithubActionsSecurity` requires the feature version and
`check-latest: true` in every Java setup step. The toolchain URLs select Corretto `21.0.13.1.2` on Linux x64 and ARM64,
macOS x64 and ARM64, and Windows x64; update them when the minimum is raised.

See [the release build environment specification](../docs/specifications/development/release-build-environment.md).

## Gradle Wrapper Verification

`verifyGradleWrapperSecurity` (part of the root `check`) and the CI workflow compare `gradlew`, `gradlew.bat`,
`gradle/wrapper/gradle-wrapper.jar` and `gradle/wrapper/gradle-wrapper.properties` with the approved checksums in
`gradle/wrapper/gradle-wrapper.sha256`. The task also requires `distributionUrl` to point to `services.gradle.org` for
`releaseBuild.gradleVersion` with a pinned `distributionSha256Sum`.

The checksums cover the committed bytes. `.gitattributes` disables line-ending conversion for `gradlew.bat` (`-text`),
which is committed with CRLF line endings as Gradle generates it; the other files are committed with LF. Do not
renormalize these files.

After a reviewed wrapper change, for example `./gradlew wrapper --gradle-version <version>`, recompute and review the
checksums and update `gradle/wrapper/gradle-wrapper.sha256`, `distributionSha256Sum` and `releaseBuild.gradleVersion`
in the same change:

```bash
sha256sum gradlew gradlew.bat gradle/wrapper/gradle-wrapper.jar gradle/wrapper/gradle-wrapper.properties
```

A checksum mismatch means the working copy differs from the approved bytes. Review the difference; do not update the
checksum file to match an unreviewed file.

See [the specification](../docs/specifications/development/gradle-wrapper-verification.md).

## Docker Base Image Java Version

`verifyDockerJavaVersion` (part of the root `check`) requires every `amazoncorretto` base image in a Dockerfile
under `apps/` to use the tag of the feature version of `releaseBuild.javaVersion` (`<feature>-al2023` or
`<feature>-al2023-headless`) together with the image index digest. The digest selects the image. Both architectures of
the build and runtime images must meet the minimum Java version. The current indices contain Corretto `21.0.13.1.2`.

Amazon rebuilds the tags, so the digest of a tag changes over time. Dependabot proposes the digest of the newest build.
The index digest of a tag is the `Docker-Content-Digest` header of the registry manifest request for that tag.

## GitHub Actions Workflow Verification

`verifyGithubActionsSecurity` (part of the root `check`) checks every `*.yml` and `*.yaml` file in `.github/workflows`
in two passes. The second pass runs only when the first finds nothing, so rerun the task after each fix.

The first pass, in `build.gradle.kts`, reads each file line by line. It requires actions pinned to a full commit SHA
with a version comment, fixed runner labels which no repository variable provides, `persist-credentials: false` for
`actions/checkout`, and the Java setup described [above](#build-jdk).

The second pass, in `gradle/github-workflow-policy.gradle`, parses each file as YAML. It reads booleans and nulls by
the YAML 1.2 rules that GitHub uses, rejects duplicate keys and reports:

- a workflow without top-level `permissions`. Only presence is checked, not the values.
- a trigger other than `push`, `pull_request`, `schedule`, `workflow_dispatch` and `workflow_call`, unless the SHA-256
  of the file with LF line endings matches its entry in `reviewedWorkflows`. Such events, for example
  `pull_request_target`, `workflow_run` or `issues`, run in the context of the base repository, and outside
  contributors can cause them.
- an expression (`${{`) in a `run` step or in the `script` input of `actions/github-script`. GitHub inserts the value
  into the script text before it runs. Pass it through `env`.
- a `gradle/actions/setup-gradle` step without `validate-wrappers: true`
- a step whose `with` is not a map, or whose input names contain an expression
- a workflow file which is not valid YAML or not a mapping. A duplicate key is not valid.

`contribution-notice.yml`, `sync_for_mobile_to_main.yml` and `sync_transifex.yml` have an entry in `reviewedWorkflows`.
Every change of these files fails the task and prints the new digest, as long as the file has such a trigger. Review
the jobs and permissions of the changed workflow before updating its digest in the same change. The digest does not
block a change; it makes the change show up a second time in the diff.

The script and its test come from Bisq 1. Keep them in sync. Apart from the entries of `reviewedWorkflows` they differ
in these points, until Bisq 1 has them too:

- Action names are compared independent of the locale of the machine.
- A workflow file which is not valid YAML or not a mapping is reported with its name.
- The test runs Gradle without `--offline`, and covers the two points above and a duplicate key.

`gradle/tests/github_workflow_policy_test.py` tests the second pass. It runs the policy in a temporary Gradle project
on the current workflows, which must pass, and on invalid workflows, which must fail with the expected messages. CI
runs it after the build. Run it after a change of the policy:

```bash
python3 gradle/tests/github_workflow_policy_test.py
```

## Dependency Verification

Bisq 2 uses Gradle dependency verification with:

- `verify-metadata`
- `verify-signatures`
- armored keyring format

The committed verification files are:

- `gradle/verification-metadata.xml`
- `gradle/verification-keyring.keys`
- `gradle/dependency-checksum-fallback-allowlist.tsv`

The root `resolveAndVerifyDependencies` task resolves every resolvable configuration in the Bisq 2 composite build,
including the root build and the `build-logic`, `apps`, `apps/desktop`, `network`, `tor`, and `tor/build-logic`
included builds.

The audit runs in one Gradle invocation through dependencies on the included builds' tasks. Each build keeps its own
`.gradle/dependency-verification/inventory.tsv` relative to its build root. These inventories survive `clean` and
`cleanAll`, which can run after included builds have already generated or reused their inventories. Unchanged
inventories are `UP-TO-DATE`; they are regenerated when resolved modules, direct dependency scopes, artifact names or
contents, verification metadata, or keyring change, or when an inventory is removed or modified. Java source changes
alone do not invalidate them.

Gradle still resolves and verifies dependencies when evaluating the inventory inputs. This keeps graph changes from
properties, resolution rules, dynamic versions, and local repositories visible without starting additional Gradle
processes. The signature policy remains part of `check` and is checked on each invocation. `--refresh-dependencies`,
`--write-verification-metadata`, and `--rerun-tasks` force inventory generation. The audit fails when the verification
mode is `off` or `lenient`, whether set with `--dependency-verification` or the `org.gradle.dependency.verification`
property (for example in `~/.gradle/gradle.properties`), because Gradle would not verify artifacts in those modes.

IDE import can also resolve `-sources.jar` and `-javadoc.jar` artifacts that normal builds and
`resolveAndVerifyDependencies` do not request. When adding a dependency, include verification metadata for these IDE
artifacts after verifying their signatures or checksums. A successful build alone does not verify that IDE import has
all required metadata.

### Sources and Javadoc requested by the IDE

`--write-verification-metadata` records artifacts requested during the run; it does not request additional classifiers.
Refreshing signing keys or regenerating the signature report also does not resolve sources or Javadoc archives.

To generate their metadata for a specific dependency, run this command from the repository root:

```bash
./gradlew :resolveIdeArtifactsForVerification \
  --init-script gradle/resolve-ide-artifacts.gradle \
  -PverificationDependency=org.testfx:openjfx-monocle:21.0.2 \
  --write-verification-metadata pgp,sha256
```

The [init script](resolve-ide-artifacts.gradle) registers the task for this invocation. Replace the coordinate with
`group:name:version` for another dependency; a comma-separated list resolves several dependencies. The helper requests
the classifiers in `-PverificationClassifiers`, by default `sources,javadoc`; each requested archive must be published.
Omit `--write-verification-metadata pgp,sha256` to verify them against the existing metadata instead.

Review the generated diff and verify new signatures or checksums before committing. Metadata generation records
downloaded artifacts; it does not independently establish their trustworthiness. The helper handles only the listed
dependencies; `resolveAndVerifyDependencies` still does not automatically resolve IDE artifacts for every dependency.

### Key servers

The metadata turns the key servers off (`<key-servers enabled="false"/>`). Gradle then verifies signatures only with
the keys in `gradle/verification-keyring.keys` and never waits for a key server; a lookup at `pgp.mit.edu` once took
more than 20 minutes. A key which the keyring lacks fails the verification instead of being downloaded, so a
successful `resolveAndVerifyDependencies` shows that the keyring has every key which the builds need.
`verifyDependencySignaturePolicy` requires exactly one such element: Gradle applies each `<key-servers>` element in
order, so a second element could turn the key servers on again.

Keep the line in the committed metadata, also when keys must be downloaded. The setting applies to builds which
verify dependencies. When Gradle writes the metadata (`--write-verification-metadata`) or exports the keyring
(`--export-keys`), it still downloads missing keys from the key servers, unless `--offline` is given. It then logs
`Will use key servers to download missing keys`, and it keeps the line when it rewrites the metadata.

- `refreshDependencyVerificationKeyring` runs Gradle with `--export-keys` and leaves the metadata unchanged.
- For a new dependency whose signing key is not in the keyring, add `--export-keys` to the metadata generation, so that
  Gradle writes the downloaded keys into the keyring. Review the added keys before committing them. Then run
  `resolveAndVerifyDependencies`, which fails if the keyring still lacks a key.

### Verifying and refreshing build dependencies

To verify the current metadata without rewriting it:

```bash
./gradlew resolveAndVerifyDependencies
./gradlew verifyDependencySignaturePolicy
```

To refresh dependency verification metadata:

```bash
./gradlew refreshDependencyVerificationKeyring
./gradlew resolveAndVerifyDependencies --write-verification-metadata pgp,sha256
./gradlew verifyDependencySignaturePolicy
./gradlew dependencySignatureReport
```

Refresh the keyring first so newly available signing keys are present before Gradle rewrites
`gradle/verification-metadata.xml`. This avoids adding checksum fallbacks for artifacts whose signatures can now be
verified.

`refreshDependencyVerificationKeyring` wraps the following command:

```bash
./gradlew help --refresh-keys --export-keys
```

It exports the armored keyring to `gradle/verification-keyring.keys`. The binary keyring
`gradle/verification-keyring.gpg` is not used.

Some Gradle/Bouncy Castle combinations may write the armored keyring and then fail while finishing key export. The
wrapper task accepts that case only if `gradle/verification-keyring.keys` was updated.

Checksum fallback artifacts must be reviewed in `gradle/dependency-checksum-fallback-allowlist.tsv`:

```text
<group:name:version>\t<artifact-file-name>\t<review-rationale>
```

Keep the allowlist exact and sorted. `verifyDependencySignaturePolicy` fails when a fallback artifact is missing from
the allowlist, when an allowlist entry is stale, or when an entry has no rationale.

Gradle checks every checksum which the metadata declares for an artifact, also for a signed artifact. A checksum is the
only verification of an artifact if the artifact has no signature or if every key which signed it is ignored. The policy
treats a checksum as fallback if it has a reason (Gradle writes `Artifact is not signed`, `A key couldn't be downloaded`
or `PGP signature verification failed!`) or if neither a `pgp` entry nor a `trusted-key` entry for the module names a
key which is not ignored. This applies to every checksum kind which Gradle verifies (`md5`, `sha1`, `sha256` and
`sha512`), also if the metadata of this repository uses only `sha256` today. It checks every entry in
`gradle/verification-metadata.xml`, not only the resolved dependency graph, because Gradle also verifies parent POMs,
imported BOMs and artifacts of other platforms against it. Entries for versions no build uses therefore also need an
allowlist entry until they are removed.

Gradle writes a reason once and keeps it when it regenerates the metadata. After `refreshDependencyVerificationKeyring`
adds a key, remove the key from `ignored-keys`, delete the component entries of the artifacts it signs and run
`resolveAndVerifyDependencies --write-verification-metadata pgp,sha256` so Gradle writes them again with the current
result. Do not remove reasons by hand: the policy cannot see which key signed an artifact, so a wrongly removed reason
can hide a checksum-only artifact.

`ignored-keys` is only for signing keys that no key server publishes. `verifyDependencySignaturePolicy` fails when a
global or artifact-level ignored key is in `gradle/verification-keyring.keys`. Gradle never verifies a signature made
with an ignored key, also when the keyring contains the key, so such an entry reduces the artifacts it signs to their
checksums without need.

Executable Maven artifacts, such as `protoc` and `protoc-gen-grpc-java`, must also have explicit entries in
`gradle/verification-metadata.xml` for the resolved classifier. `verifyDependencySignaturePolicy` fails when a resolved
executable is covered only by a broad trusted-key rule or when executable metadata remains for an older unresolved
version of the same tool.

### Trusted key of java-diff-utils

The key `D477D51812E692011DB11E66A6EA2E2BF22E0543` has no user ID in the keyring, so it cannot be attributed to anyone.
The metadata trusts it only for `io.github.java-diff-utils:java-diff-utils` and `java-diff-utils-parent` in the version
which the build resolves, not for the whole group. When `--write-verification-metadata` records a new version of these
artifacts, Gradle can trust the key for the whole group again. Replace such an entry with `trusting` entries for the
new version.

### Pinned JavaFX artifacts

The JavaFX platform jars contain native libraries. The `org.openjfx` trusted key accepts every artifact which this key
signs, so the metadata also pins the exact bytes of the JavaFX artifacts with `sha256` entries. Gradle checks the
signature and the checksum. These entries cover the platform jars of all release platforms (`linux`, `linux-aarch64`,
`mac`, `mac-aarch64`, `win`), the plain jars and the POMs.

In `pgp,sha256` mode, Gradle writes no checksum for an artifact which a trusted key covers, so these entries need a
separate run. After a JavaFX update (`javafx` in `gradle/libs.versions.toml`), remove the components of the old
version and run:

```bash
v=21.0.13
./gradlew resolveAndVerifyDependencies :resolveIdeArtifactsForVerification \
  --init-script gradle/resolve-ide-artifacts.gradle \
  -PverificationDependency=org.openjfx:javafx-base:$v,org.openjfx:javafx-controls:$v,org.openjfx:javafx-graphics:$v,org.openjfx:javafx-media:$v,org.openjfx:javafx-swing:$v \
  -PverificationClassifiers=linux,linux-aarch64,mac,mac-aarch64,win \
  --write-verification-metadata sha256
```

In `sha256` mode, Gradle writes a checksum for every resolved artifact. Keep only the new `org.openjfx` components,
for example with `git add -p gradle/verification-metadata.xml`, and discard the other changes. Then run the same
command without `--write-verification-metadata sha256`. This run checks the signatures and the new checksums of all
platform jars, also of the platforms which the host does not use. Finally run `dependencySignatureReport`.

The audit's functional checks use isolated composite builds and a local Maven repository. With Python 3 and the
Gradle wrapper distribution already available, run them without accessing remote artifact repositories:

```bash
python3 gradle/tests/dependency_verification_test.py -v
```
