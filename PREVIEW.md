# makro-god 0.1.14 · preview

Based on release/v0.1.13 at a60084d. The separate application ID dev.danial.macro.v0114 keeps the existing install and projects intact. The preview APKs use one temporary signing key per build. Install one APK for your device. A locally signed copy of the same version can have a different key.

## Import and permissions

Use the new quick ZIP button on Home. It extracts to a fresh folder and presents the run permissions for the imported file. Approve only reviewed code. The run starts from the floating panel. The engine allows the local assistant without HTTP, chat keys or module loading. Accessibility is still a powerful permission. Disable it after use.

## Local assistant

The user opens their own Saved Messages in a supported client, checks the recipient and starts the script there. The bridge checks the Android package, active window, visible header and composer. This is a screen heuristic and cannot verify a server peer ID. It requests up to four separate sends using the visible send control. The editor must be empty before each item. It skips visible duplicates and does not retry uncertain sends. A cleared composer does not prove delivery.

In a recognized profile form, only the second and third editable fields are updated. The first field is preserved. The assistant does not submit changes. A partial failure triggers a conditional undo if the same fields are still present and unchanged. Check the result before saving. Unsupported layouts, private inputs and embedded web views are excluded. Changing Android windows ends the session. A window ID is not a permanent account identifier.

Account colors provide a visual hint in portrait light mode only. No account is selected from a color match. No screenshot is saved. The script does not use any controls to join groups, post stories, delete folders, submit challenges, claim rewards or transfer points.

## Checks

Use JDK 17, Android Platform 35, build tools 35.0.0 and the Gradle wrapper. Run `./gradlew :app:assembleArm64Release :app:testArm64DebugUnitTest`. Sign a local test build with `bash .github/sign-preview.sh arm64` after inspecting that script. Keep any project containing personal links private.
