# GitHub: pushing, building, publishing

## Putting this version into the repo

The zip holds the whole project except the git history. Unpack it over a clone; every old file is replaced and none has to be deleted.

```
git clone https://github.com/10010011011/themelab.git
unzip -o themelab-0.2.0.zip
cd themelab
git add -A
git commit -m "Phase one: drag, widgets, long press, permissions, theme packs"
git push
```

Without a computer: GitHub's website can create the files one by one, but not unpack a zip. An app with git on the phone (Termux with `pkg install git`) takes the same commands.

## What happens on a push

`.github/workflows/themelab.yml` runs on every push to `main` and on pull requests:

1. Unit tests, UI tests and lint, then the debug and the release APK.
2. The APKs must carry the stable signature, and the release APK must not have the internet permission.
3. The release APK is tried on an Android 12 emulator (not for pull requests).
4. Releases -> `latest`: the APKs, pictures, logs. Releases -> `ci-status`: the result in a few lines, with compile errors if there are any.

Pictures of every screen are in `screens.zip` (release `latest`) and in the artifact `screens-and-tests` of the run. The artifact is there when a test fails, too.

A failed emulator check does not stop the release; it shows as `FAIL` in `ci-status`.

Pushes that only touch `docs/` or `.md` files do not start a build. To build anyway: Actions -> ThemeLab build -> Run workflow.

## Publishing a version

`.github/workflows/release.yml` makes a normal release from a tag.

1. Change `versionName` in `app/build.gradle.kts` and add a section to `CHANGELOG.md`.
2. Push that, wait for a green build.
3. `git tag v0.2.0 && git push origin v0.2.0`

The tag must match `versionName`. The release text is the section from the changelog.

## Settings the repo needs

None beyond the default. No secrets are used. If a run cannot publish, check Settings -> Actions -> General -> Workflow permissions: it must be "Read and write".

`ci/themelab.p12.b64` is a public key pair with a public password. It only makes sure that updates install over each other. Anyone can sign an APK with it, so before ThemeLab goes to a store, make a private key and keep it in a repository secret. Installs signed with the old key then have to be removed first; use Backup before that.

## Version codes

The version code is the number of minutes since 1 January 2026, so a newer build always installs over an older one, whether GitHub or your own computer made it. Both sign with the key in `ci/themelab.p12.b64` unless there is a `keystore.properties`.
