# Publishing Ena

Publishing a GitHub release or prerelease runs `.github/workflows/release.yml`.
It tests the tagged commit, builds the release APK, then signs and verifies it
on a separate runner. The release receives `Ena.apk` and `Ena.apk.sha256`.
Saving a draft or pushing a tag alone does not start a build.

## One-time setup

Use a dedicated Android signing key and keep a secure backup. The existing local
`-PreleasePreview` builds use a debug certificate. Android requires a matching
signing certificate for in-place updates. Switching to a dedicated key requires
a fresh install for those builds, so preserve any important data first.

If you need a new signing key, run this outside the repository and save the
prompted passwords securely.

```sh
keytool -genkeypair -keystore "$HOME/ena-release.jks" -storetype JKS \
  -alias ena -keyalg RSA -keysize 3072 -validity 10000
```

In GitHub under Settings → Secrets and variables → Actions, configure the
following repository secrets. Keep the keystore and passwords out of Git.

| Name | Value |
| --- | --- |
| ENA_KEYSTORE_BASE64 | Base64 of the keystore file |
| ENA_STORE_PASSWORD | Keystore password |
| ENA_KEY_ALIAS | Key alias, e.g. `ena` |
| ENA_KEY_PASSWORD | Private key password, possibly the same as the store password |

With GitHub CLI authenticated, run these commands from the repository to
configure those secrets without printing the keystore or typing passwords
into shell history.

```sh
base64 -w0 "$HOME/ena-release.jks" | gh secret set ENA_KEYSTORE_BASE64
gh secret set ENA_STORE_PASSWORD
gh secret set ENA_KEY_ALIAS
gh secret set ENA_KEY_PASSWORD
```

## Each release

1. Increment `versionCode` and update `versionName` in `app/build.gradle`.
2. Publish a GitHub release targeting a trusted commit containing the workflow.
3. Check the Actions run. If it fails, correct the problem and rerun it.
   A rerun replaces only assets with the two matching filenames.
4. Download both files together and run `sha256sum -c Ena.apk.sha256`.

## Recover a published release after a workflow fix

Push the corrected workflow to the default branch. Run it from that branch
with the existing release tag, for example:

```sh
gh workflow run release.yml --ref master -f tag=v1.0.0
```

This builds the original tagged source with the updated workflow and uploads
the assets to the same release. Rerunning the original failed run would reuse
the old workflow.
