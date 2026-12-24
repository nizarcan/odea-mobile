## Building from source

Build Odea from source. The release application ID is `io.github.nizarcan.odea`
and debug builds add `.debug`. The Kotlin namespace is `io.github.nizarcan.odea`.

### Prerequisites

* The latest [Android Studio][AndroidStudio]
* The latest JDK, and Android SDK + NDK
	* You can manage all of these from within Android Studio.\
	  ![](https://files.catbox.moe/zhrvz9.png)
	* Android Studio has likely already prompted you to install the SDK and JDK. You likely still
	  have to install the NDK, though
* The standard toolset for building C projects, which is covered by installing 
something like `build-essentials` on Ubuntu, required for building FFmpeg.

### Cloning the repository

Clone Odea along with its submodules.

```sh
git clone --recurse-submodules https://github.com/nizarcan/odea-mobile.git
cd odea-mobile
# to update submodules later:
git submodule update --remote --merge --recursive
```

### local.properties

Create `local.properties` in *both* Odea's folder and `vendor/androidx-media`. Point it
to the location of the Android SDK, for example:

```properties
sdk.dir=/home/foob/Android/Sdk
```

If you opened Odea in Android Studio, `local.properties` will likely already be in Odea's
folder, but it will not be in `vendor/androidx-media`.

### Building

You can either build from the command line or from within Android
Studio (![run button](https://files.catbox.moe/gr5204.png)).

#### Gradle tasks overview

| Task                         | Description                                                                              |
|------------------------------|------------------------------------------------------------------------------------------|
| `:app:packageDefaultRelease` | Package a release APK with default flavour. For signing, see the env vars below          |
| `:app:packageFdroidRelease`  | Package a release APK with fdroid flavour. For signing, see the env vars below           |
| `:app:assembleDefaultDebug`  | Package a debug APK with default flavour. Equivalent to the run button in Android Studio |
| `:app:assembleFdroidDebug`   | Package a debug APK with fdroid flavour.                                                 |

#### Environment variables overview

| Variable                 | Description                                  |
|--------------------------|----------------------------------------------|
| `SIGNING_STORE_FILE`     | Path to a keystore, used for signing the APK |
| `SIGNING_STORE_PASSWORD` | Keystore's password                          |
| `SIGNING_KEY_ALIAS`      | Which key in the keystore to sign with       |
| `SIGNING_KEY_PASSWORD`   | Password for that key                        |

### Releasing

`Odea.apk` and `Odea.fdroid.apk` are built, signed and published by the [Release workflow](../.github/workflows/release.yml)
whenever a `v*` tag is pushed.

1. Bump `versionCode` and `versionName` in `app/build.gradle.kts`. The tag must match
   `versionName` exactly, e.g. `v0.2.1`.
2. Write the release notes to `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`.
   The workflow appends the F-Droid APK note and the signing certificate fingerprint.
3. Commit as `chore(release): vX.Y.Z`, tag and push:

   ```sh
   git tag -a vX.Y.Z -m "Odea vX.Y.Z"
   git push origin master vX.Y.Z
   ```

Tags with a suffix such as `v1.0.0-beta1` are published as prereleases, which the in-app updater
skips. To rebuild an existing tag, run the workflow by hand from the Actions tab and enter the tag.

The Gradle and FFmpeg caches are saved only by runs on `master`, because tags cannot read each other's
caches. Dependency, submodule and workflow changes pushed to `master` refresh them without publishing.
GitHub drops caches after 7 days without use. To refresh them by hand, run the workflow without a tag.

The workflow needs these repository secrets:

| Secret              | Value                              |
|---------------------|------------------------------------|
| `KEYSTORE_BASE64`   | The release keystore, base64 coded |
| `KEYSTORE_PASSWORD` | Keystore's password                |
| `KEY_ALIAS`         | Alias of the signing key           |
| `KEY_PASSWORD`      | Password for that key              |

It refuses to publish APKs that are not signed with the release certificate, because users
could not update to them in place.

[AndroidStudio]: https://developer.android.com/studio
