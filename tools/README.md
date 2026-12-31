# Release packaging

Both [download buttons](../README.md) use GitHub’s [latest release links](https://docs.github.com/en/repositories/releasing-projects-on-github/linking-to-releases#linking-to-the-latest-release). Every stable release needs four assets with fixed names. Older clients also look up the versioned files when checking for updates.

| Asset | Purpose |
| --- | --- |
| `Quadstellar-Local.apk` | Android button |
| `Quadstellar-Windows.exe` | Windows x64 button |
| `Quadstellar-Windows-arm64.exe` | Windows ARM64 button and updates |
| `Quadstellar-Linux-arm64.tar.gz` | Linux ARM64 button and updates |
| `Quadstellar-Local-X.Y.Z.apk` | Android update checker |
| `Quadstellar-Windows-X.Y.Z.exe` | Windows update checker |
| `SHA256SUMS.txt` | SHA-256 of each file, including both names for the same binary |

1. Keep the Windows and Linux projects, Linux Preferences.VersionText, Android build script, Gradle and version labels in sync. Increment the Android version code.
2. Run the tests and [build all three apps](../README.md#build-and-test). For a public upgrade, use the existing Android signing key outside the repository. Set `JAVA_HOME` to the JDK and `ANDROID_HOME` to the SDK.
3. Run `./tools/Prepare-Release.ps1`. The script checks the Windows versions, PE and ELF architectures, Android package, version and public signing certificate. It stages the seven files in `out/releases/vX.Y.Z/` without uploading anything. Pass `-WindowsExe`, `-WindowsArm` or `-LinuxArm` if you used a custom publish folder.
4. Create a GitHub release draft for the matching `vX.Y.Z` tag. Attach all seven staged files. Verify their hashes, then publish the release as **Latest**. The download URLs in the README stay the same.
5. Download all four packages through the README and compare their hashes to the manifest. Test **Check now** on each platform.
