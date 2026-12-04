# Third-party notices

RingSpot itself is licensed under the [MIT License](LICENSE). It includes the following third-party
components.

## Apache License 2.0

The full license text is shipped with the app (`app/src/main/res/raw/apache_2_0.txt`) and shown under
"Open source licenses" in the app's settings.

| Component | Copyright holder |
|---|---|
| AndroidX libraries (Activity, Core, Compose UI, Foundation, Animation, Runtime, Material 3, Lifecycle, SavedState and their transitive AndroidX dependencies) | The Android Open Source Project |
| Kotlin standard library, kotlinx.coroutines | JetBrains s.r.o. and Kotlin contributors |
| JetBrains annotations | JetBrains s.r.o. |
| Guava ListenableFuture | The Guava Authors |
| JSpecify annotations | The JSpecify Authors |
| Material icons (vector paths in `app/src/main/res/drawable/ic_*.xml`) | Google LLC |

## Proprietary

| Component | License |
|---|---|
| Google Play services location library (`com.google.android.gms:play-services-location`) and its Play services dependencies | [Android Software Development Kit License](https://developer.android.com/studio/terms) |

This library is **not open source**. RingSpot uses it only for geofences (rules with a place). It is
needed because Android has no public geofencing API of its own. Phones without Google Play services
are not supported.

Build-time tools (Gradle, Android Gradle Plugin, JUnit for tests) are not part of the app.

To regenerate the list of bundled libraries:

```
gradlew :app:dependencies --configuration releaseRuntimeClasspath
```
