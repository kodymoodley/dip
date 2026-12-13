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
5. **Add four repository secrets.** In Git Bash, from the repository folder:

   ```sh
   gh secret set CENTRAL_USERNAME                      # the token's user name
   gh secret set CENTRAL_PASSWORD                      # the token's password
   gpg --armor --export-secret-keys KEY_ID | gh secret set GPG_PRIVATE_KEY
   gh secret set GPG_PASSPHRASE                        # the key's passphrase
   ```

## Each release

1. On a branch, set the version without `-SNAPSHOT`, for example 0.1.0:

   ```sh
   ./mvnw versions:set -DnewVersion=0.1.0 -DgenerateBackupPoms=false -DprocessAllModules
   ```

   This also updates `project.build.outputTimestamp`, the fixed time in every jar. Update the
   version in the README's installation section too. Merge the pull request.
2. Tag the merge on `main` and push the tag:

   ```sh
   git switch main && git pull
   git tag v0.1.0
   git push origin v0.1.0
   ```

3. Watch the release workflow on the Actions tab. It checks that the tag matches the version,
   runs every test, uploads to Maven Central and waits until the release is published there,
   which can take half an hour. Then it creates the GitHub Release with `dip.jar` and notes
   made from the merged pull requests. A release on Maven Central cannot be changed or
   deleted; a mistake needs a new version.
4. On a branch, set the next development version, for example
   `-DnewVersion=0.2.0-SNAPSHOT`, and merge it.

## Trying the release build first

To check what would be uploaded without uploading it:

```sh
./mvnw -P release -DskipUpload -Dgpg.skip deploy
```

The bundle is written to `target/central-publishing/central-bundle.zip`. Leave out
`-Dgpg.skip` to sign as well; the key and its passphrase are then read from the variables
`MAVEN_GPG_KEY` and `MAVEN_GPG_PASSPHRASE`.
