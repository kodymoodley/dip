# Releasing DIP

A release publishes the library (`dip-parent` and `dip-core`) to Maven Central and the
command-line tool (`dip.jar`) to a GitHub Release. Pushing a version tag starts
[.github/workflows/release.yml](../.github/workflows/release.yml), which does both. The
documentation website is published separately, from every push to `main`, by
[.github/workflows/docs.yml](../.github/workflows/docs.yml).

## One-time setup

1. **Make the repository public.** Settings → General → Danger Zone → Change visibility.
2. **Turn on GitHub Pages.** Settings → Pages → Build and deployment → Source: *GitHub
   Actions*. The next push to `main` publishes the site at
   <https://kodymoodley.github.io/dip/>.
3. **Get a Maven Central account and token.**
   - Sign in at <https://central.sonatype.com> with the GitHub account `kodymoodley`. The
     namespace `io.github.kodymoodley` is then verified for you; check that it is listed under
     *Namespaces*. It covers the group `io.github.kodymoodley.dip`.
   - Under your account, choose *Generate User Token*. It gives a user name and a password.
4. **Make a signing key.** Maven Central only takes files signed with a key that is on a public
   key server. In Git Bash:

   ```sh
   gpg --quick-generate-key "Kody Moodley (DIP releases)" rsa4096 sign 2y
   gpg --list-secret-keys --keyid-format long      # note the key id after rsa4096/
   gpg --keyserver keyserver.ubuntu.com --send-keys KEY_ID
   ```

   Keep the passphrase you chose. The key expires after two years; extend it with
   `gpg --quick-set-expire` and send it to the key server again.
5. **Make the `release` environment.** Settings → Environments → New environment, named
   `release`. Under *Deployment protection rules*, tick *Required reviewers* and add yourself,
   so that nothing is published until you approve it. Under *Deployment branches and tags*,
   choose *Selected branches and tags* and add the tag rule `v*` and the branch `main` (the
   branch is for dry runs).
6. **Add four secrets to the environment.** Environment secrets can only be read by the job
   that runs in the environment, and only after approval. In Git Bash, from the repository
   folder:

   ```sh
   gh secret set CENTRAL_USERNAME --env release        # the token's user name
   gh secret set CENTRAL_PASSWORD --env release        # the token's password
   gpg --armor --export-secret-keys KEY_ID | gh secret set GPG_PRIVATE_KEY --env release
   gh secret set GPG_PASSPHRASE --env release          # the key's passphrase
   ```

   If these were set earlier as repository secrets, delete those with `gh secret delete NAME`.
7. **Turn on private vulnerability reporting.** Settings → Code security → Private
   vulnerability reporting → Enable. [SECURITY.md](../SECURITY.md) asks people to use it.
8. **Archive releases on Zenodo** (optional, for a DOI that papers can cite). Sign in at
   <https://zenodo.org> with GitHub, and switch on the repository under *GitHub*. Each GitHub
   Release is then archived with a DOI. After the first one, add the DOI to
   [CITATION.cff](../CITATION.cff).

## Each release

1. On a branch, set the version without `-SNAPSHOT`, for example 0.1.0:

   ```sh
   ./mvnw versions:set -DnewVersion=0.1.0 -DgenerateBackupPoms=false -DprocessAllModules
   ```

   This also updates `project.build.outputTimestamp`, the fixed time in every jar. Update the
   version in the README's installation section and in [CITATION.cff](../CITATION.cff) too,
   and give the release its date in [CHANGELOG.md](../CHANGELOG.md). Merge the pull request.
2. Tag the merge on `main` and push the tag:

   ```sh
   git switch main && git pull
   git tag v0.1.0
   git push origin v0.1.0
   ```

3. Watch the release workflow on the Actions tab. It has three jobs:
   - **test** checks that the tag matches the version, runs every test, and tries `dip.jar`
     on a few ontologies.
   - **publish** waits for your approval (*Review deployments* on the run's page). It then signs
     and uploads to Maven Central, and waits until the release is published there, which can
     take half an hour. A release on Maven Central cannot be changed or deleted; a mistake
     needs a new version.
   - **github-release** creates the GitHub Release with `dip.jar`, its SHA-256 checksum, the list
     of libraries inside it (`dip.jar.cdx.json`), and notes made from the merged pull requests.
     It also records a provenance attestation, which anyone can check with
     `gh attestation verify dip.jar --repo kodymoodley/dip`.
4. On a branch, set the next development version, for example
   `-DnewVersion=0.2.0-SNAPSHOT`, and merge it.

## When a job fails

- **test fails:** nothing was published. Fix the problem on a branch and merge it. Then move
  the tag to the new commit: `git tag -f v0.1.0` on the merge, `git push -f origin v0.1.0`.
- **publish fails before the upload** (for example, a wrong secret): nothing was published. Fix
  the secret and choose *Re-run failed jobs* on the run's page.
- **publish fails after the upload:** look at <https://central.sonatype.com/publishing>. If the
  release is published, do not run publish again: Maven Central refuses a version that already
  exists. Create the GitHub Release by hand, as below. If it failed validation, drop it there,
  fix the problem, and re-run the failed jobs.
- **github-release fails:** Maven Central already has the release. Choose *Re-run failed jobs*,
  which runs only github-release again, with the same `dip.jar`. If a release with the tag was
  created halfway, delete it first with `gh release delete v0.1.0`. If the run can no longer be
  re-run, build `dip.jar` from the tag and create the release by hand:

  ```sh
  git switch --detach v0.1.0
  ./mvnw -B package -DskipTests
  sha256sum dip-cli/target/dip.jar > dip.jar.sha256
  gh release create v0.1.0 dip-cli/target/dip.jar dip.jar.sha256 --title "DIP 0.1.0" --generate-notes --verify-tag
  ```

  The build is reproducible, so this `dip.jar` is the same file the workflow built.

## Trying the release build first

To check the whole release without publishing anything, start the release workflow by hand:
Actions → release → *Run workflow* on `main`. This dry run runs every job except
github-release. Publish signs everything and builds the bundle, but does not upload it; the
bundle can be downloaded from the run as `central-bundle`. It needs your approval, like a real
release, because it reads the secrets.

The same check on your own machine:

```sh
./mvnw -P release -DskipUpload -Dgpg.skip deploy
```

The bundle is written to `target/central-publishing/central-bundle.zip`. Leave out
`-Dgpg.skip` to sign as well; the key and its passphrase are then read from the variables
`MAVEN_GPG_KEY` and `MAVEN_GPG_PASSPHRASE`.
