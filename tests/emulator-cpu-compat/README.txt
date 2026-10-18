openVideo: ARM64-Emulator-Testmodus für Apple Silicon / MediaPipe SIGILL

Hintergrund
Der hier verwendete Apple-M4-/HVF-Emulator meldet SME-CPU-Fähigkeiten, kann den
RDSVL-Befehl aber nicht ausführen. MediaPipe/XNNPACK stürzt deshalb bereits beim
Start des Detektors nativ ab. Java-Exception-Handling kann SIGILL nicht auffangen.
Im lokalen Test reproduziert mit MediaPipe 0.10.29, 0.10.35 und 1.1.0.
https://github.com/google-ai-edge/mediapipe/issues/6293

Der explizit aktivierte Debug-Modus nutzt Androids unterstützten wrap.sh-Mechanismus:
https://developer.android.com/ndk/guides/wrap-script
Eine kleine vorab geladene Bibliothek entfernt ausschließlich die vom Emulator
falsch gemeldeten SME-Fähigkeiten aus getauxval(AT_HWCAP2). XNNPACK bleibt aktiv
und wählt kompatible CPU-Kernels. Modell, MediaPipe-Version und Erkennungslogik
sind unverändert. Auf physischen Geräten wird nichts vorab geladen.

Bauen (JDK 17, Android SDK und NDK r28 vorhanden; keine automatische Installation)
ANDROID_NDK_HOME auf den lokalen NDK-Ordner setzen, beispielsweise auf diesem Mac:
  /opt/homebrew/share/android-commandlinetools/ndk/28.0.13004108
JAVA_HOME und ANDROID_HOME wie für den regulären Android-Build setzen.
Dann im Projektordner:
  ./gradlew :app:assembleDebug :app:assembleDebugAndroidTest \
    -PemulatorCpuCompat=true --no-configuration-cache \
    --no-daemon --no-parallel --max-workers=1 \
    -Dorg.gradle.jvmargs="-Xmx1536m -Dfile.encoding=UTF-8" \
    -Pkotlin.compiler.execution.strategy=in-process

Die beiden APKs auf einem eigenen Emulator installieren. Immer dessen konkrete
Geräte-ID angeben, damit kein angeschlossenes Telefon verwendet wird:
  adb -s emulator-5560 install -r app/build/outputs/apk/debug/app-debug.apk
  adb -s emulator-5560 install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
  adb -s emulator-5560 shell am instrument -w \
    com.openvideo.app.debug.test/androidx.test.runner.AndroidJUnitRunner

Gezielte Regressionen:
  com.openvideo.app.ObjectDetectorStartupInstrumentedTest
  com.openvideo.app.TrackingQualityInstrumentedTest
Nicht allein den Exit-Code von adb prüfen: Auch ein Testprozess-Absturz kann
Exit-Code 0 liefern. Der Bericht muss ausdrücklich "OK (N tests)" enthalten.

Abgrenzung
- Nur Debug-Quellen enthalten diese Dateien; Release-Varianten enthalten weder
  die Bibliothek noch wrap.sh. Ohne -PemulatorCpuCompat=true ist der Modus aus.
- Generated-Dateien liegen unter app/build/generated/emulatorCpuCompat.
- Der Modus repariert die lokale Testumgebung, nicht den Emulator selbst.
- Ein erfolgreicher Test damit ist keine Prüfung der unmodifizierten nativen
  CPU-Erkennung auf einem echten Gerät und keine Produktionsfreigabe.
- Keine App-Daten oder Emulator-Snapshots löschen, um diese Tests zu starten.
